package com.octobot.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.octobot.app.MainViewModel
import com.octobot.app.data.AppState
import com.octobot.app.data.User
import com.octobot.app.data.askPageUrl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
fun ProfileScreen(
    state: AppState,
    vm: MainViewModel,
    snackbarHostState: SnackbarHostState,
    scope: CoroutineScope,
) {
    val me = state.myUser ?: return
    var editing by remember { mutableStateOf(false) }
    var showStoryEditor by remember { mutableStateOf(false) }
    var viewingStoryId by remember { mutableStateOf<String?>(null) }
    val myStory = state.stories.firstOrNull { it.userId == me.id }
    val viewingStory = viewingStoryId?.let { id -> state.stories.firstOrNull { it.id == id } }
    val context = LocalContext.current
    val myAnswers = remember(state.questions, me) {
        state.questions.filter { it.toUserId == me.id && it.answerText.isNotEmpty() }.sortedByDescending { it.answeredAt }
    }
    val receivedCount = remember(state.questions, me) { state.questions.count { it.toUserId == me.id } }
    val likesReceived = remember(myAnswers) { myAnswers.sumOf { it.likes } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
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
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    StoryAvatar(
                        user = me,
                        size = 88.dp,
                        hasStory = myStory != null,
                        showAddBadge = true,
                        onClick = {
                            if (myStory != null) viewingStoryId = myStory.id else showStoryEditor = true
                        },
                    )
                    Spacer(Modifier.height(10.dp))
                    // Prominent story affordance — the ring alone was too easy to miss.
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.clickable {
                            if (myStory != null) viewingStoryId = myStory.id else showStoryEditor = true
                        },
                    ) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(if (myStory != null) "👀" else "✨", fontSize = 14.sp)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (myStory != null) "Your story · ${storyTimeLeft(myStory.createdAt)} left"
                                else "Add a story — share a thought",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(me.displayName, style = MaterialTheme.typography.headlineSmall)
                    Text("@${me.username}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    if (me.bio.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            me.bio,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (me.tags.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            me.tags.forEach { tag -> TagChip(tag) }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(50)) {
                        Row(
                            Modifier
                                .clickable { copyLink(context, me, snackbarHostState, scope) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                askPageUrl(me.username),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 240.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Copy", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth()) {
                        StatCell(myAnswers.size, "answers")
                        StatCell(receivedCount, "questions")
                        StatCell(likesReceived, "likes")
                    }
                    Spacer(Modifier.height(16.dp))
                    // Inbox pause: drop anonymous questions silently while off.
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Accept anonymous questions", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "While off, new questions are silently dropped — nobody is told.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = me.allowQuestions,
                            onCheckedChange = { vm.updateProfile(me.copy(allowQuestions = it)) },
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { editing = true }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Edit profile")
                        }
                        OutlinedButton(onClick = { vm.signOut() }, modifier = Modifier.weight(1f)) {
                            Text("Sign out")
                        }
                    }
                }
            }
        }
        item { Text("My answers", style = MaterialTheme.typography.titleMedium) }
        if (myAnswers.isEmpty()) {
            item {
                Text(
                    "Answer a question and it will show up here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(myAnswers, key = { it.id }) { q ->
            QuestionCard(q = q, answerer = me, vm = vm, showAuthor = false)
        }
    }

    if (editing) {
        EditProfileDialog(
            current = me,
            onDismiss = { editing = false },
            onSave = { u ->
                vm.updateProfile(u)
                editing = false
            },
        )
    }

    if (showStoryEditor) {
        StoryEditorDialog(
            onDismiss = { showStoryEditor = false },
            onPost = { text ->
                vm.postStory(text)
                showStoryEditor = false
            },
        )
    }

    // Own story: no "message to self" — just like + delete.
    viewingStory?.let { story ->
        StoryViewerDialog(
            story = story,
            owner = state.users.firstOrNull { it.id == story.userId } ?: me,
            onDismiss = { viewingStoryId = null },
            onToggleLike = { vm.toggleStoryLike(story.id) },
            onMessage = null,
            onDelete = {
                vm.deleteStory()
                viewingStoryId = null
            },
        )
    }
}

@Composable
private fun RowScope.StatCell(count: Int, label: String) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$count", style = MaterialTheme.typography.titleLarge)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun copyLink(context: Context, me: User, snackbarHostState: SnackbarHostState, scope: CoroutineScope) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("OctoBot link", askPageUrl(me.username)))
    scope.launch { snackbarHostState.showSnackbar("Profile link copied 📋") }
}

@Composable
private fun EditProfileDialog(current: User, onDismiss: () -> Unit, onSave: (User) -> Unit) {
    var name by rememberSaveable { mutableStateOf(current.displayName) }
    var bio by rememberSaveable { mutableStateOf(current.bio) }
    var emoji by rememberSaveable { mutableStateOf(current.emoji) }
    var color by rememberSaveable { mutableStateOf(current.colorHex) }
    var tags by rememberSaveable { mutableStateOf(ArrayList(current.tags)) }
    var tagInput by rememberSaveable { mutableStateOf("") }

    val normalizedTag = tagInput.trim().lowercase().replace(Regex("\\s+"), " ")
    val tagError = when {
        tagInput.isBlank() -> null
        normalizedTag.length < 2 -> "Tags need at least 2 characters"
        !TAG_REGEX.matches(normalizedTag) -> "Letters, numbers, spaces, - and _ only"
        tags.any { it.equals(normalizedTag, ignoreCase = true) } -> "That tag is already added"
        tags.size >= MAX_TAGS -> "You've reached $MAX_TAGS tags"
        else -> null
    }
    val canAdd = tagInput.isNotBlank() && tagError == null
    val addTag = {
        if (canAdd) {
            tags.add(normalizedTag)
            tagInput = ""
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit profile") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(24) },
                    label = { Text("Display name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = bio,
                    onValueChange = { bio = it.take(120) },
                    label = { Text("Bio") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Interest tags (${tags.size}/$MAX_TAGS)",
                    style = MaterialTheme.typography.labelLarge,
                )
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = tagInput,
                    onValueChange = { tagInput = it.take(24) },
                    placeholder = { Text("Add a tag, e.g. coffee") },
                    singleLine = true,
                    isError = tagError != null,
                    supportingText = tagError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { addTag() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                if (tags.isEmpty()) {
                    Text(
                        "No tags yet — add a few so people can find you by interest.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        tags.forEach { tag ->
                            TagChip(tag, onRemove = { tags.remove(tag) })
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    AVATAR_EMOJIS.forEach { e ->
                        Box(
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(if (e == emoji) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { emoji = e },
                            contentAlignment = Alignment.Center,
                        ) { Text(e, fontSize = 18.sp) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row {
                    AVATAR_COLORS.forEach { c ->
                        Box(
                            modifier = Modifier
                                .padding(end = 6.dp)
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(parseHexColor(c))
                                .clickable { color = c },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        current.copy(
                            displayName = name.trim().ifEmpty { current.displayName },
                            bio = bio.trim(),
                            emoji = emoji,
                            colorHex = color,
                            tags = tags.toList(),
                        ),
                    )
                },
                enabled = name.isNotBlank(),
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private const val MAX_TAGS = 15
private val TAG_REGEX = Regex("^[a-z0-9][a-z0-9 _-]{1,23}$")
