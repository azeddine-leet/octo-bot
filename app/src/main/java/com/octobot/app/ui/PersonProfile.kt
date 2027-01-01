package com.octobot.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.octobot.app.MainViewModel
import kotlinx.coroutines.launch

/**
 * A person's storefront: who they are, what they've answered, and the two
 * doors in — an anonymous ask or an anonymous message. Block/Report live in
 * the ⋮ menu. This is the surface the octobot.me links will point at.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PersonProfileScreen(
    personId: String,
    vm: MainViewModel,
    onBack: () -> Unit,
    onOpenChat: (conversationId: String, peerId: String?) -> Unit,
) {
    val state by vm.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val person = state.users.firstOrNull { it.id == personId }
    val theirStory = state.stories.firstOrNull { it.userId == personId }
    val blocked = state.blockedIds.contains(personId)

    var asking by remember { mutableStateOf(false) }
    var viewingStory by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var showBlockDialog by remember { mutableStateOf(false) }
    var showReport by remember { mutableStateOf(false) }

    val error by vm.error.collectAsState()
    LaunchedEffect(error) {
        error?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearError()
        }
    }

    val theirAnswers = remember(state.questions, personId) {
        state.questions
            .filter { it.toUserId == personId && it.answerText.isNotEmpty() }
            .sortedByDescending { it.answeredAt }
    }
    val likesReceived = remember(theirAnswers) { theirAnswers.sumOf { it.likes } }

    if (person == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("This person isn't here anymore", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val p = requireNotNull(person)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("@${p.username}") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Actions")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (blocked) "Unblock" else "Block",
                                    color = if (blocked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                menuOpen = false
                                if (blocked) vm.setBlocked(personId, false) else showBlockDialog = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Report profile") },
                            onClick = {
                                menuOpen = false
                                showReport = true
                            },
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        StoryAvatar(
                            user = p,
                            size = 88.dp,
                            hasStory = theirStory != null,
                            onClick = if (theirStory != null) ({ viewingStory = true }) else null,
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(p.displayName, style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "@${p.username}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (p.bio.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                p.bio,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                        if (p.tags.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                p.tags.forEach { tag -> TagChip(tag) }
                            }
                        }
                        if (theirStory != null) {
                            Spacer(Modifier.height(16.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(50),
                            ) {
                                Text(
                                    "✨ Their story · ${storyTimeLeft(theirStory.createdAt)} left",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(Modifier.fillMaxWidth()) {
                            PersonStat(theirAnswers.size, "answers")
                            PersonStat(likesReceived, "likes")
                        }
                    }
                }
            }

            item {
                if (blocked) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "You blocked this p — unblock from the ⋮ menu to interact again.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { asking = true },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) { Text("Ask anonymously 🤫") }
                        FilledTonalButton(
                            onClick = {
                                scope.launch {
                                    vm.ensureConversation(p.id, anonymous = true)?.let { onOpenChat(it, p.id) }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(16.dp),
                        ) { Text("💬 Message") }
                    }
                }
            }

            item {
                Text(
                    "Their answers",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (theirAnswers.isEmpty()) {
                item {
                    Text(
                        "Nothing answered yet — ask them something!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(theirAnswers, key = { it.id }) { q ->
                QuestionCard(q = q, answerer = p, vm = vm, showAuthor = false)
            }
        }
    }

    if (asking) {
        AskQuestionDialog(
            target = p,
            onDismiss = { asking = false },
            onSend = { text ->
                vm.ask(p.id, text)
                scope.launch {
                    snackbarHostState.showSnackbar("Question sent to @${p.username} — they'll never know it was you 🤫")
                }
                asking = false
            },
        )
    }

    if (viewingStory && theirStory != null) {
        StoryViewerDialog(
            story = theirStory,
            owner = p,
            onDismiss = { viewingStory = false },
            onToggleLike = { vm.toggleStoryLike(theirStory.id) },
            onMessage = {
                viewingStory = false
                scope.launch {
                    vm.ensureConversation(p.id, anonymous = true)?.let { onOpenChat(it, p.id) }
                }
            },
            onDelete = null,
            onReport = { showReport = true },
        )
    }

    if (showBlockDialog) {
        AlertDialog(
            onDismissRequest = { showBlockDialog = false },
            title = { Text("Block @${p.username}?") },
            text = {
                Text(
                    "They won't be able to send you questions or join rooms you host, and they won't be told. You can unblock them anytime from the ⋮ menu.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.setBlocked(p.id, true)
                        showBlockDialog = false
                    },
                ) { Text("Block", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showBlockDialog = false }) { Text("Cancel") } },
        )
    }

    if (showReport) {
        ReportDialog(
            contentLabel = "profile",
            onDismiss = { showReport = false },
            onSubmit = { reason ->
                vm.report("profile", p.id, p.displayName, reason)
                showReport = false
                scope.launch { snackbarHostState.showSnackbar("Thanks — reported. We'll take a look. 🛡️") }
            },
        )
    }
}

@Composable
private fun RowScope.PersonStat(count: Int, label: String) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$count", style = MaterialTheme.typography.titleLarge)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
