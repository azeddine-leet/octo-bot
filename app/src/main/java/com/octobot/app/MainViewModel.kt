package com.octobot.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.octobot.app.data.NewProfile
import com.octobot.app.data.Conversation
import com.octobot.app.data.Message
import com.octobot.app.data.PushManager
import com.octobot.app.data.Repositories
import com.octobot.app.data.Repository
import com.octobot.app.data.RoomComment
import com.octobot.app.data.RoomPost
import com.octobot.app.data.User
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainViewModel(private val repo: Repository = Repositories.default) : ViewModel() {

    val state = repo.state

    /** False until the persisted session (if any) has been restored. */
    val initialized = MutableStateFlow(false)

    /** True while an auth call is in flight (onboarding button spinner). */
    val busy = MutableStateFlow(false)

    /** Last error message for the current screen (onboarding auth errors etc.). */
    val error = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            runCatching { repo.init() }
                .onFailure { error.value = it.message ?: "Couldn't reach the backend" }
            initialized.value = true
        }
        // Keep the inbox/feed fresh while signed in: bot answers arrive
        // server-side, so poll instead of waiting for a push.
        viewModelScope.launch {
            while (isActive) {
                delay(20_000)
                if (repo.state.value.myUser != null) {
                    runCatching { repo.refresh() }
                    // Gate metrics: one app_open per hour per process.
                    val now = System.currentTimeMillis()
                    if (now - lastAppOpenAt > 60 * 60_000L) {
                        lastAppOpenAt = now
                        repo.trackEvent("app_open")
                    }
                }
            }
        }
    }

    private var lastAppOpenAt = 0L

    /** Fire-and-forget product event (gate metrics). */
    fun trackEvent(name: String) = viewModelScope.launch {
        repo.trackEvent(name)
    }

    fun signUp(email: String, password: String, profile: NewProfile) = runAuth {
        repo.signUp(email, password, profile)
    }

    fun signIn(email: String, password: String) = runAuth {
        repo.signIn(email, password)
    }

    fun signOut() = viewModelScope.launch {
        error.value = null
        repo.signOut()
    }

    fun clearError() {
        error.value = null
    }

    fun updateProfile(user: User) = viewModelScope.launch {
        repo.updateProfile(user).onFailure { error.value = it.message }
    }

    fun ask(toUserId: String, text: String) = viewModelScope.launch {
        repo.ask(toUserId, text).onFailure { error.value = it.message }
    }

    fun answer(questionId: String, text: String) = viewModelScope.launch {
        repo.answer(questionId, text).onFailure { error.value = it.message }
    }

    fun toggleLike(questionId: String) = viewModelScope.launch {
        repo.toggleLike(questionId).onFailure { error.value = it.message }
    }

    fun postStory(text: String) = viewModelScope.launch {
        repo.postStory(text).onFailure { error.value = it.message }
    }

    fun deleteStory() = viewModelScope.launch {
        repo.deleteStory().onFailure { error.value = it.message }
    }

    fun toggleStoryLike(storyId: String) = viewModelScope.launch {
        repo.toggleStoryLike(storyId).onFailure { error.value = it.message }
    }

    fun setBlocked(userId: String, blocked: Boolean) = viewModelScope.launch {
        repo.setBlocked(userId, blocked).onFailure { error.value = it.message }
    }

    fun report(contentType: String, contentId: String, contentText: String, reason: String) =
        viewModelScope.launch {
            repo.report(contentType, contentId, contentText, reason).onFailure { error.value = it.message }
        }

    // ---- chat (DM) state: one open thread at a time ----

    /** Id of the conversation currently open in ChatScreen, if any. */
    val chatConversationId = MutableStateFlow<String?>(null)

    /** The open conversation's metadata (anonymous flags live here). */
    val chatConversation = MutableStateFlow<Conversation?>(null)

    /** Peer profile of the open thread (for the top bar). */
    val chatPeer = MutableStateFlow<User?>(null)

    /** Loaded messages of the open thread, NEWEST-first (chat list is reverse-layout). */
    val chatMessages = MutableStateFlow<List<Message>>(emptyList())

    /** True while older pages are being fetched. */
    val chatLoadingOlder = MutableStateFlow(false)

    /** True once the oldest page has been reached (no more older messages). */
    val chatReachedTop = MutableStateFlow(false)

    /** Opens a thread: loads the latest page and clears unread. */
    fun openChat(conversationId: String, peerId: String?) = viewModelScope.launch {
        chatConversationId.value = conversationId
        chatConversation.value = repo.state.value.conversations.firstOrNull { it.id == conversationId }
        chatPeer.value = peerId?.let { id -> repo.state.value.users.firstOrNull { it.id == id } }
        chatMessages.value = emptyList()
        chatReachedTop.value = false
        repo.loadMessages(conversationId)
            .onSuccess { chatMessages.value = it } // already newest-first
            .onFailure { error.value = it.message }
        runCatching { repo.markConversationRead(conversationId) }
    }

    /** Delta-poll: only messages newer than the newest loaded — no full-page refetch. */
    fun pollChat() = viewModelScope.launch {
        val cid = chatConversationId.value ?: return@launch
        val newest = chatMessages.value.firstOrNull()?.sentAt
        repo.loadMessages(cid, after = newest).onSuccess { page ->
            if (page.isNotEmpty()) {
                // Page is newest-first and every item is newer than the current
                // head — prepend without a full re-sort.
                chatMessages.value = (page + chatMessages.value).distinctBy { it.id }
            }
        }
        runCatching { repo.markConversationRead(cid) }
    }

    /** Loads the next older page when the user scrolls to the top. */
    fun loadOlderMessages() = viewModelScope.launch {
        val cid = chatConversationId.value ?: return@launch
        if (chatLoadingOlder.value || chatReachedTop.value) return@launch
        chatLoadingOlder.value = true
        val oldest = chatMessages.value.lastOrNull()?.sentAt
        repo.loadMessages(cid, before = oldest)
            .onSuccess { page ->
                if (page.isEmpty()) chatReachedTop.value = true
                else {
                    // Page is newest-first and every item is older than the
                    // current tail — append without a full re-sort.
                    chatMessages.value = (chatMessages.value + page).distinctBy { it.id }
                }
            }
            .onFailure { error.value = it.message }
        chatLoadingOlder.value = false
    }

    fun sendChat(text: String) = viewModelScope.launch {
        val cid = chatConversationId.value ?: return@launch
        repo.sendMessage(cid, text, replyToId = chatReplyTo.value?.id).onFailure { error.value = it.message }
        chatReplyTo.value = null
        pollChat()
    }

    /** Id of the message being replied to, shown in the reply bar. */
    val chatReplyTo = MutableStateFlow<Message?>(null)

    fun sendChatMedia(kind: String, path: String) = viewModelScope.launch {
        val cid = chatConversationId.value ?: return@launch
        repo.sendMessage(cid, "", replyToId = chatReplyTo.value?.id, mediaKind = kind, mediaPath = path)
            .onFailure { error.value = it.message }
        chatReplyTo.value = null
        pollChat()
    }

    /**
     * Delete semantics: try "for everyone" first — the server allows it only
     * while the peer hasn't read the message. Once seen, fall back to
     * "delete for me" (the product rule).
     */
    fun deleteChatMessage(message: Message) = viewModelScope.launch {
        repo.deleteMessageForEveryone(message.id)
            .onSuccess { /* tombstone for both sides */ }
            .onFailure { e ->
                if (e.message?.contains("Already seen", true) == true) {
                    repo.deleteMessageForMe(message.id).onFailure { error.value = it.message }
                    error.value = "Already seen — removed it for you only"
                } else {
                    error.value = e.message
                }
            }
        pollChat()
    }

    fun deleteChatMessageForMe(message: Message) = viewModelScope.launch {
        repo.deleteMessageForMe(message.id).onFailure { error.value = it.message }
        pollChat()
    }

    /** Uploads media bytes; returns the storage path, or null on failure. */
    suspend fun uploadChatMedia(bytes: ByteArray, extension: String): String? {
        val cid = chatConversationId.value ?: return null
        return repo.uploadMedia(cid, bytes, extension).onFailure { error.value = it.message }.getOrNull()
    }

    /** Clears the open thread when leaving ChatScreen. */
    fun closeChat() {
        chatConversationId.value = null
        chatConversation.value = null
        chatPeer.value = null
        chatMessages.value = emptyList()
    }

    /** Starts (or finds) a conversation with [peerId]; returns its id, or null on failure. */
    suspend fun ensureConversation(peerId: String, anonymous: Boolean = false): String? {
        val res = repo.getOrCreateConversation(peerId, anonymous)
        res.onFailure { error.value = it.message }
        return res.getOrNull()
    }

    /** Reveals the initiator's identity in an anonymous chat. */
    fun revealConversation(conversationId: String) = viewModelScope.launch {
        repo.revealConversation(conversationId).onFailure { error.value = it.message }
        pollChat()
    }

    /** Updates the signed-in account's password (server-side re-auth included). */
    suspend fun changePassword(current: String, next: String): Result<Unit> =
        repo.changePassword(current, next)

    /** Registers this device for push (FCM token -> push_tokens). */
    /** Human-readable push diagnostic, shown in Settings. */
    val pushStatus = MutableStateFlow<String?>(null)

    fun registerPush(context: android.content.Context) = viewModelScope.launch {
        val configured = PushManager.init(context)
        val pending = PushManager.consumePendingToken(context)
        val current = PushManager.token()
        pushStatus.value = pushStatusOf(configured, current)
        listOfNotNull(pending, current).distinct().forEach { token ->
            repo.registerPushToken(token).onFailure {
                pushStatus.value = "Token OK but registration failed: ${it.cause?.message ?: it.message}"
            }
        }
    }

    /** Re-checks FCM on demand (Settings diagnostics row). */
    fun refreshPushStatus(context: android.content.Context) = viewModelScope.launch {
        pushStatus.value = "Checking…"
        val configured = PushManager.init(context)
        val token = PushManager.token()
        pushStatus.value = pushStatusOf(configured, token)
        token?.let { t ->
            repo.registerPushToken(t).onFailure {
                pushStatus.value = "Token OK but registration failed: ${it.cause?.message ?: it.message}"
            }
        }
    }

    private fun pushStatusOf(configured: Boolean, token: String?): String = when {
        !configured -> "Firebase not configured in this build"
        token != null -> "Push OK — token ${token.take(10)}…"
        else -> "No FCM token — ${PushManager.lastError ?: "Google Play services missing or Google unreachable"}"
    }

    fun unregisterPush() = viewModelScope.launch {
        PushManager.token()?.let { repo.unregisterPushToken(it) }
    }

    private fun runAuth(block: suspend () -> Result<Unit>) = viewModelScope.launch {
        busy.value = true
        error.value = null
        block().onFailure { error.value = it.message }
        busy.value = false
    }

    // --- Rooms ---

    /** Id of the room currently open in the Room screen. */
    val currentRoomId = MutableStateFlow<String?>(null)

    /** Posts of the currently open room, newest first. */
    val roomPosts = MutableStateFlow<List<RoomPost>>(emptyList())

    /** Comments loaded for expanded posts. */
    val roomComments = MutableStateFlow<List<RoomComment>>(emptyList())

    /** My stable stranger handle in the open room ("Unknown #4821"). */
    val roomAnonHandle = MutableStateFlow<Int?>(null)

    /** Post ids whose comments are expanded/loaded — refreshed by pollRoom. */
    private val loadedCommentPosts = mutableSetOf<String>()

    /** Opens a room: loads its posts (always — rooms are live threads). */
    fun openRoom(roomId: String) = viewModelScope.launch {
        currentRoomId.value = roomId
        roomPosts.value = emptyList()
        roomComments.value = emptyList()
        roomAnonHandle.value = null
        loadedCommentPosts.clear()
        repo.loadRoomPosts(roomId)
            .onSuccess { roomPosts.value = it }
            .onFailure { error.value = it.message }
        repo.roomAnonHandle(roomId)
            .onSuccess { roomAnonHandle.value = it }
    }

    /** Live refresh: reload posts + comments of expanded posts. */
    fun pollRoom() = viewModelScope.launch {
        val rid = currentRoomId.value ?: return@launch
        repo.loadRoomPosts(rid).onSuccess { roomPosts.value = it }
        loadedCommentPosts.toList().forEach { pid ->
            repo.loadRoomComments(pid).onSuccess { page ->
                val others = roomComments.value.filter { it.postId != pid }
                roomComments.value = (others + page).distinctBy { it.id }
            }
        }
    }

    fun closeRoom() {
        currentRoomId.value = null
        roomPosts.value = emptyList()
        roomComments.value = emptyList()
        roomAnonHandle.value = null
        loadedCommentPosts.clear()
    }

    /** Creates a room and returns its id (navigate straight into it). */
    suspend fun createRoom(name: String, description: String, tags: List<String>, memberCap: Int?): String? {
        val res = repo.createRoom(name, description, tags, memberCap)
        res.onFailure { error.value = it.message }
        return res.getOrNull()
    }

    fun joinRoom(roomId: String) = viewModelScope.launch {
        repo.joinRoom(roomId).onFailure { error.value = it.message }
    }

    fun leaveRoom(roomId: String) = viewModelScope.launch {
        repo.leaveRoom(roomId).onFailure { error.value = it.message }
    }

    fun createRoomPost(roomId: String, text: String, asSelf: Boolean = false) = viewModelScope.launch {
        repo.createRoomPost(roomId, text, asSelf).onFailure { error.value = it.message }
        repo.loadRoomPosts(roomId).onSuccess { roomPosts.value = it }
    }

    /** Loads (or merges) comments for one post. */
    fun loadRoomComments(postId: String) = viewModelScope.launch {
        loadedCommentPosts.add(postId)
        repo.loadRoomComments(postId).onSuccess { page ->
            val others = roomComments.value.filter { it.postId != postId }
            roomComments.value = (others + page).distinctBy { it.id }
        }
    }

    fun createRoomComment(postId: String, text: String, asSelf: Boolean = false) = viewModelScope.launch {
        repo.createRoomComment(postId, text, asSelf).onFailure { error.value = it.message }
        repo.loadRoomComments(postId).onSuccess { page ->
            val others = roomComments.value.filter { it.postId != postId }
            roomComments.value = (others + page).distinctBy { it.id }
        }
    }

    /** Deletes a post (author or host). */
    fun deleteRoomPost(roomId: String, postId: String) = viewModelScope.launch {
        repo.deleteRoomPost(postId).onFailure { error.value = it.message }
        repo.loadRoomPosts(roomId).onSuccess { roomPosts.value = it }
        roomComments.value = roomComments.value.filter { it.postId != postId }
    }
}
