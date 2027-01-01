package com.octobot.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.octobot.app.MainViewModel
import com.octobot.app.data.Question
import com.octobot.app.data.User
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

val AVATAR_COLORS = listOf("#6A4DF4", "#E84C7B", "#00A896", "#FF9F43", "#3D7BFD", "#2FA95C")
val AVATAR_EMOJIS = listOf("🐙", "🦊", "🐼", "🌙", "🐸", "🦉", "🐨", "🤖", "🦄", "🐯", "👾", "🔥")

fun parseHexColor(hex: String): Color = try {
    Color(android.graphics.Color.parseColor(hex))
} catch (e: IllegalArgumentException) {
    Color(0xFF6A4DF4)
}

@Composable
fun UserAvatar(user: User, size: Dp) {
    val bg = remember(user.colorHex) { parseHexColor(user.colorHex) }
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        Text(user.emoji, fontSize = (size.value * 0.45f).sp)
    }
}

/** Small rounded interest-tag chip; pass [onRemove] to make it dismissible (shows a ×). */
@Composable
fun TagChip(
    tag: String,
    modifier: Modifier = Modifier,
    onRemove: (() -> Unit)? = null,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Surface(
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(50),
        modifier = modifier.then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Row(
            Modifier.padding(start = 10.dp, end = if (onRemove != null) 4.dp else 10.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                tag,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
            )
            if (onRemove != null) {
                IconButton(onClick = onRemove, modifier = Modifier.size(20.dp)) {
                    Text(
                        "×",
                        fontSize = 13.sp,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }
    }
}

fun timeAgo(timestamp: Long): String {
    val diff = System.currentTimeMillis() - timestamp
    return when {
        diff < 60_000L -> "just now"
        diff < 3_600_000L -> "${diff / 60_000L}m ago"
        diff < 86_400_000L -> "${diff / 3_600_000L}h ago"
        diff < 7 * 86_400_000L -> "${diff / 86_400_000L}d ago"
        else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(timestamp))
    }
}

@Composable
fun QuestionCard(
    q: Question,
    answerer: User?,
    vm: MainViewModel,
    showAuthor: Boolean,
    snackbarHostState: SnackbarHostState? = null,
    scope: CoroutineScope? = null,
    onOpenChat: ((conversationId: String, peerId: String?) -> Unit)? = null,
) {
    val state by vm.state.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    var viewingStoryId by remember { mutableStateOf<String?>(null) }
    var reportingStory by remember { mutableStateOf<com.octobot.app.data.Story?>(null) }
    var reportingQuestion by remember { mutableStateOf(false) }
    val viewingStory = viewingStoryId?.let { id -> state.stories.firstOrNull { it.id == id } }
    val answererStory = remember(state.stories, answerer) {
        if (answerer != null) state.stories.firstOrNull { it.userId == answerer.id } else null
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            if (showAuthor && answerer != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StoryAvatar(
                        user = answerer,
                        size = 36.dp,
                        hasStory = answererStory != null,
                        onClick = answererStory?.let { { viewingStoryId = answererStory.id } },
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(answerer.displayName, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "@${answerer.username} · answered ${timeAgo(q.answeredAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp)) {
                Text(q.text, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(8.dp))
            Text(q.answerText, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.toggleLike(q.id) }) {
                    Icon(
                        imageVector = if (q.likedByMe) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = "Like",
                        tint = if (q.likedByMe) Color(0xFFE84C7B) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    "${q.likes}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (showAuthor) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Share",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable {
                            val target = answerer
                            if (target != null) {
                                vm.trackEvent("answer_card_shared")
                                scope?.launch {
                                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                        AnswerCard.share(context, q, target)
                                    }
                                }
                            }
                        },
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Report",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clickable { reportingQuestion = true },
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    timeAgo(q.answeredAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    // Story interactions from the feed: view + like, or open a DM with the author.
    viewingStory?.let { story ->
        val owner = answerer ?: return@let
        StoryViewerDialog(
            story = story,
            owner = owner,
            onDismiss = { viewingStoryId = null },
            onToggleLike = { vm.toggleStoryLike(story.id) },
            onMessage = {
                viewingStoryId = null
                scope?.launch {
                    vm.ensureConversation(owner.id, anonymous = true)?.let { onOpenChat?.invoke(it, owner.id) }
                }
            },
            onDelete = null,
            onReport = { reportingStory = story },
        )
    }
    reportingStory?.let { story ->
        ReportDialog(
            contentLabel = "story",
            onDismiss = { reportingStory = null },
            onSubmit = { reason ->
                vm.report("story", story.id, story.text, reason)
                scope?.launch { snackbarHostState?.showSnackbar("Thanks — reported. We'll take a look. 🛡️") }
                reportingStory = null
            },
        )
    }
    if (reportingQuestion) {
        ReportDialog(
            contentLabel = "answer",
            onDismiss = { reportingQuestion = false },
            onSubmit = { reason ->
                vm.report("question", q.id, q.text, reason)
                scope?.launch { snackbarHostState?.showSnackbar("Thanks — reported. We'll take a look. 🛡️") }
                reportingQuestion = false
            },
        )
    }
}

@Composable
fun EmptyState(text: String, emoji: String) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(emoji, fontSize = 40.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Count of tags two lists share (interest affinity). */
fun sharedTags(a: List<String>, b: List<String>): Int = a.count { it in b }

val SUGGESTED_TAGS = listOf(
    "books", "music", "tech", "life", "thoughts", "coffee", "travel", "art",
    "fitness", "gaming", "movies", "food", "science", "startups", "writing",
    "lo-fi", "memes", "fashion", "sports", "photography",
)

/** Interest picker: tap suggested chips (max [max]) or add your own. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagPicker(
    selected: List<String>,
    onToggle: (String) -> Unit,
    max: Int = 5,
    suggested: List<String> = SUGGESTED_TAGS,
) {
    Column {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            suggested.forEach { tag ->
                val picked = selected.contains(tag)
                TagChip(
                    tag = tag,
                    selected = picked,
                    onClick = {
                        if (picked) onToggle(tag)
                        else if (selected.size < max) onToggle(tag)
                    },
                )
            }
        }
    }
}
