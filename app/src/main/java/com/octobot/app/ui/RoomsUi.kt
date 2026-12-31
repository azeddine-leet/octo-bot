package com.octobot.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.octobot.app.MainViewModel
import com.octobot.app.data.Room
import com.octobot.app.data.RoomComment
import com.octobot.app.data.RoomPost
import kotlinx.coroutines.launch

/** A room (club) card — full-width in the list, compact in the feed rail. */
@Composable
fun RoomCard(
    room: Room,
    compact: Boolean = false,
    onOpen: () -> Unit,
    onJoin: () -> Unit,
    onLeave: () -> Unit,
) {
    val full = room.memberCap != null && room.memberCount >= room.memberCap && !room.iAmMember
    Card(
        modifier = Modifier
            .then(if (compact) Modifier.widthIn(min = 200.dp, max = 230.dp) else Modifier.fillMaxWidth())
            .clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(if (compact) 12.dp else 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(if (compact) 32.dp else 40.dp)
                        .clip(CircleShape)
                        .background(parseHexColor(room.creatorColorHex).copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) { Text(room.creatorEmoji, fontSize = if (compact) 16.sp else 20.sp) }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        room.name,
                        style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (room.creatorIsBot)
                            "🤖 AI-hosted · ${room.memberCount}${room.memberCap?.let { "/$it" } ?: ""} members"
                        else
                            "hosted by @${room.creatorUsername} · ${room.memberCount}${room.memberCap?.let { "/$it" } ?: ""} members",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                when {
                    full -> OutlinedButton(onClick = {}, enabled = false) { Text("Full") }
                    !room.iAmMember -> FilledTonalButton(onClick = onJoin) { Text("Join") }
                    else -> OutlinedButton(onClick = onLeave) { Text("Leave") }
                }
            }
            if (room.description.isNotEmpty() && !compact) {
                Spacer(Modifier.height(8.dp))
                Text(
                    room.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (room.tags.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    room.tags.take(if (compact) 2 else 4).forEach { tag -> TagChip(tag) }
                }
            }
        }
    }
}

/** Browse all rooms + create one. Route: "rooms". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomsScreen(
    vm: MainViewModel,
    onBack: () -> Unit,
    onOpenRoom: (String) -> Unit,
) {
    val state by vm.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var creating by remember { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }

    val error by vm.error.collectAsState()
    LaunchedEffect(error) {
        error?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearError()
        }
    }

    val allTags = remember(state.rooms) { state.rooms.flatMap { it.tags }.distinct().sorted() }
    val rooms = remember(state.rooms, filter) {
        if (filter == null) state.rooms else state.rooms.filter { filter in it.tags }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Rooms") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "Back") }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { creating = true }) {
                Icon(Icons.Filled.Add, contentDescription = "New room")
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text("Clubs", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Interest-first rooms where everyone is anonymous. Join to ask, host to moderate.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (allTags.isNotEmpty()) {
                item {
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        TagChip(
                            tag = "All",
                            selected = filter == null,
                            onClick = { filter = null },
                        )
                        Spacer(Modifier.width(6.dp))
                        allTags.forEach { tag ->
                            TagChip(
                                tag = tag,
                                selected = filter == tag,
                                onClick = { filter = if (filter == tag) null else tag },
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                    }
                }
            }
            if (rooms.isEmpty()) {
                item {
                    EmptyState(
                        if (filter != null) "No rooms with #$filter yet — start one!" else "No rooms yet — create the first club 🏠",
                        "🏠",
                    )
                }
            }
            items(rooms, key = { it.id }) { room ->
                RoomCard(
                    room = room,
                    onOpen = { onOpenRoom(room.id) },
                    onJoin = {
                        vm.joinRoom(room.id)
                        scope.launch { snackbarHostState.showSnackbar("Welcome to ${room.name} 🎉") }
                    },
                    onLeave = { vm.leaveRoom(room.id) },
                )
            }
        }
    }

    if (creating) {
        CreateRoomDialog(
            onDismiss = { creating = false },
            onCreate = { name, description, tags, cap ->
                scope.launch {
                    val id = vm.createRoom(name, description, tags, cap)
                    if (id != null) {
                        creating = false
                        onOpenRoom(id)
                    }
                }
            },
        )
    }
}

/** One room: anonymous asks + comments. Route: "room/{roomId}". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomScreen(
    roomId: String,
    vm: MainViewModel,
    onBack: () -> Unit,
) {
    val state by vm.state.collectAsState()
    val posts by vm.roomPosts.collectAsState()
    val comments by vm.roomComments.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(roomId) {
        if (vm.currentRoomId.value != roomId) vm.openRoom(roomId)
    }

    val error by vm.error.collectAsState()
    LaunchedEffect(error) {
        error?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearError()
        }
    }

    val room = state.rooms.firstOrNull { it.id == roomId }
    val isHost = posts.any { it.iAmHost }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(room?.name ?: "Room", style = MaterialTheme.typography.titleMedium, maxLines = 1)
                        room?.let {
                            Text(
                                "${it.memberCount}${it.memberCap?.let { cap -> "/$cap" } ?: ""} members · hosted by @${it.creatorUsername}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    room?.let { r ->
                        when {
                            !r.iAmMember -> TextButton(onClick = { vm.joinRoom(r.id) }) { Text("Join") }
                            else -> TextButton(onClick = { vm.leaveRoom(r.id) }) { Text("Leave") }
                        }
                    }
                },
            )
        },
        bottomBar = {
            room?.let { r ->
                if (r.iAmMember) {
                    RoomComposer(
                        placeholder = "Ask the room — you're anonymous 🤫",
                        onSend = { text ->
                            vm.createRoomPost(r.id, text)
                            scope.launch { snackbarHostState.showSnackbar("Posted to ${r.name} 🤫") }
                        },
                    )
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            room?.let { r ->
                if (r.description.isNotEmpty()) {
                    item {
                        Text(
                            r.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (r.tags.isNotEmpty()) {
                    item {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) { r.tags.forEach { tag -> TagChip(tag) } }
                    }
                }
                if (!r.iAmMember) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    if (r.memberCap != null && r.memberCount >= r.memberCap)
                                        "This club is full — you can still read everything."
                                    else "You're a guest — join to ask and comment.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
            if (posts.isEmpty()) {
                item {
                    EmptyState(
                        if (room?.iAmMember == true) "No asks yet — be the first to ask the room 🤫" else "This room is quiet for now",
                        "🤫",
                    )
                }
            }
            items(posts, key = { it.id }) { post ->
                RoomPostCard(
                    post = post,
                    comments = comments.filter { it.postId == post.id },
                    isHost = isHost,
                    vm = vm,
                    onExpand = { vm.loadRoomComments(post.id) },
                )
            }
        }
    }
}

/** One anonymous post + its comments (expand on tap). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun RoomPostCard(
    post: RoomPost,
    comments: List<RoomComment>,
    isHost: Boolean,
    vm: MainViewModel,
    onExpand: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var expanded by rememberSaveable(post.id) { mutableStateOf(false) }
    var showActions by remember { mutableStateOf(false) }
    var showReport by remember { mutableStateOf(false) }
    var commentText by rememberSaveable(post.id) { mutableStateOf("") }
    val canDelete = post.iAmAuthor || post.iAmHost

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = { if (!expanded) onExpand(); expanded = !expanded },
                        onLongClick = { showActions = true },
                    ),
                verticalAlignment = Alignment.Top,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (post.isBot) "🤖" else "🤫", fontSize = 14.sp)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (post.isBot) "OctoBot host · ${timeAgo(post.createdAt)}" else "Anonymous · ${timeAgo(post.createdAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (post.isBot) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(post.text, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "💬 ${post.commentCount}${if (expanded) "" else " · tap to read"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (expanded) {
                Spacer(Modifier.height(6.dp))
                comments.forEach { c ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text("🤫", fontSize = 12.sp)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.text, style = MaterialTheme.typography.bodySmall)
                            Text(
                                timeAgo(c.createdAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            )
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = commentText,
                        onValueChange = { commentText = it.take(500) },
                        placeholder = { Text("Reply anonymously…") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (commentText.isNotBlank()) {
                                vm.createRoomComment(post.id, commentText.trim())
                                commentText = ""
                            }
                        },
                        enabled = commentText.isNotBlank(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    ) { Text("Send") }
                }
            }
        }
    }

    if (showActions) {
        AlertDialog(
            onDismissRequest = { showActions = false },
            title = { Text("Post") },
            text = { Text(post.text, maxLines = 3, overflow = TextOverflow.Ellipsis) },
            confirmButton = {},
            dismissButton = {
                Row {
                    if (canDelete) {
                        TextButton(
                            onClick = {
                                showActions = false
                                vm.deleteRoomPost(post.roomId, post.id)
                            },
                        ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    }
                    TextButton(
                        onClick = {
                            showActions = false
                            showReport = true
                        },
                    ) { Text("Report") }
                    TextButton(onClick = { showActions = false }) { Text("Close") }
                }
            },
        )
    }

    if (showReport) {
        ReportDialog(
            contentLabel = "room post",
            onDismiss = { showReport = false },
            onSubmit = { reason ->
                vm.report("room_post", post.id, post.text, reason)
                showReport = false
                scope.launch { snackbarHostState.showSnackbar("Reported — a mod will review it") }
            },
        )
    }
}

/** Bottom composer shared by the room screen. */
@Composable
private fun RoomComposer(placeholder: String, onSend: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(1000) },
                placeholder = { Text(placeholder) },
                modifier = Modifier.weight(1f),
                maxLines = 3,
                shape = RoundedCornerShape(20.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    if (text.isNotBlank()) {
                        onSend(text.trim())
                        text = ""
                    }
                },
                enabled = text.isNotBlank(),
                shape = CircleShape,
                contentPadding = PaddingValues(10.dp),
            ) { Text("🐙") }
        }
    }
}

/** Create a club: name, description, tags, optional member cap. */
@Composable
private fun CreateRoomDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, description: String, tags: List<String>, memberCap: Int?) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var tags by rememberSaveable { mutableStateOf(mutableListOf<String>()) }
    var tagInput by rememberSaveable { mutableStateOf("") }
    var capOn by rememberSaveable { mutableStateOf(false) }
    var cap by rememberSaveable { mutableStateOf("50") }

    val normalizedTag = tagInput.trim().lowercase().replace(Regex("\\s+"), " ")
    val tagError = when {
        tagInput.isBlank() -> null
        normalizedTag.length < 2 -> "Tags need at least 2 characters"
        !ROOM_TAG_REGEX.matches(normalizedTag) -> "Letters, numbers, spaces, - and _ only"
        tags.any { it.equals(normalizedTag, ignoreCase = true) } -> "That tag is already added"
        tags.size >= ROOM_MAX_TAGS -> "You've reached $ROOM_MAX_TAGS tags"
        else -> null
    }
    val addTag = {
        if (tagInput.isNotBlank() && tagError == null) {
            tags.add(normalizedTag)
            tagInput = ""
        }
    }
    val capValue = cap.toIntOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New room") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(60) },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(300) },
                    label = { Text("What is this club about?") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Text("Interest tags (${tags.size}/$ROOM_MAX_TAGS)", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = tagInput,
                    onValueChange = { tagInput = it.take(24) },
                    placeholder = { Text("Add a tag, e.g. books") },
                    singleLine = true,
                    isError = tagError != null,
                    supportingText = tagError?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (tags.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        tags.forEach { tag -> TagChip(tag, onRemove = { tags.remove(tag) }) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Limit members", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Scarcity makes it feel like a club",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = capOn, onCheckedChange = { capOn = it })
                }
                if (capOn) {
                    OutlinedTextField(
                        value = cap,
                        onValueChange = { cap = it.filter { ch -> ch.isDigit() }.take(4) },
                        label = { Text("Member cap (2–5000)") },
                        singleLine = true,
                        isError = capValue == null || capValue < 2 || capValue > 5000,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Every post and comment inside is anonymous — even you. You'll be the host and moderator.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val finalCap = if (capOn) capValue else null
                    if (finalCap == null && capOn) return@TextButton
                    onCreate(name.trim(), description.trim(), tags.toList(), finalCap)
                },
                enabled = name.trim().length >= 3,
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private const val ROOM_MAX_TAGS = 10
private val ROOM_TAG_REGEX = Regex("^[a-z0-9][a-z0-9 _-]{1,23}$")
