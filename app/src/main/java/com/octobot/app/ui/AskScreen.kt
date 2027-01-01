package com.octobot.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.octobot.app.MainViewModel
import com.octobot.app.data.AppState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * People — the directory. Rows are calm: tap a person to open their profile,
 * where Ask / Message / Block live. Stories stay one tap away on the ring.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AskScreen(
    state: AppState,
    vm: MainViewModel,
    snackbarHostState: SnackbarHostState,
    scope: CoroutineScope,
    onOpenChat: (conversationId: String, peerId: String?) -> Unit,
    onOpenPerson: (userId: String) -> Unit,
) {
    val me = state.myUser
    var query by rememberSaveable { mutableStateOf("") }
    var viewingStoryId by remember { mutableStateOf<String?>(null) }
    var reportingStory by remember { mutableStateOf<com.octobot.app.data.Story?>(null) }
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
                    "Questions and messages are anonymous — identity is yours to reveal.",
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
                val isMe = u.id == me?.id
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !isMe) { onOpenPerson(u.id) },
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
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(u.displayName, style = MaterialTheme.typography.titleSmall)
                                if (blocked) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "blocked",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                            Text(
                                "@${u.username}" + if (isMe) " · you" else "",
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
                    }
                }
            }
        }
    }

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
                    vm.ensureConversation(owner.id, anonymous = true)?.let { onOpenChat(it, owner.id) }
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
}
