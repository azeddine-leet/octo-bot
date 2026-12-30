package com.octobot.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
) {
    val answered = remember(state.questions) {
        state.questions.filter { it.answerText.isNotEmpty() }.sortedByDescending { it.answeredAt }
    }
    if (answered.isEmpty()) {
        EmptyState("No answers yet — ask someone a question!", "💬")
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text("Latest answers", style = MaterialTheme.typography.titleMedium) }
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
