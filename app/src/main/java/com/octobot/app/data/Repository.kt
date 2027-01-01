package com.octobot.app.data

import kotlinx.coroutines.flow.StateFlow

/**
 * The single surface the UI depends on. [SupabaseRepository] is the production
 * implementation (cloud Postgres + Edge Functions); [LocalRepository] keeps the
 * original offline demo working for UI development without a network.
 */
interface Repository {
    val state: StateFlow<AppState>

    /** Restores any persisted session and loads the initial data. */
    suspend fun init()

    suspend fun signUp(email: String, password: String, profile: NewProfile): Result<Unit>
    suspend fun signIn(email: String, password: String): Result<Unit>
    suspend fun signOut()

    /** Re-fetches profiles + feed + inbox from the backend. */
    suspend fun refresh()

    suspend fun updateProfile(user: User): Result<Unit>
    suspend fun ask(toUserId: String, text: String): Result<Unit>
    suspend fun answer(questionId: String, text: String): Result<Unit>
    suspend fun toggleLike(questionId: String): Result<Unit>

    /** Posts a new story (replaces the user's active story, if any). */
    suspend fun postStory(text: String): Result<Unit>
    suspend fun deleteStory(): Result<Unit>
    suspend fun toggleStoryLike(storyId: String): Result<Unit>

    /** Block/unblock a profile: their questions to me are dropped server-side. */
    suspend fun setBlocked(userId: String, blocked: Boolean): Result<Unit>

    /** File a report on content. Stored insert-only; triaged with the service role. */
    suspend fun report(contentType: String, contentId: String, contentText: String, reason: String): Result<Unit>

    /** Finds (or creates) the 1:1 conversation with [peerId] and returns its id. */
    suspend fun getOrCreateConversation(peerId: String, anonymous: Boolean = false): Result<String>

    /** Reveals the initiator's identity in an anonymous chat (retroactive). */
    suspend fun revealConversation(conversationId: String): Result<Unit>

    /**
     * Keyset-paginated messages for a thread: newest [limit], older than
     * [before], and/or newer than [after] (delta polling). One of the two
     * cursors is used at a time.
     */
    suspend fun loadMessages(
        conversationId: String,
        before: Long? = null,
        after: Long? = null,
        limit: Int = 30,
    ): Result<List<Message>>

    suspend fun sendMessage(
        conversationId: String,
        text: String,
        replyToId: String? = null,
        mediaKind: String = "text",
        mediaPath: String? = null,
    ): Result<Unit>

    /**
     * Sender-only, and only while the recipient hasn't read the message yet;
     * afterwards it fails with "Already seen" and the caller should offer
     * [deleteMessageForMe] instead.
     */
    suspend fun deleteMessageForEveryone(messageId: String): Result<Unit>

    /** Hides the message from my own view only (any participant, any time). */
    suspend fun deleteMessageForMe(messageId: String): Result<Unit>

    /** Uploads chat media bytes; returns the storage path (not the URL). */
    suspend fun uploadMedia(conversationId: String, bytes: ByteArray, extension: String): Result<String>

    /** Moves my read cursor to now — clears the unread badge for this thread. */
    suspend fun markConversationRead(conversationId: String): Result<Unit>

    /** Updates the account password (current password required for re-auth). */
    suspend fun changePassword(current: String, next: String): Result<Unit>

    /** Registers this device's FCM token for the signed-in user. */
    suspend fun registerPushToken(token: String): Result<Unit>

    /** Removes this device's FCM token (sign-out / disabling pushes). */
    suspend fun unregisterPushToken(token: String): Result<Unit>

    // --- Rooms (public interest clubs) ---

    /** Lists all rooms (open read — anyone can browse clubs). */
    suspend fun loadRooms(): Result<List<Room>>

    /** Creates a room and returns its id. The creator becomes the first member. */
    suspend fun createRoom(name: String, description: String, tags: List<String>, memberCap: Int?): Result<String>

    suspend fun joinRoom(roomId: String): Result<Unit>
    suspend fun leaveRoom(roomId: String): Result<Unit>

    /** Posts of one room, newest first. Authors are anonymous. */
    suspend fun loadRoomPosts(roomId: String): Result<List<RoomPost>>

    /** Posts an anonymous ask to the room. */
    suspend fun createRoomPost(roomId: String, text: String, asSelf: Boolean = false): Result<Unit>

    /** Comments on one post, oldest first. */
    suspend fun loadRoomComments(postId: String): Result<List<RoomComment>>

    /** Comments on a post (anonymous). */
    suspend fun createRoomComment(postId: String, text: String, asSelf: Boolean = false): Result<Unit>

    /** My stable stranger handle in this room ("Unknown #4821"). */
    suspend fun roomAnonHandle(roomId: String): Result<Int>

    /** Deletes a post (author or room host only, enforced server-side). */
    suspend fun deleteRoomPost(postId: String): Result<Unit>

    /** Fire-and-forget product event (gate metrics). Never blocks, never fails. */
    suspend fun trackEvent(name: String)
}

/** Single place to pick the production backend. */
object Repositories {
    @Volatile
    private var appContext: android.content.Context? = null

    /** Must be called once at app start (MainActivity.onCreate) before the first ViewModel. */
    fun init(context: android.content.Context) {
        appContext = context.applicationContext
    }

    val default: Repository by lazy {
        appContext?.let { SupabaseRepository(it) }
            ?: throw IllegalStateException("Repositories.init(context) must be called at app start")
    }
}
