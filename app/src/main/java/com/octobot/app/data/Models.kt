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

data class AppState(
    val myUser: User?,
    val users: List<User>,
    val questions: List<Question>,
    val stories: List<Story> = emptyList(),
)

/** Everything needed to create a profile at sign-up. Email/password live only in Supabase Auth. */
data class NewProfile(
    val username: String,
    val displayName: String,
    val emoji: String,
    val colorHex: String,
    val bio: String,
)
