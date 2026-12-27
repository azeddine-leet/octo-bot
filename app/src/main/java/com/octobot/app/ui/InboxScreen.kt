package com.octobot.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.octobot.app.MainViewModel
import com.octobot.app.data.AppState
import com.octobot.app.data.Question
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
fun InboxScreen(
    state: AppState,
    vm: MainViewModel,
    snackbarHostState: SnackbarHostState,
    scope: CoroutineScope,
) {
    val me = state.myUser ?: return
    var answering by remember { mutableStateOf<Question?>(null) }
    val pending = remember(state.questions, me) {
        state.questions.filter { it.toUserId == me.id && it.answerText.isEmpty() }.sortedByDescending { it.askedAt }
    }
    val answered = remember(state.questions, me) {
        state.questions.filter { it.toUserId == me.id && it.answerText.isNotEmpty() }.sortedByDescending { it.answeredAt }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text("Waiting for your answer", style = MaterialTheme.typography.titleMedium) }
        if (pending.isEmpty()) {
            item {
                Text(
                    "Nothing here — share your link and the questions will come! 🐙",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(pending, key = { it.id }) { q ->
            PendingQuestionCard(q, onAnswer = { answering = q })
        }
        if (answered.isNotEmpty()) {
            item {
                Spacer(Modifier.height(8.dp))
                Text("Answered", style = MaterialTheme.typography.titleMedium)
            }
            items(answered, key = { it.id }) { q ->
                QuestionCard(q = q, answerer = me, vm = vm, showAuthor = false)
            }
        }
    }

    answering?.let { q ->
        AnswerDialog(
            question = q,
            onDismiss = { answering = null },
            onPost = { text ->
                vm.answer(q.id, text)
                scope.launch { snackbarHostState.showSnackbar("Answer posted to your feed 🎉") }
                answering = null
            },
        )
    }
}

@Composable
private fun PendingQuestionCard(q: Question, onAnswer: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "Anonymous asked · ${timeAgo(q.askedAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Text(q.text, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(12.dp))
            Button(onClick = onAnswer) { Text("Answer") }
        }
    }
}

@Composable
private fun AnswerDialog(question: Question, onDismiss: () -> Unit, onPost: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Answer") },
        text = {
            Column {
                Text(
                    question.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(500) },
                    placeholder = { Text("Type your answer…") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (text.isNotBlank()) onPost(text.trim()) },
                enabled = text.isNotBlank(),
            ) { Text("Post answer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
