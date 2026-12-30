package com.octobot.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.random.Random

/**
 * Local-first repository: everything is persisted as JSON in SharedPreferences
 * so the app runs fully offline (handy for UI development). Not the production
 * backend — [SupabaseRepository] is. The UI only depends on [Repository], so
 * swapping implementations is a one-line change.
 */
class LocalRepository(context: Context) : Repository {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(
        (prefs.getString(KEY_DB, null)?.let(::fromJson)) ?: AppState(null, seedUsers(), seedQuestions(), seedStories(), emptyList(), seedConversations()),
    )
    override val state: StateFlow<AppState> = _state

    fun userById(id: String): User? = _state.value.users.firstOrNull { it.id == id }

    override suspend fun init() = Unit // local state is loaded eagerly

    override suspend fun signUp(email: String, password: String, profile: NewProfile): Result<Unit> =
        withContext(Dispatchers.IO) {
            createProfile(profile)
            Result.success(Unit)
        }

    override suspend fun signIn(email: String, password: String): Result<Unit> =
        Result.failure(IllegalStateException("Sign-in isn't available in offline mode — create a profile instead."))

    override suspend fun signOut() {
        update { it.copy(myUser = null) }
    }

    override suspend fun refresh() = Unit

    override suspend fun updateProfile(user: User): Result<Unit> =
        withContext(Dispatchers.IO) {
            update { it.copy(myUser = user, users = it.users.map { u -> if (u.id == "u_me") user else u }) }
            Result.success(Unit)
        }

    override suspend fun ask(toUserId: String, text: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val me = _state.value.myUser
            val q = addQuestion(toUserId, me?.id ?: "", text)
            val target = userById(toUserId)
            // Demo bots "think" for a few seconds, then answer back (server-side
            // in the Supabase backend; kept locally for offline mode).
            if (target != null && target.id != me?.id) {
                scope.launch {
                    delay(Random.nextLong(7_000, 16_000))
                    answerQuestion(q.id, cannedReplies.random(), likes = Random.nextInt(0, 4))
                }
            }
            Result.success(Unit)
        }

    override suspend fun answer(questionId: String, text: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            answerQuestion(questionId, text)
            Result.success(Unit)
        }

    override suspend fun toggleLike(questionId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            update {
                it.copy(questions = it.questions.map { q ->
                    if (q.id == questionId) q.copy(likes = q.likes + if (q.likedByMe) -1 else 1, likedByMe = !q.likedByMe) else q
                })
            }
            Result.success(Unit)
        }

    override suspend fun postStory(text: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val me = _state.value.myUser ?: return@withContext Result.failure(IllegalStateException("Create a profile first"))
            update {
                val now = System.currentTimeMillis()
                val mine = Story(newId(), me.id, text, now, 0, false)
                it.copy(
                    stories = it.stories.filter { s -> s.userId != me.id || s.createdAt <= now - STORY_TTL_MS } + mine,
                )
            }
            Result.success(Unit)
        }

    override suspend fun deleteStory(): Result<Unit> =
        withContext(Dispatchers.IO) {
            val me = _state.value.myUser ?: return@withContext Result.success(Unit)
            update { it.copy(stories = it.stories.filterNot { s -> s.userId == me.id }) }
            Result.success(Unit)
        }

    override suspend fun toggleStoryLike(storyId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            update {
                it.copy(stories = it.stories.map { s ->
                    if (s.id == storyId) s.copy(likes = s.likes + if (s.likedByMe) -1 else 1, likedByMe = !s.likedByMe) else s
                })
            }
            Result.success(Unit)
        }

    override suspend fun setBlocked(userId: String, blocked: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            update {
                it.copy(
                    blockedIds = if (blocked) (it.blockedIds + userId).distinct() else it.blockedIds - userId,
                )
            }
            Result.success(Unit)
        }

    override suspend fun report(contentType: String, contentId: String, contentText: String, reason: String): Result<Unit> =
        Result.success(Unit) // offline demo has no moderation backend

    // ---- chat (DMs), offline demo ----

    override suspend fun getOrCreateConversation(peerId: String, anonymous: Boolean): Result<String> =
        withContext(Dispatchers.IO) {
            val me = _state.value.myUser
            val peer = userById(peerId)
            if (me == null || peer == null) {
                return@withContext Result.failure(IllegalStateException("Sign in to send messages"))
            }
            if (peerId == me.id) {
                return@withContext Result.failure(IllegalStateException("You can't message yourself"))
            }
            val existing = _state.value.conversations.firstOrNull { it.peerId == peerId }
            if (existing != null) return@withContext Result.success(existing.id)
            val cid = newId()
            update {
                it.copy(
                    conversations = it.conversations + Conversation(
                        id = cid,
                        peerId = peer.id,
                        peerUsername = peer.username,
                        peerDisplayName = peer.displayName,
                        peerEmoji = peer.emoji,
                        peerColorHex = peer.colorHex,
                        lastMessageText = null,
                        lastMessageAt = null,
                        unread = 0,
                        anonymous = anonymous,
                        revealed = false,
                        iAmInitiator = anonymous,
                    ),
                )
            }
            Result.success(cid)
        }

    override suspend fun revealConversation(conversationId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            update {
                it.copy(conversations = it.conversations.map { c ->
                    if (c.id == conversationId) c.copy(revealed = true) else c
                })
            }
            Result.success(Unit)
        }

    override suspend fun loadMessages(
        conversationId: String,
        before: Long?,
        after: Long?,
        limit: Int,
    ): Result<List<Message>> =
        withContext(Dispatchers.IO) {
            Result.success(
                _state.value.messages
                    .filter {
                        it.conversationId == conversationId &&
                            (before == null || it.sentAt < before) &&
                            (after == null || it.sentAt > after)
                    }
                    .sortedByDescending { it.sentAt }
                    .take(limit),
            )
        }

    override suspend fun sendMessage(
        conversationId: String,
        text: String,
        replyToId: String?,
        mediaKind: String,
        mediaPath: String?,
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            val me = _state.value.myUser ?: return@withContext Result.failure(IllegalStateException("Sign in to send messages"))
            val msg = Message(
                id = newId(),
                conversationId = conversationId,
                senderId = me.id,
                text = text,
                sentAt = System.currentTimeMillis(),
                mediaKind = mediaKind,
                mediaPath = mediaPath,
                replyToId = replyToId,
                replyText = replyToId?.let { rid -> _state.value.messages.firstOrNull { it.id == rid }?.text },
                replySenderId = replyToId?.let { rid -> _state.value.messages.firstOrNull { it.id == rid }?.senderId },
            )
            update {
                it.copy(
                    messages = it.messages + msg,
                    conversations = it.conversations.map { c ->
                        if (c.id == conversationId) c.copy(lastMessageText = previewOf(msg), lastMessageAt = msg.sentAt) else c
                    },
                )
            }
            Result.success(Unit)
        }

    private fun previewOf(m: Message): String = when (m.mediaKind) {
        "image" -> "📷 Photo"
        "video" -> "🎬 Video"
        "audio" -> "🎤 Voice message"
        else -> m.text
    }

    override suspend fun deleteMessageForEveryone(messageId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val me = _state.value.myUser ?: return@withContext Result.success(Unit)
            update {
                it.copy(messages = it.messages.map { m ->
                    if (m.id == messageId && m.senderId == me.id) m.copy(deletedForEveryone = true, text = "", mediaPath = null) else m
                })
            }
            Result.success(Unit)
        }

    override suspend fun deleteMessageForMe(messageId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            update { it.copy(messages = it.messages.filterNot { m -> m.id == messageId }) }
            Result.success(Unit)
        }

    override suspend fun uploadMedia(conversationId: String, bytes: ByteArray, extension: String): Result<String> =
        Result.failure(IllegalStateException("Media isn't available in offline demo mode"))

    override suspend fun changePassword(current: String, next: String): Result<Unit> =
        Result.failure(IllegalStateException("Offline demo mode has no passwords"))

    override suspend fun registerPushToken(token: String): Result<Unit> = Result.success(Unit)

    override suspend fun unregisterPushToken(token: String): Result<Unit> = Result.success(Unit)

    override suspend fun markConversationRead(conversationId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            update { it.copy(conversations = it.conversations.map { c -> if (c.id == conversationId) c.copy(unread = 0) else c }) }
            Result.success(Unit)
        }

    // ---- mutators ----

    private fun createProfile(profile: NewProfile) {
        val me = User("u_me", profile.username, profile.displayName, profile.emoji, profile.colorHex, profile.bio)
        val now = System.currentTimeMillis()
        // Two welcome questions so the inbox isn't empty on day one.
        val welcome = listOf(
            Question(newId(), "u_nova", me.id, "Welcome to OctoBot! First question: why the name ${profile.displayName}? 👀", now - 3_600_000, "", 0L, 0, false),
            Question(newId(), "u_milo", me.id, "If your life had a theme song, what would it be?", now - 1_800_000, "", 0L, 0, false),
        )
        update {
            it.copy(
                myUser = me,
                users = it.users.filterNot { u -> u.id == "u_me" } + me,
                questions = it.questions + welcome,
            )
        }
    }

    private fun addQuestion(toUserId: String, askerId: String, text: String): Question {
        val q = Question(newId(), askerId, toUserId, text, System.currentTimeMillis(), "", 0L, 0, false)
        update { it.copy(questions = it.questions + q) }
        return q
    }

    private fun answerQuestion(questionId: String, answer: String, likes: Int = 0) =
        update {
            it.copy(questions = it.questions.map { q ->
                if (q.id == questionId) q.copy(answerText = answer, answeredAt = System.currentTimeMillis(), likes = likes) else q
            })
        }

    // ---- persistence ----

    private fun update(f: (AppState) -> AppState) {
        _state.value = f(_state.value)
        persist()
    }

    private fun persist() {
        prefs.edit().putString(KEY_DB, toJson(_state.value)).apply()
    }

    private fun newId() = UUID.randomUUID().toString()

    private fun toJson(s: AppState): String {
        val users = JSONArray().apply { s.users.forEach { put(userToJson(it)) } }
        val questions = JSONArray().apply { s.questions.forEach { put(questionToJson(it)) } }
        val stories = JSONArray().apply { s.stories.forEach { put(storyToJson(it)) } }
        val blocked = JSONArray().apply { s.blockedIds.forEach { put(it) } }
        val conversations = JSONArray().apply { s.conversations.forEach { put(conversationToJson(it)) } }
        val messages = JSONArray().apply { s.messages.forEach { put(messageToJson(it)) } }
        return JSONObject()
            .put("users", users)
            .put("questions", questions)
            .put("stories", stories)
            .put("blocked", blocked)
            .put("conversations", conversations)
            .put("messages", messages)
            .toString()
    }

    private fun userToJson(u: User) = JSONObject()
        .put("id", u.id)
        .put("username", u.username)
        .put("name", u.displayName)
        .put("emoji", u.emoji)
        .put("color", u.colorHex)
        .put("bio", u.bio)
        .put("tags", JSONArray(u.tags))
        .put("allowQuestions", u.allowQuestions)

    private fun questionToJson(q: Question) = JSONObject()
        .put("id", q.id)
        .put("asker", q.askerId)
        .put("to", q.toUserId)
        .put("text", q.text)
        .put("askedAt", q.askedAt)
        .put("answer", q.answerText)
        .put("answeredAt", q.answeredAt)
        .put("likes", q.likes)
        .put("liked", q.likedByMe)

    private fun storyToJson(s: Story) = JSONObject()
        .put("id", s.id)
        .put("user", s.userId)
        .put("text", s.text)
        .put("createdAt", s.createdAt)
        .put("likes", s.likes)
        .put("liked", s.likedByMe)

    private fun conversationToJson(c: Conversation) = JSONObject()
        .put("id", c.id)
        .put("peer", c.peerId ?: JSONObject.NULL)
        .put("last", c.lastMessageText ?: "")
        .put("lastAt", c.lastMessageAt ?: 0L)
        .put("unread", c.unread)
        .put("anonymous", c.anonymous)
        .put("revealed", c.revealed)
        .put("initiator", c.iAmInitiator)

    private fun messageToJson(m: Message) = JSONObject()
        .put("id", m.id)
        .put("conv", m.conversationId)
        .put("sender", m.senderId ?: JSONObject.NULL)
        .put("text", m.text)
        .put("sentAt", m.sentAt)

    private fun fromJson(raw: String): AppState {
        val j = JSONObject(raw)
        val users = j.getJSONArray("users").let { arr -> (0 until arr.length()).map { userFromJson(arr.getJSONObject(it)) } }
        val questions = j.getJSONArray("questions").let { arr -> (0 until arr.length()).map { questionFromJson(arr.getJSONObject(it)) } }
        val stories = j.optJSONArray("stories")?.let { arr -> (0 until arr.length()).map { storyFromJson(arr.getJSONObject(it)) } } ?: emptyList()
        val blockedIds = j.optJSONArray("blocked")?.let { arr -> (0 until arr.length()).map { arr.optString(it) } } ?: emptyList()
        val conversations = j.optJSONArray("conversations")?.let { arr ->
            (0 until arr.length()).map {
                val c = arr.getJSONObject(it)
                val peer = users.firstOrNull { u -> u.id == c.optString("peer") }
                Conversation(
                    id = c.optString("id"),
                    peerId = c.optString("peer"),
                    peerUsername = peer?.username ?: "?",
                    peerDisplayName = peer?.displayName ?: "Unknown",
                    peerEmoji = peer?.emoji ?: "👤",
                    peerColorHex = peer?.colorHex ?: "#6A4DF4",
                    lastMessageText = c.optString("last").ifEmpty { null },
                    lastMessageAt = c.optLong("lastAt").takeIf { it > 0 },
                    unread = c.optInt("unread"),
                )
            }
        } ?: emptyList()
        val messages = j.optJSONArray("messages")?.let { arr -> (0 until arr.length()).map { messageFromJson(arr.getJSONObject(it)) } } ?: emptyList()
        val cutoff = System.currentTimeMillis() - STORY_TTL_MS
        return AppState(users.firstOrNull { it.id == "u_me" }, users, questions, stories.filter { it.createdAt > cutoff }, blockedIds, conversations, messages)
    }

    private fun userFromJson(j: JSONObject) = User(
        id = j.optString("id"),
        username = j.optString("username"),
        displayName = j.optString("name"),
        emoji = j.optString("emoji"),
        colorHex = j.optString("color"),
        bio = j.optString("bio"),
        tags = j.optJSONArray("tags")?.let { arr -> (0 until arr.length()).map { arr.optString(it) } } ?: emptyList(),
        allowQuestions = j.optBoolean("allowQuestions", true),
    )

    private fun questionFromJson(j: JSONObject) = Question(
        id = j.optString("id"),
        askerId = j.optString("asker"),
        toUserId = j.optString("to"),
        text = j.optString("text"),
        askedAt = j.optLong("askedAt"),
        answerText = j.optString("answer"),
        answeredAt = j.optLong("answeredAt"),
        likes = j.optInt("likes"),
        likedByMe = j.optBoolean("liked"),
    )

    private fun storyFromJson(j: JSONObject) = Story(
        id = j.optString("id"),
        userId = j.optString("user"),
        text = j.optString("text"),
        createdAt = j.optLong("createdAt"),
        likes = j.optInt("likes"),
        likedByMe = j.optBoolean("liked"),
    )

    private fun messageFromJson(j: JSONObject) = Message(
        id = j.optString("id"),
        conversationId = j.optString("conv"),
        senderId = if (j.isNull("sender")) null else j.optString("sender"),
        text = j.optString("text"),
        sentAt = j.optLong("sentAt"),
    )

    // ---- seed demo data ----

    private fun seedUsers() = listOf(
        User("u_nova", "nova", "Nova Reyes", "🦊", "#E84C7B", "Chaos gremlin. Ask me anything 🌪️", listOf("chaos", "memes", "baking")),
        User("u_pixel", "pixel", "Pixel Wu", "🐼", "#00A896", "Pixel art, lo-fi and late-night thoughts 🎨", listOf("pixel-art", "gaming", "lo-fi")),
        User("u_zara", "zara", "Zara Moon", "🌙", "#6A4DF4", "Writer, daydreamer, coffee addict ☕", listOf("writing", "coffee", "books")),
        User("u_milo", "milo", "Milo Reed", "🐸", "#2FA95C", "Plants, physics and terrible puns 🌿", listOf("plants", "science", "puns")),
    )

    private fun seedQuestions(): List<Question> {
        val now = System.currentTimeMillis()
        val h = 3_600_000L
        val d = 24 * h
        return listOf(
            Question(newId(), "", "u_nova", "What's the weirdest thing you believed as a kid?", now - 6 * d, "That quicksand would be a much bigger problem in adult life. It is not. 🦊", now - 6 * d + 2 * h, 128, false),
            Question(newId(), "", "u_pixel", "What's your go-to comfort game?", now - 5 * d, "Stardew Valley, every time. The soundtrack alone fixes me.", now - 5 * d + 3 * h, 96, false),
            Question(newId(), "", "u_zara", "What are you writing right now?", now - 4 * d, "A short story about a lighthouse keeper who starts getting letters from the future.", now - 4 * d + h, 214, false),
            Question(newId(), "", "u_nova", "How do you deal with bad days?", now - 3 * d, "Loud music, something freshly baked, and treating the bad day like a side quest.", now - 3 * d + h, 75, false),
            Question(newId(), "", "u_milo", "Best pun you know?", now - 2 * d, "I'd tell you a chemistry joke, but I know I wouldn't get a reaction.", now - 2 * d + 5 * h, 312, false),
            Question(newId(), "", "u_pixel", "Why the name Pixel?", now - d, "Because I count every pixel and still lose my cursor on screen.", now - d + 2 * h, 44, false),
            Question(newId(), "", "u_zara", "Favorite time to write?", now - 12 * h, "2 AM, when the world goes quiet and my brain finally shows up.", now - 11 * h, 61, false),
            Question(newId(), "", "u_milo", "One piece of advice you live by?", now - 5 * h, "Water your plants, stretch your back, never trust a man who owns three umbrellas.", now - 4 * h, 187, false),
        )
    }

    private fun seedStories(): List<Story> = listOf(
        Story(newId(), "u_nova", "Baking cookies for the chaos gremlins 🍪", System.currentTimeMillis(), 3, false),
    )

    private fun seedConversations(): List<Conversation> {
        val now = System.currentTimeMillis()
        return listOf(
            Conversation(
                id = newId(),
                peerId = "u_nova",
                peerUsername = "nova",
                peerDisplayName = "Nova Reyes",
                peerEmoji = "🦊",
                peerColorHex = "#E84C7B",
                lastMessageText = "hey!! thanks for asking me stuff 🌪️",
                lastMessageAt = now - 3_600_000,
                unread = 1,
            ),
        )
    }

    private companion object {
        const val PREFS_NAME = "octobot_db"
        const val KEY_DB = "db"
        const val STORY_TTL_MS = 24 * 60 * 60 * 1000L

        val cannedReplies = listOf(
            "Honestly? Great question. My short take: always carry snacks.",
            "Hmm, it depends — but usually yes. And by yes I mean definitely maybe.",
            "I've thought about this a lot. The short answer is yes; the long one needs snacks and 40 minutes.",
            "Plot twist: the real answer was the friends we made along the way. Kidding. Mostly.",
            "I'm going with a solid 7/10 on that, plus a bonus point for asking nicely.",
            "Ooh, spicy. My answer: absolutely, but only on Tuesdays.",
            "Let me think… yes. No wait. Yes. Final answer. ✨",
            "That's a deep one. My take: do the thing, apologize later if needed.",
        )
    }
}
