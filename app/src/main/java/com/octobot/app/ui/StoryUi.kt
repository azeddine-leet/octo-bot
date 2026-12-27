package com.octobot.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.octobot.app.data.Story
import com.octobot.app.data.User

private const val STORY_TTL_MS = 24 * 60 * 60 * 1000L

/** How long until the story expires, e.g. "3h" or "45m". */
fun storyTimeLeft(createdAt: Long): String {
    val left = STORY_TTL_MS - (System.currentTimeMillis() - createdAt)
    return when {
        left <= 0 -> "expired"
        left < 3_600_000L -> "${(left / 60_000L).coerceAtLeast(1)}m"
        else -> "${left / 3_600_000L}h"
    }
}

/**
 * Avatar with the classic story ring. [onClick] makes the whole avatar tappable;
 * [showAddBadge] adds a small "+" (own profile, no active story).
 */
@Composable
fun StoryAvatar(
    user: User,
    size: Dp,
    hasStory: Boolean,
    onClick: (() -> Unit)? = null,
    showAddBadge: Boolean = false,
) {
    Box(
        modifier = Modifier
            .size(size + 10.dp)
            .clip(CircleShape)
            .then(
                if (hasStory) Modifier.border(3.dp, MaterialTheme.colorScheme.secondary, CircleShape)
                else Modifier,
            )
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        UserAvatar(user, size - 4.dp)
        if (showAddBadge && !hasStory) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondary)
                    .border(2.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text("+", color = Color.White, fontSize = 15.sp) }
        }
    }
}

/** Read a story: react with a like, send a message, or (own story) delete it. */
@Composable
fun StoryViewerDialog(
    story: Story,
    owner: User,
    onDismiss: () -> Unit,
    onToggleLike: () -> Unit,
    onMessage: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    onReport: (() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UserAvatar(owner, 36.dp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(owner.displayName, style = MaterialTheme.typography.titleSmall)
                    Text(
                        "@${owner.username} · expires in ${storyTimeLeft(story.createdAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        text = {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(story.text, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
            }
        },
        confirmButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onToggleLike) {
                    Icon(
                        imageVector = if (story.likedByMe) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = "Like story",
                        tint = if (story.likedByMe) Color(0xFFE84C7B) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    "${story.likes}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                if (onReport != null) {
                    TextButton(onClick = onReport) { Text("Report") }
                }
                if (onMessage != null) {
                    TextButton(onClick = onMessage) { Text("Message 💬") }
                }
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("Delete") }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** Post a new story (replaces any active one). */
@Composable
fun StoryEditorDialog(onDismiss: () -> Unit, onPost: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add a story") },
        text = {
            Column {
                Text(
                    "Share a thought — it disappears after 24 hours.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(200) },
                    placeholder = { Text("What's on your mind?") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (text.isNotBlank()) onPost(text.trim()) },
                enabled = text.isNotBlank(),
            ) { Text("Post") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The anonymous-question dialog — shared by the Ask tab and story viewers. */
@Composable
fun AskQuestionDialog(target: User, onDismiss: () -> Unit, onSend: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ask ${target.displayName}") },
        text = {
            Column {
                Text(
                    "Your question is anonymous.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(300) },
                    placeholder = { Text("Type your question…") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (text.isNotBlank()) onSend(text.trim()) },
                enabled = text.isNotBlank(),
            ) { Text("Send") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private val REPORT_REASONS = listOf(
    "Spam or scam",
    "Harassment or bullying",
    "Sexual content",
    "Hate speech",
    "Self-harm",
    "Something else",
)

/** File a report: pick a reason, optionally add a note. Reports are anonymous. */
@Composable
fun ReportDialog(contentLabel: String, onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report $contentLabel") },
        text = {
            Column {
                Text(
                    "Reports are anonymous — the poster is never told who reported.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                REPORT_REASONS.forEach { reason ->
                    val chosen = selected == reason
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (chosen) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable { selected = reason }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (chosen) "●" else "○",
                            color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(reason, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(200) },
                    placeholder = { Text("Anything else? (optional)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val reason = selected ?: return@TextButton
                    onSubmit(if (note.isBlank()) reason else "$reason — ${note.trim()}")
                },
                enabled = selected != null,
            ) { Text("Submit") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
