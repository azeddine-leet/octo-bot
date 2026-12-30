package com.octobot.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.octobot.app.MainViewModel
import com.octobot.app.data.AppState
import kotlinx.coroutines.CoroutineScope

@Composable
fun FeedScreen(
    state: AppState,
    vm: MainViewModel,
    snackbarHostState: SnackbarHostState,
    scope: CoroutineScope,
    onOpenChat: (conversationId: String, peerId: String?) -> Unit,
    onOpenRooms: () -> Unit,
    onOpenRoom: (roomId: String) -> Unit,
) {
    val answered = remember(state.questions) {
        state.questions.filter { it.answerText.isNotEmpty() }.sortedByDescending { it.answeredAt }
    }
    if (answered.isEmpty() && state.rooms.isEmpty()) {
        EmptyState("No answers yet — ask someone a question!", "💬")
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Clubs rail — the community surface on the feed.
        if (state.rooms.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Clubs", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = onOpenRooms) { Text("See all") }
                }
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(state.rooms.take(6), key = { it.id }) { room ->
                        RoomCard(
                            room = room,
                            compact = true,
                            onOpen = { onOpenRoom(room.id) },
                            onJoin = { vm.joinRoom(room.id) },
                            onLeave = { vm.leaveRoom(room.id) },
                        )
                    }
                }
            }
        }
        item { Text("Latest answers", style = MaterialTheme.typography.titleMedium) }
        if (answered.isEmpty()) {
            item {
                Text(
                    "No answers yet — ask someone a question!",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(answered, key = { it.id }) { q ->
            val answerer = state.users.firstOrNull { it.id == q.toUserId }
            QuestionCard(
                q = q,
                answerer = answerer,
                vm = vm,
                showAuthor = true,
                snackbarHostState = snackbarHostState,
                scope = scope,
                onOpenChat = onOpenChat,
            )
        }
    }
}
