package com.octobot.app.data

import com.octobot.app.BuildConfig
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.SettingsSessionManager
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.serializer.KotlinXSerializer
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant

/**
 * Production repository: Supabase Auth (email/password) + PostgREST over the
 * OctoBot schema. Anonymity and inbox privacy are enforced server-side by RLS
 * and views — this client only ever sees what it is allowed to see (the
 * `asker_id` column is not even selectable by the authenticated role).
 *
 * Sessions persist automatically via [SettingsSessionManager] (SharedPreferences
 * under the hood), so users stay signed in across restarts.
 */
class SupabaseRepository : Repository {

    // Lazy: building the client with an empty config would throw at construction;
    // init() validates the config first and reports a friendly error instead.
    private val client by lazy {
        createSupabaseClient(
            supabaseUrl = BuildConfig.SUPABASE_URL,
            supabaseKey = BuildConfig.SUPABASE_ANON_KEY,
        ) {
            defaultSerializer = KotlinXSerializer(Json { ignoreUnknownKeys = true })
            install(Auth) {
                sessionManager = SettingsSessionManager()
                // autoLoadFromStorage / autoSaveToStorage default to true
            }
            install(Postgrest)
        }
    }

    private val _state = MutableStateFlow(AppState(null, emptyList(), emptyList()))
    override val state: StateFlow<AppState> = _state

    private val auth get() = client.auth

    override suspend fun init() {
        if (BuildConfig.SUPABASE_URL.isBlank() || BuildConfig.SUPABASE_ANON_KEY.isBlank()) {
            throw IllegalStateException(
                "Supabase is not configured — add SUPABASE_URL and SUPABASE_ANON_KEY to local.properties, then rebuild.",
            )
        }
        auth.awaitInitialization()
        if (auth.currentSessionOrNull() != null) {
            runCatching { refresh() }
        }
    }

    override suspend fun signUp(email: String, password: String, profile: NewProfile): Result<Unit> =
        repo {
            auth.signUpWith(Email) {
                this.email = email
                this.password = password
            }
            val uid = auth.currentSessionOrNull()?.user?.id
                ?: throw IllegalStateException(
                    "Account created — check your inbox to confirm your email, then sign in.",
                )
            client.from("profiles").insert(
                NewProfileRow(
                    id = uid,
                    username = profile.username,
                    displayName = profile.displayName,
                    emoji = profile.emoji,
                    colorHex = profile.colorHex,
                    bio = profile.bio,
                ),
            )
            refresh()
        }

    override suspend fun signIn(email: String, password: String): Result<Unit> =
        repo {
            auth.signInWith(Email) {
                this.email = email
                this.password = password
            }
            refresh()
        }

    override suspend fun signOut() {
        runCatching { auth.signOut() }
        _state.value = AppState(null, emptyList(), emptyList())
    }

    override suspend fun refresh() {
        val session = auth.currentSessionOrNull() ?: return
        val uid = session.user?.id ?: return
        coroutineScope {
            val profilesD = async { client.from("profiles").select().decodeList<ProfileRow>() }
            val feedD = async { client.from("feed_questions").select().decodeList<QuestionRow>() }
            val inboxD = async { client.from("inbox_questions").select().decodeList<QuestionRow>() }
            val storiesD = async { client.from("stories").select().decodeList<StoryRow>() }
            val storyLikesD = async { client.from("story_likes").select().decodeList<StoryLikeRow>() }
            // Graceful if the blocks table isn't deployed yet (pre-migration builds).
            val blocksD = async {
                runCatching { client.from("blocks").select().decodeList<BlockRow>() }.getOrDefault(emptyList())
            }
            val profiles = profilesD.await()
            // My answered questions appear in both views; dedupe before merging.
            val questions = (feedD.await() + inboxD.await()).distinctBy { it.id }
            val stories = storiesD.await()
            val likes = storyLikesD.await()
            val blocks = blocksD.await()
            val cutoff = System.currentTimeMillis() - STORY_TTL_MS
            _state.value = AppState(
                myUser = profiles.firstOrNull { it.id == uid }?.toModel(),
                users = profiles.map { it.toModel() },
                questions = questions.map { it.toModel() }.sortedByDescending { it.askedAt },
                stories = stories
                    .filter { Instant.parse(it.createdAt).toEpochMilli() > cutoff }
                    .map { it.toModel(likes.count { l -> l.storyId == it.id }, likes.any { l -> l.storyId == it.id && l.userId == uid }) }
                    .sortedByDescending { it.createdAt },
                blockedIds = blocks.filter { it.blockerId == uid }.map { it.blockedId },
            )
        }
    }

    override suspend fun postStory(text: String): Result<Unit> =
        repo {
            val uid = auth.currentSessionOrNull()?.user?.id
                ?: throw IllegalStateException("Sign in to post a story")
            // One active story per user: clear mine first, then insert.
            runCatching {
                client.from("stories").delete {
                    filter { eq("user_id", uid) }
                }
            }
            client.from("stories").insert(NewStoryRow(userId = uid, text = text))
            refresh()
        }

    override suspend fun deleteStory(): Result<Unit> =
        repo {
            val uid = auth.currentSessionOrNull()?.user?.id
                ?: throw IllegalStateException("Sign in to manage your story")
            client.from("stories").delete {
                filter { eq("user_id", uid) }
            }
            refresh()
        }

    override suspend fun toggleStoryLike(storyId: String): Result<Unit> =
        repo {
            val uid = auth.currentSessionOrNull()?.user?.id ?: return@repo
            val liked = _state.value.stories.firstOrNull { it.id == storyId }?.likedByMe == true
            if (liked) {
                client.from("story_likes").delete {
                    filter {
                        eq("story_id", storyId)
                        eq("user_id", uid)
                    }
                }
            } else {
                runCatching {
                    client.from("story_likes").insert(StoryLikeRow(storyId = storyId, userId = uid))
                }
            }
            refresh()
        }

    override suspend fun updateProfile(user: User): Result<Unit> =
        repo {
            client.from("profiles").update({
                set("display_name", user.displayName)
                set("emoji", user.emoji)
                set("color_hex", user.colorHex)
                set("bio", user.bio)
                set("tags", user.tags)
                set("allow_questions", user.allowQuestions)
            }) {
                filter { eq("id", user.id) }
            }
            refresh()
        }

    override suspend fun setBlocked(userId: String, blocked: Boolean): Result<Unit> =
        repo {
            val uid = auth.currentSessionOrNull()?.user?.id ?: return@repo
            if (blocked) {
                runCatching {
                    client.from("blocks").insert(BlockRow(blockerId = uid, blockedId = userId))
                }
            } else {
                client.from("blocks").delete {
                    filter {
                        eq("blocker_id", uid)
                        eq("blocked_id", userId)
                    }
                }
            }
            refresh()
        }

    override suspend fun report(contentType: String, contentId: String, contentText: String, reason: String): Result<Unit> =
        repo {
            client.from("reports").insert(
                NewReportRow(
                    contentType = contentType,
                    contentId = contentId,
                    contentText = contentText,
                    reason = reason,
                ),
            )
        }

    override suspend fun ask(toUserId: String, text: String): Result<Unit> =
        repo {
            client.from("questions").insert(NewQuestionRow(toUserId = toUserId, text = text))
            refresh()
        }

    override suspend fun answer(questionId: String, text: String): Result<Unit> =
        repo {
            client.from("questions").update({
                set("answer_text", text)
                set("answered_at", Instant.now().toString())
            }) {
                filter { eq("id", questionId) }
            }
            refresh()
        }

    override suspend fun toggleLike(questionId: String): Result<Unit> =
        repo {
            val uid = auth.currentSessionOrNull()?.user?.id ?: return@repo
            val liked = _state.value.questions.firstOrNull { it.id == questionId }?.likedByMe == true
            if (liked) {
                client.from("likes").delete {
                    filter {
                        eq("user_id", uid)
                        eq("question_id", questionId)
                    }
                }
            } else {
                // Insert races are harmless: the PK makes a double-like a no-op
                // server-side, and RLS rejects anyone liking as someone else.
                runCatching {
                    client.from("likes").insert(LikeRow(userId = uid, questionId = questionId))
                }
            }
            refresh()
        }

    // ---- helpers ----

    /** Wraps a backend call, mapping known server errors to friendly messages. */
    private suspend fun repo(block: suspend () -> Unit): Result<Unit> =
        try {
            block()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.friendly()))
        }

    private fun Throwable.friendly(): String {
        val m = message ?: ""
        return when {
            m.contains("duplicate key", true) || m.contains("23505", true) ->
                "That username is already taken"
            m.contains("Invalid login credentials", true) ->
                "Wrong email or password"
            m.contains("already registered", true) ->
                "That email is already registered"
            m.contains("new row violates row-level security", true) ->
                "Not allowed — you can only do this with your own account"
            else -> m.ifBlank { "Something went wrong — try again" }
        }
    }

    // ---- wire format ----

    @Serializable
    private data class ProfileRow(
        val id: String,
        val username: String,
        @SerialName("display_name") val displayName: String,
        val emoji: String,
        @SerialName("color_hex") val colorHex: String,
        val bio: String,
        val tags: List<String> = emptyList(),
        @SerialName("allow_questions") val allowQuestions: Boolean = true,
    )

    @Serializable
    private data class QuestionRow(
        val id: String,
        @SerialName("to_user_id") val toUserId: String,
        val text: String,
        @SerialName("asked_at") val askedAt: String,
        @SerialName("answer_text") val answerText: String,
        @SerialName("answered_at") val answeredAt: String? = null,
        val likes: Int = 0,
        @SerialName("liked_by_me") val likedByMe: Boolean = false,
    )

    @Serializable
    private data class NewProfileRow(
        val id: String,
        val username: String,
        @SerialName("display_name") val displayName: String,
        val emoji: String,
        @SerialName("color_hex") val colorHex: String,
        val bio: String,
    )

    @Serializable
    private data class StoryRow(
        val id: String,
        @SerialName("user_id") val userId: String,
        val text: String,
        @SerialName("created_at") val createdAt: String,
    )

    @Serializable
    private data class StoryLikeRow(
        @SerialName("story_id") val storyId: String,
        @SerialName("user_id") val userId: String,
    )

    @Serializable
    private data class NewStoryRow(
        @SerialName("user_id") val userId: String,
        val text: String,
    )

    @Serializable
    private data class BlockRow(
        @SerialName("blocker_id") val blockerId: String,
        @SerialName("blocked_id") val blockedId: String,
    )

    @Serializable
    private data class NewReportRow(
        @SerialName("content_type") val contentType: String,
        @SerialName("content_id") val contentId: String,
        @SerialName("content_text") val contentText: String,
        val reason: String,
    )

    @Serializable
    private data class NewQuestionRow(
        @SerialName("to_user_id") val toUserId: String,
        val text: String,
    )

    @Serializable
    private data class LikeRow(
        @SerialName("user_id") val userId: String,
        @SerialName("question_id") val questionId: String,
    )

    private fun ProfileRow.toModel() = User(
        id = id,
        username = username,
        displayName = displayName,
        emoji = emoji,
        colorHex = colorHex,
        bio = bio,
        tags = tags,
        allowQuestions = allowQuestions,
    )

    private fun StoryRow.toModel(likes: Int, likedByMe: Boolean) = Story(
        id = id,
        userId = userId,
        text = text,
        createdAt = Instant.parse(createdAt).toEpochMilli(),
        likes = likes,
        likedByMe = likedByMe,
    )

    private fun QuestionRow.toModel() = Question(
        id = id,
        askerId = "", // the backend never reveals the asker — anonymity is server-enforced
        toUserId = toUserId,
        text = text,
        askedAt = Instant.parse(askedAt).toEpochMilli(),
        answerText = answerText,
        answeredAt = answeredAt?.let { Instant.parse(it).toEpochMilli() } ?: 0L,
        likes = likes,
        likedByMe = likedByMe,
    )

    private companion object {
        const val STORY_TTL_MS = 24 * 60 * 60 * 1000L
    }
}
