package com.octobot.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.octobot.app.MainViewModel
import com.octobot.app.data.AppState
import com.octobot.app.data.Story
import com.octobot.app.data.User
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
fun AskScreen(
    state: AppState,
    vm: MainViewModel,
    snackbarHostState: SnackbarHostState,
    scope: CoroutineScope,
    onOpenChat: (conversationId: String, peerId: String?) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<User?>(null) }
    var viewingStoryId by remember { mutableStateOf<String?>(null) }
    var blockingUser by remember { mutableStateOf<User?>(null) }
    var reportingStory by remember { mutableStateOf<Story?>(null) }
    var messageTarget by remember { mutableStateOf<User?>(null) }
    val me = state.myUser
    val viewingStory = viewingStoryId?.let { id -> state.stories.firstOrNull { it.id == id } }
    val viewingStoryOwner = viewingStory?.let { s -> state.users.firstOrNull { it.id == s.userId } }
    val users = remember(state.users, query, me) {
        val q = query.trim()
        val tagOnly = q.startsWith("#")
        val needle = q.removePrefix("#")
        state.users.filter { u ->
            when {
                q.isEmpty() -> true
                tagOnly -> u.tags.any { it.contains(needle, true) }
                else ->
                    u.displayName.contains(q, true) ||
                        u.username.contains(q, true) ||
                        u.tags.any { it.contains(q, true) }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.padding(16.dp, 16.dp, 16.dp, 4.dp),
        ) {
            Column(Modifier.padding(14.dp)) {
                Text("🤫 You're always anonymous", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(2.dp))
                Text(
                    "The receiver only sees the question — never your name.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search people or #tags…") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp, 12.dp),
        )
        LazyColumn(
            contentPadding = PaddingValues(16.dp, 4.dp, 16.dp, 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(users, key = { it.id }) { u ->
                val story = state.stories.firstOrNull { it.userId == u.id }
                val blocked = state.blockedIds.contains(u.id)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selected = u },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        StoryAvatar(
                            user = u,
                            size = 44.dp,
                            hasStory = story != null,
                            onClick = story?.let { { viewingStoryId = story.id } },
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(u.displayName, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "@${u.username}" + if (u.id == me?.id) " · you" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (u.tags.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    u.tags.take(4).forEach { tag -> TagChip(tag) }
                                    if (u.tags.size > 4) TagChip("+${u.tags.size - 4}")
                                }
                            }
                        }
                        if (u.id != me?.id) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("Ask", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.height(2.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "💬 Message",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.clickable {
                                            messageTarget = u
                                        },
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        if (blocked) "Blocked ✓" else "Block",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (blocked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.clickable {
                                            if (blocked) vm.setBlocked(u.id, false) else blockingUser = u
                                        },
                                    )
                                }
                            }
                        } else {
                            Text("Ask", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }

    selected?.let { u ->
        AskQuestionDialog(
            target = u,
            onDismiss = { selected = null },
            onSend = { text ->
                vm.ask(u.id, text)
                scope.launch {
                    snackbarHostState.showSnackbar("Question sent to @${u.username} — they'll never know it was you 🤫")
                }
                selected = null
            },
        )
    }

    // Message mode picker: named vs anonymous chat.
    messageTarget?.let { u ->
        AlertDialog(
            onDismissRequest = { messageTarget = null },
            title = { Text("Message @${u.username}") },
            text = {
                Column {
                    TextButton(
                        onClick = {
                            messageTarget = null
                            scope.launch {
                                vm.ensureConversation(u.id)?.let { onOpenChat(it, u.id) }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("💬 Message — they'll see who you are") }
                    TextButton(
                        onClick = {
                            messageTarget = null
                            scope.launch {
                                vm.ensureConversation(u.id, anonymous = true)?.let { onOpenChat(it, u.id) }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("🤫 Anonymous chat — you can reveal yourself later") }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { messageTarget = null }) { Text("Cancel") } },
        )
    }

    // Story viewer: like it, or open a DM with the author (named channel —
    // unlike the anonymous Ask flow).
    viewingStory?.let { story ->
        val owner = viewingStoryOwner ?: return@let
        StoryViewerDialog(
            story = story,
            owner = owner,
            onDismiss = { viewingStoryId = null },
            onToggleLike = { vm.toggleStoryLike(story.id) },
            onMessage = {
                viewingStoryId = null
                scope.launch {
                    vm.ensureConversation(owner.id)?.let { onOpenChat(it, owner.id) }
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
                scope.launch { snackbarHostState.showSnackbar("Thanks — reported. We'll take a look. 🛡️") }
                reportingStory = null
            },
        )
    }

    blockingUser?.let { u ->
        AlertDialog(
            onDismissRequest = { blockingUser = null },
            title = { Text("Block @${u.username}?") },
            text = {
                Text(
                    "They won't be able to send you questions anymore, and they won't be told. You can unblock them anytime from their row.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.setBlocked(u.id, true)
                        blockingUser = null
                    },
                ) { Text("Block", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { blockingUser = null }) { Text("Cancel") } },
        )
    }
}
