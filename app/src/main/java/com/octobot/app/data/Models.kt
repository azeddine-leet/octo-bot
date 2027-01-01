package com.octobot.app.data

data class User(
    val id: String,
    val username: String,
    val displayName: String,
    val emoji: String,
    val colorHex: String,
    val bio: String,
    /** Interest tags, max 15 — public profile flavor, searchable. */
    val tags: List<String> = emptyList(),
    /** False = this user has paused anonymous questions (drop silently server-side). */
    val allowQuestions: Boolean = true,
)

data class Question(
    val id: String,
    /** Who asked. Never shown to the receiver or in the feed — questions are always anonymous. */
    val askerId: String,
    val toUserId: String,
    val text: String,
    val askedAt: Long,
    /** Empty string = not answered yet. */
    val answerText: String,
    /** 0 = not answered yet. */
    val answeredAt: Long,
    val likes: Int,
    val likedByMe: Boolean,
)

/** Ephemeral 24h status on a profile. Expired stories never reach the app. */
data class Story(
    val id: String,
    val userId: String,
    val text: String,
    val createdAt: Long,
    val likes: Int,
    val likedByMe: Boolean,
)

/** One row in my Chats list: peer, last message, unread count. */
data class Conversation(
    val id: String,
    val peerId: String?,
    val peerUsername: String?,
    val peerDisplayName: String?,
    val peerEmoji: String?,
    val peerColorHex: String?,
    val lastMessageText: String?,
    val lastMessageAt: Long?,
    val unread: Int,
    /** Anonymous chat: the initiator is masked until they reveal. */
    val anonymous: Boolean = false,
    val revealed: Boolean = false,
    val iAmInitiator: Boolean = false,
    /** True when the LAST message in the thread is mine (for ✓✓ receipts). */
    val lastMessageMine: Boolean = false,
    /** The peer's read cursor — my messages at/before this are "Read". */
    val peerLastReadAt: Long? = null,
    /** Peer's heartbeat — presence ("online" within a few minutes). */
    val peerLastActiveAt: Long? = null,
    /** Anonymous threads: the random stranger label ("Unknown #4821"). */
    val anonHandle: Int? = null,
)

/**
 * A DM. Unlike questions, the sender identity IS visible to the recipient —
 * EXCEPT in anonymous chats, where the initiator's [senderId] is null until
 * they reveal themselves.
 */
data class Message(
    val id: String,
    val conversationId: String,
    val senderId: String?,
    val text: String,
    val sentAt: Long,
    /** Tombstone: sender deleted it for everyone (renders as "Message deleted"). */
    val deletedForEveryone: Boolean = false,
    /** "text" | "image" (incl. GIF) | "video" | "audio". */
    val mediaKind: String = "text",
    /** Storage path under the chat-media bucket; null for text messages. */
    val mediaPath: String? = null,
    /** Reply context, resolved server-side (null when deleted for everyone). */
    val replyToId: String? = null,
    val replyText: String? = null,
    val replyDeleted: Boolean = false,
    val replySenderId: String? = null,
)

/** Public URL for chat media stored in the chat-media bucket. */
fun mediaPublicUrl(path: String): String =
    "${com.octobot.app.BuildConfig.SUPABASE_URL}/storage/v1/object/public/chat-media/$path"

/** Public ask page for a profile — the share link of the growth loop. */
fun askPageUrl(username: String): String =
    "${com.octobot.app.BuildConfig.SUPABASE_URL}/functions/v1/ask-page?u=$username"

/**
 * A public interest club. The host is visible on the header; all content
 * inside is anonymous (author ids never reach the app).
 */
data class Room(
    val id: String,
    val name: String,
    val description: String,
    val tags: List<String> = emptyList(),
    /** null = open room; otherwise the membership ceiling. */
    val memberCap: Int? = null,
    val createdAt: Long,
    val creatorUsername: String,
    val creatorDisplayName: String,
    val creatorEmoji: String,
    val creatorColorHex: String,
    val memberCount: Int = 0,
    val iAmMember: Boolean = false,
    /** The host is a labeled bot (AI-hosted club, e.g. OctoBot's starter rooms). */
    val creatorIsBot: Boolean = false,
)

/** A post inside a room — an anonymous ask to the club. */
data class RoomPost(
    val id: String,
    val roomId: String,
    val text: String,
    val createdAt: Long,
    val commentCount: Int = 0,
    /** Authorship leaks only to the author themself (server-computed). */
    val iAmAuthor: Boolean = false,
    /** True when the current user hosts this room (moderation rights). */
    val iAmHost: Boolean = false,
    /** Labeled bot content (the host's daily prompts). */
    val isBot: Boolean = false,
    /** Real author info — present ONLY when the author posted as themself. */
    val authorUsername: String? = null,
    val authorDisplayName: String? = null,
    val authorEmoji: String? = null,
    val authorColorHex: String? = null,
    /** Stranger handle for anonymous posts (stable per room+author). */
    val anonHandle: Int? = null,
)

/** A comment on a room post. Same identity rules as posts. */
data class RoomComment(
    val id: String,
    val postId: String,
    val text: String,
    val createdAt: Long,
    val iAmAuthor: Boolean = false,
    val authorUsername: String? = null,
    val authorDisplayName: String? = null,
    val authorEmoji: String? = null,
    val authorColorHex: String? = null,
    val anonHandle: Int? = null,
)

data class AppState(
    val myUser: User?,
    val users: List<User>,
    val questions: List<Question>,
    val stories: List<Story> = emptyList(),
    /** Profile ids I have blocked (my own block list only). */
    val blockedIds: List<String> = emptyList(),
    /** My DM conversations (peer + last message + unread). */
    val conversations: List<Conversation> = emptyList(),
    /** All DM messages across my conversations (offline demo backend only). */
    val messages: List<Message> = emptyList(),
    /** All rooms (public clubs). */
    val rooms: List<Room> = emptyList(),
    /** Posts of the room currently being viewed. */
    val roomPosts: List<RoomPost> = emptyList(),
    /** Comments of posts currently expanded. */
    val roomComments: List<RoomComment> = emptyList(),
)

/** Everything needed to create a profile at sign-up. Email/password live only in Supabase Auth. */
data class NewProfile(
    val username: String,
    val displayName: String,
    val emoji: String,
    val colorHex: String,
    val bio: String,
    /** Interests picked at sign-up — the feed and clubs open pre-filtered to these. */
    val tags: List<String> = emptyList(),
)
