package com.octobot.app.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.octobot.app.BuildConfig
import com.russhwolf.settings.Settings
import com.russhwolf.settings.SharedPreferencesSettings
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.SettingsSessionManager
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.serializer.KotlinXSerializer
import io.github.jan.supabase.storage.Storage
import io.github.jan.supabase.storage.storage
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Production repository: Supabase Auth (email/password) + PostgREST over the
 * OctoBot schema. Anonymity and inbox privacy are enforced server-side by RLS
 * and views — this client only ever sees what it is allowed to see (the
 * `asker_id` column is not even selectable by the authenticated role).
 *
 * Network hardening: explicit timeouts sized for cellular latency, OkHttp
 * connection retries, and [ResilientDns] (system DNS with DNS-over-HTTPS
 * fallback) so flaky or blocking carrier resolvers don't break the app.
 *
 * Sessions: stored AES-encrypted at rest (Android Keystore master key) and
 * refreshed automatically; invalid sessions are cleared quietly.
 */
class SupabaseRepository(context: Context) : Repository {

    private val appContext = context.applicationContext

    // Lazy: building the client with an empty config would throw at construction;
    // init() validates the config first and reports a friendly error instead.
    private val client by lazy {
        createSupabaseClient(
            supabaseUrl = BuildConfig.SUPABASE_URL,
            supabaseKey = BuildConfig.SUPABASE_ANON_KEY,
        ) {
            defaultSerializer = KotlinXSerializer(Json { ignoreUnknownKeys = true })
            httpEngine = createOkHttpEngine()
            install(Auth) {
                sessionManager = SettingsSessionManager(encryptedSessionSettings())
                // Keep the session alive: GoTrue tokens are refreshed in the
                // background whenever they near expiry.
                alwaysAutoRefresh = true
            }
            install(Postgrest)
            install(Storage)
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
        // One-time cleanup: builds before 2026-12-28 stored the session in the
        // DEFAULT (unencrypted) preferences file. Wipe it so no token lingers
        // in plaintext on devices upgrading from those builds.
        runCatching {
            appContext
                .getSharedPreferences("com.octobot.app_preferences", Context.MODE_PRIVATE)
                .edit().clear().apply()
        }
        auth.awaitInitialization()
        if (auth.currentSessionOrNull() != null) {
            runCatching { refresh() }
                .onFailure { e ->
                    if (e.isAuthError()) {
                        // Session is no longer valid (deleted account, revoked).
                        // Clear it quietly — the user lands on sign-in, not on an error.
                        runCatching { auth.signOut() }
                        _state.value = AppState(null, emptyList(), emptyList())
                    } else {
                        throw e // network problems surface through the ViewModel
                    }
                }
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
                    tags = profile.tags,
                ),
            )
            trackEvent("signup")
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
        // Presence heartbeat (throttled to one write per 3 minutes).
        val now = System.currentTimeMillis()
        if (now - lastHeartbeatAt > HEARTBEAT_INTERVAL_MS) {
            lastHeartbeatAt = now
            runCatching {
                client.from("profiles").update({
                    set("last_active_at", Instant.now().toString())
                }) {
                    filter { eq("id", uid) }
                }
            }
        }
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
            val conversationsD = async {
                runCatching { client.from("my_conversations").select().decodeList<ConversationRow>() }.getOrDefault(emptyList())
            }
            // Graceful if the rooms tables aren't deployed yet (pre-migration builds).
            val roomsD = async {
                runCatching { client.from("rooms_feed").select().decodeList<RoomRow>() }.getOrDefault(emptyList())
            }
            val profiles = profilesD.await()
            // My answered questions appear in both views; dedupe before merging.
            val questions = (feedD.await() + inboxD.await()).distinctBy { it.id }
            val stories = storiesD.await()
            val likes = storyLikesD.await()
            val blocks = blocksD.await()
            val conversations = conversationsD.await()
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
                conversations = conversations.map { it.toModel() },
                rooms = roomsD.await().map { it.toModel() },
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

    // ---- chat (DMs) ----

    override suspend fun getOrCreateConversation(peerId: String, anonymous: Boolean): Result<String> =
        try {
            // Definer RPC: the app can't filter the conversations table on
            // `anonymous` (table SELECT is revoked), and the server-side
            // find-or-create is race-safe. Anonymous chats are SEPARATE
            // threads — they never merge into the named conversation.
            val id = client.postgrest.rpc(
                "get_or_create_conversation",
                GetOrCreateConversationParams(peer = peerId, wantAnon = anonymous),
            ).decodeAs<String>()
            Result.success(id)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.friendly()))
        }

    override suspend fun revealConversation(conversationId: String): Result<Unit> =
        repo {
            client.from("conversations").update({
                set("revealed", true)
            }) {
                filter { eq("id", conversationId) }
            }
            refresh()
        }

    override suspend fun loadMessages(
        conversationId: String,
        before: Long?,
        after: Long?,
        limit: Int,
    ): Result<List<Message>> =
        runCatching {
            client.from("conversation_messages").select {
                filter {
                    eq("conversation_id", conversationId)
                    if (before != null) lt("sent_at", Instant.ofEpochMilli(before).toString())
                    if (after != null) gt("sent_at", Instant.ofEpochMilli(after).toString())
                }
                order("sent_at", Order.DESCENDING)
                limit(limit.toLong())
            }.decodeList<MessageRow>().map { it.toModel() }
        }.mapCatching { it }

    override suspend fun sendMessage(
        conversationId: String,
        text: String,
        replyToId: String?,
        mediaKind: String,
        mediaPath: String?,
    ): Result<Unit> =
        repo {
            client.from("messages").insert(
                NewMessageRow(
                    conversationId = conversationId,
                    text = text,
                    replyToId = replyToId,
                    mediaKind = mediaKind,
                    mediaPath = mediaPath,
                ),
            )
            trackEvent("dm_sent")
        }

    override suspend fun deleteMessageForEveryone(messageId: String): Result<Unit> =
        repo {
            client.from("messages").update({
                set("deleted_at", Instant.now().toString())
            }) {
                filter { eq("id", messageId) }
            }
            refresh()
        }

    override suspend fun deleteMessageForMe(messageId: String): Result<Unit> =
        repo {
            val uid = auth.currentSessionOrNull()?.user?.id ?: return@repo
            runCatching {
                client.from("message_deletions").insert(MessageDeletionRow(messageId = messageId, userId = uid))
            }
            refresh()
        }

    override suspend fun uploadMedia(conversationId: String, bytes: ByteArray, extension: String): Result<String> =
        runCatching {
            val path = "$conversationId/${java.util.UUID.randomUUID()}.$extension"
            client.storage.from(MEDIA_BUCKET).upload(path, bytes)
            path
        }.mapCatching { it }

    override suspend fun markConversationRead(conversationId: String): Result<Unit> =
        repo {
            val uid = auth.currentSessionOrNull()?.user?.id ?: return@repo
            client.from("conversation_members").update({
                set("last_read_at", Instant.now().toString())
            }) {
                filter {
                    eq("conversation_id", conversationId)
                    eq("user_id", uid)
                }
            }
        }

    override suspend fun changePassword(current: String, next: String): Result<Unit> =
        repo {
            auth.updateUser {
                currentPassword = current
                password = next
            }
        }

    override suspend fun registerPushToken(token: String): Result<Unit> =
        repo {
            val uid = auth.currentSessionOrNull()?.user?.id
                ?: throw IllegalStateException("No active session — sign in first")
            // Plain insert only: PostgREST's duplicate-resolution Prefer headers
            // (merge/ignore-duplicates) compile to INSERT..ON CONFLICT DO UPDATE,
            // which PostgreSQL's RLS rejects ("new row violates row-level
            // security policy") even when the insert check passes.
            val first = runCatching {
                client.from("push_tokens").insert(PushTokenRow(userId = uid, fcmToken = token))
            }
            if (first.isFailure) {
                val msg = first.exceptionOrNull()?.message.orEmpty()
                if (msg.contains("23505") || msg.contains("duplicate key")) {
                    // Already registered (possibly racing the launch-time
                    // register) — refresh ownership and accept if it persists.
                    runCatching {
                        client.from("push_tokens").delete {
                            filter { eq("fcm_token", token) }
                        }
                    }
                    val again = runCatching {
                        client.from("push_tokens").insert(PushTokenRow(userId = uid, fcmToken = token))
                    }
                    if (again.isFailure) {
                        val msg2 = again.exceptionOrNull()?.message.orEmpty()
                        if (!msg2.contains("23505") && !msg2.contains("duplicate key")) {
                            throw again.exceptionOrNull()
                                ?: IllegalStateException("Registration failed")
                        }
                    }
                } else {
                    throw first.exceptionOrNull()
                        ?: IllegalStateException("Registration failed")
                }
            }
        }

    override suspend fun unregisterPushToken(token: String): Result<Unit> =
        repo {
            client.from("push_tokens").delete {
                filter { eq("fcm_token", token) }
            }
        }

    // --- Rooms ---

    override suspend fun loadRooms(): Result<List<Room>> =
        try {
            val rooms = client.from("rooms_feed").select().decodeList<RoomRow>()
            Result.success(rooms.map { it.toModel() }.sortedByDescending { it.createdAt })
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.friendly()))
        }

    override suspend fun createRoom(name: String, description: String, tags: List<String>, memberCap: Int?): Result<String> =
        try {
            val uid = auth.currentSessionOrNull()?.user?.id
                ?: throw IllegalStateException("Sign in to create a room")
            // Client-generated id so we can navigate straight to the new room.
            val id = java.util.UUID.randomUUID().toString()
            client.from("rooms").insert(
                NewRoomRow(
                    id = id,
                    creatorId = uid,
                    name = name.trim(),
                    description = description.trim(),
                    tags = tags,
                    memberCap = memberCap,
                ),
            )
            refresh()
            Result.success(id)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.friendly()))
        }

    override suspend fun joinRoom(roomId: String): Result<Unit> =
        repo {
            val uid = auth.currentSessionOrNull()?.user?.id
                ?: throw IllegalStateException("Sign in to join rooms")
            client.from("room_members").insert(
                NewRoomMemberRow(roomId = roomId, userId = uid),
            )
            trackEvent("room_joined")
            refresh()
        }

    override suspend fun leaveRoom(roomId: String): Result<Unit> =
        repo {
            val uid = auth.currentSessionOrNull()?.user?.id
                ?: throw IllegalStateException("Sign in to leave rooms")
            client.from("room_members").delete {
                filter {
                    eq("room_id", roomId)
                    eq("user_id", uid)
                }
            }
            refresh()
        }

    override suspend fun loadRoomPosts(roomId: String): Result<List<RoomPost>> =
        try {
            val posts = client.from("room_posts_view").select {
                filter { eq("room_id", roomId) }
                order("created_at", Order.DESCENDING)
            }.decodeList<RoomPostRow>()
            Result.success(posts.map { it.toModel() })
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.friendly()))
        }

    override suspend fun createRoomPost(roomId: String, text: String, asSelf: Boolean): Result<Unit> =
        repo {
            val uid = auth.currentSessionOrNull()?.user?.id
                ?: throw IllegalStateException("Sign in to post")
            client.from("room_posts").insert(
                NewRoomPostRow(roomId = roomId, authorId = uid, text = text, isSelfPost = asSelf),
            )
            trackEvent("room_posted")
        }

    override suspend fun loadRoomComments(postId: String): Result<List<RoomComment>> =
        try {
            val comments = client.from("room_comments_view").select {
                filter { eq("post_id", postId) }
                order("created_at", Order.ASCENDING)
            }.decodeList<RoomCommentRow>()
            Result.success(comments.map { it.toModel() })
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.friendly()))
        }

    override suspend fun createRoomComment(postId: String, text: String, asSelf: Boolean): Result<Unit> =
        repo {
            val uid = auth.currentSessionOrNull()?.user?.id
                ?: throw IllegalStateException("Sign in to comment")
            client.from("room_comments").insert(
                NewRoomCommentRow(postId = postId, authorId = uid, text = text, isSelfPost = asSelf),
            )
        }

    override suspend fun roomAnonHandle(roomId: String): Result<Int> =
        try {
            val handle = client.postgrest.rpc(
                "room_anon_handle",
                RoomAnonHandleParams(room = roomId),
            ).decodeAs<Int>()
            Result.success(handle)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(e.friendly()))
        }

    override suspend fun deleteRoomPost(postId: String): Result<Unit> =
        repo {
            // Definer RPC: table DELETE needs SELECT for the RLS check, which
            // stays revoked — the author/host decision happens server-side.
            client.postgrest.rpc("delete_room_post", DeleteRoomPostParams(postId = postId))
        }

    override suspend fun trackEvent(name: String) {
        val uid = auth.currentSessionOrNull()?.user?.id ?: return
        runCatching {
            client.from("events").insert(EventRow(userId = uid, name = name))
        }
    }

    override suspend fun ask(toUserId: String, text: String): Result<Unit> =
        repo {
            client.from("questions").insert(NewQuestionRow(toUserId = toUserId, text = text))
            trackEvent("question_asked")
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
            trackEvent("question_answered")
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

    /**
     * OkHttp engine with timeouts sized for mobile networks, connection
     * retries, and resilient DNS (system resolver with DoH fallback).
     */
    private fun createOkHttpEngine(): HttpClientEngine = OkHttp.create {
        config {
            connectTimeout(15, TimeUnit.SECONDS)
            readTimeout(30, TimeUnit.SECONDS)
            writeTimeout(30, TimeUnit.SECONDS)
            callTimeout(60, TimeUnit.SECONDS)
            retryOnConnectionFailure(true)
            dns(ResilientDns())
        }
    }

    /**
     * Session storage: AES-encrypted at rest via the Android Keystore master
     * key. Falls back to plain prefs if the Keystore is unavailable (rare
     * devices/emulators) so the app keeps working.
     */
    private fun encryptedSessionSettings(): Settings =
        try {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            val prefs = EncryptedSharedPreferences.create(
                appContext,
                "octobot_session",
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
            SharedPreferencesSettings(prefs)
        } catch (e: Exception) {
            SharedPreferencesSettings(
                appContext.getSharedPreferences("octobot_session", Context.MODE_PRIVATE),
            )
        }

    /** Auth failures (invalid/expired session) vs transient network errors. */
    private fun Throwable.isAuthError(): Boolean {
        val m = message ?: return false
        return listOf("invalid jwt", "jwt is expired", "session not found", "token is expired")
            .any { m.contains(it, true) }
    }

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
            m.contains("auth session missing", true) || m.contains("reauthentication", true) ->
                "Please sign out and back in, then try changing your password again"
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
        val tags: List<String> = emptyList(),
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
    private data class RoomRow(
        val id: String,
        val name: String,
        val description: String = "",
        val tags: List<String> = emptyList(),
        @SerialName("member_cap") val memberCap: Int? = null,
        @SerialName("created_at") val createdAt: String,
        @SerialName("creator_username") val creatorUsername: String,
        @SerialName("creator_display_name") val creatorDisplayName: String,
        @SerialName("creator_emoji") val creatorEmoji: String,
        @SerialName("creator_color_hex") val creatorColorHex: String,
        @SerialName("member_count") val memberCount: Int = 0,
        @SerialName("i_am_member") val iAmMember: Boolean = false,
        @SerialName("creator_is_bot") val creatorIsBot: Boolean = false,
    ) {
        fun toModel() = Room(
            id = id,
            name = name,
            description = description,
            tags = tags,
            memberCap = memberCap,
            createdAt = Instant.parse(createdAt).toEpochMilli(),
            creatorUsername = creatorUsername,
            creatorDisplayName = creatorDisplayName,
            creatorEmoji = creatorEmoji,
            creatorColorHex = creatorColorHex,
            memberCount = memberCount,
            iAmMember = iAmMember,
            creatorIsBot = creatorIsBot,
        )
    }

    @Serializable
    private data class NewRoomRow(
        val id: String,
        @SerialName("creator_id") val creatorId: String,
        val name: String,
        val description: String,
        val tags: List<String> = emptyList(),
        @SerialName("member_cap") val memberCap: Int? = null,
    )

    @Serializable
    private data class NewRoomMemberRow(
        @SerialName("room_id") val roomId: String,
        @SerialName("user_id") val userId: String,
    )

    @Serializable
    private data class RoomPostRow(
        val id: String,
        @SerialName("room_id") val roomId: String,
        val text: String,
        @SerialName("created_at") val createdAt: String,
        @SerialName("comment_count") val commentCount: Int = 0,
        @SerialName("i_am_author") val iAmAuthor: Boolean = false,
        @SerialName("i_am_host") val iAmHost: Boolean = false,
        @SerialName("is_bot") val isBot: Boolean = false,
        @SerialName("author_username") val authorUsername: String? = null,
        @SerialName("author_display_name") val authorDisplayName: String? = null,
        @SerialName("author_emoji") val authorEmoji: String? = null,
        @SerialName("author_color_hex") val authorColorHex: String? = null,
        @SerialName("anon_handle") val anonHandle: Int? = null,
    ) {
        fun toModel() = RoomPost(
            id = id,
            roomId = roomId,
            text = text,
            createdAt = Instant.parse(createdAt).toEpochMilli(),
            commentCount = commentCount,
            iAmAuthor = iAmAuthor,
            iAmHost = iAmHost,
            isBot = isBot,
            authorUsername = authorUsername,
            authorDisplayName = authorDisplayName,
            authorEmoji = authorEmoji,
            authorColorHex = authorColorHex,
            anonHandle = anonHandle,
        )
    }

    @Serializable
    private data class NewRoomPostRow(
        @SerialName("room_id") val roomId: String,
        @SerialName("author_id") val authorId: String,
        val text: String,
        @SerialName("is_self_post") val isSelfPost: Boolean = false,
    )

    @Serializable
    private data class RoomCommentRow(
        val id: String,
        @SerialName("post_id") val postId: String,
        val text: String,
        @SerialName("created_at") val createdAt: String,
        @SerialName("i_am_author") val iAmAuthor: Boolean = false,
        @SerialName("author_username") val authorUsername: String? = null,
        @SerialName("author_display_name") val authorDisplayName: String? = null,
        @SerialName("author_emoji") val authorEmoji: String? = null,
        @SerialName("author_color_hex") val authorColorHex: String? = null,
        @SerialName("anon_handle") val anonHandle: Int? = null,
    ) {
        fun toModel() = RoomComment(
            id = id,
            postId = postId,
            text = text,
            createdAt = Instant.parse(createdAt).toEpochMilli(),
            iAmAuthor = iAmAuthor,
            authorUsername = authorUsername,
            authorDisplayName = authorDisplayName,
            authorEmoji = authorEmoji,
            authorColorHex = authorColorHex,
            anonHandle = anonHandle,
        )
    }

    @Serializable
    private data class NewRoomCommentRow(
        @SerialName("post_id") val postId: String,
        @SerialName("author_id") val authorId: String,
        val text: String,
        @SerialName("is_self_post") val isSelfPost: Boolean = false,
    )

    @Serializable
    private data class GetOrCreateConversationParams(
        val peer: String,
        @SerialName("want_anon") val wantAnon: Boolean,
    )

    @Serializable
    private data class DeleteRoomPostParams(
        @SerialName("post_id") val postId: String,
    )

    @Serializable
    private data class RoomAnonHandleParams(
        val room: String,
    )

    @Serializable
    private data class EventRow(
        @SerialName("user_id") val userId: String,
        val name: String,
    )

    @Serializable
    private data class ConversationRow(
        @SerialName("conversation_id") val conversationId: String,
        @SerialName("peer_id") val peerId: String? = null,
        @SerialName("peer_username") val peerUsername: String? = null,
        @SerialName("peer_display_name") val peerDisplayName: String? = null,
        @SerialName("peer_emoji") val peerEmoji: String? = null,
        @SerialName("peer_color_hex") val peerColorHex: String? = null,
        @SerialName("last_message_text") val lastMessageText: String? = null,
        @SerialName("last_message_at") val lastMessageAt: String? = null,
        val unread: Int = 0,
        val anonymous: Boolean = false,
        val revealed: Boolean = false,
        @SerialName("i_am_initiator") val iAmInitiator: Boolean = false,
        @SerialName("last_message_mine") val lastMessageMine: Boolean = false,
        @SerialName("peer_last_read_at") val peerLastReadAt: String? = null,
        @SerialName("peer_last_active_at") val peerLastActiveAt: String? = null,
        @SerialName("anon_handle") val anonHandle: Int? = null,
    )

    @Serializable
    private data class NewConversationRow(
        @SerialName("user_a") val userA: String,
        @SerialName("user_b") val userB: String,
        val anonymous: Boolean = false,
        @SerialName("anonymous_initiator_id") val anonymousInitiatorId: String? = null,
    )

    @Serializable
    private data class MessageRow(
        val id: String,
        @SerialName("conversation_id") val conversationId: String,
        @SerialName("sender_id") val senderId: String? = null,
        val text: String,
        @SerialName("sent_at") val sentAt: String,
        @SerialName("deleted_for_everyone") val deletedForEveryone: Boolean = false,
        @SerialName("media_kind") val mediaKind: String = "text",
        @SerialName("media_path") val mediaPath: String? = null,
        @SerialName("reply_to_id") val replyToId: String? = null,
        @SerialName("reply_text") val replyText: String? = null,
        @SerialName("reply_deleted") val replyDeleted: Boolean = false,
        @SerialName("reply_sender_id") val replySenderId: String? = null,
    )

    @Serializable
    private data class NewMessageRow(
        @SerialName("conversation_id") val conversationId: String,
        val text: String,
        @SerialName("reply_to_id") val replyToId: String? = null,
        @SerialName("media_kind") val mediaKind: String = "text",
        @SerialName("media_path") val mediaPath: String? = null,
    )

    @Serializable
    private data class MessageDeletionRow(
        @SerialName("message_id") val messageId: String,
        @SerialName("user_id") val userId: String,
    )

    @Serializable
    private data class PushTokenRow(
        @SerialName("user_id") val userId: String,
        @SerialName("fcm_token") val fcmToken: String,
        val platform: String = "android",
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

    private fun ConversationRow.toModel() = Conversation(
        id = conversationId,
        peerId = peerId,
        peerUsername = peerUsername,
        peerDisplayName = peerDisplayName,
        peerEmoji = peerEmoji,
        peerColorHex = peerColorHex,
        lastMessageText = lastMessageText,
        lastMessageAt = lastMessageAt?.let { Instant.parse(it).toEpochMilli() },
        unread = unread,
        anonymous = anonymous,
        revealed = revealed,
        iAmInitiator = iAmInitiator,
        lastMessageMine = lastMessageMine,
        peerLastReadAt = peerLastReadAt?.let { Instant.parse(it).toEpochMilli() },
        peerLastActiveAt = peerLastActiveAt?.let { Instant.parse(it).toEpochMilli() },
        anonHandle = anonHandle,
    )

    private fun MessageRow.toModel() = Message(
        id = id,
        conversationId = conversationId,
        senderId = senderId,
        text = text,
        sentAt = Instant.parse(sentAt).toEpochMilli(),
        deletedForEveryone = deletedForEveryone,
        mediaKind = mediaKind,
        mediaPath = mediaPath,
        replyToId = replyToId,
        replyText = replyText,
        replyDeleted = replyDeleted,
        replySenderId = replySenderId,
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
        const val MEDIA_BUCKET = "chat-media"
        const val HEARTBEAT_INTERVAL_MS = 3 * 60 * 1000L

        @Volatile
        var lastHeartbeatAt: Long = 0L
    }
}
