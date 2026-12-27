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
import com.octobot.app.data.User
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
fun AskScreen(
    state: AppState,
    vm: MainViewModel,
    snackbarHostState: SnackbarHostState,
    scope: CoroutineScope,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var selected by remember { mutableStateOf<User?>(null) }
    var viewingStoryId by remember { mutableStateOf<String?>(null) }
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
                        Text("Ask", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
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

    // Story viewer: like it, or send a message (an anonymous question — the
    // app's messaging model: the receiver never learns who sent it).
    viewingStory?.let { story ->
        val owner = viewingStoryOwner ?: return@let
        StoryViewerDialog(
            story = story,
            owner = owner,
            onDismiss = { viewingStoryId = null },
            onToggleLike = { vm.toggleStoryLike(story.id) },
            onMessage = {
                viewingStoryId = null
                selected = owner
            },
            onDelete = null,
        )
    }
}

@Composable
private fun AskQuestionDialog(target: User, onDismiss: () -> Unit, onSend: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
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
