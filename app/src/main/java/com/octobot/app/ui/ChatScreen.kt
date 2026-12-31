package com.octobot.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.octobot.app.MainViewModel
import com.octobot.app.data.Conversation
import com.octobot.app.data.Message
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

const val MAX_AUDIO_SECONDS = 60

/** One DM thread: text, replies, media (photo/GIF/video/voice), delete semantics. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: MainViewModel, conversationId: String, peerId: String?, onBack: () -> Unit) {
    val state by vm.state.collectAsState()
    val messages by vm.chatMessages.collectAsState()
    val peer by vm.chatPeer.collectAsState()
    val conversation by vm.chatConversation.collectAsState()
    val replyTo by vm.chatReplyTo.collectAsState()
    val loadingOlder by vm.chatLoadingOlder.collectAsState()
    val me = state.myUser
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    var draft by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    var selectedMessage by remember { mutableStateOf<Message?>(null) }
    var showAttachSheet by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }
    var showRevealDialog by remember { mutableStateOf(false) }

    // Anonymous chat presentation: the recipient sees a mask until revealed.
    val anonMasked = conversation?.anonymous == true && conversation?.revealed != true && conversation?.iAmInitiator != true
    val canReveal = conversation?.anonymous == true && conversation?.revealed != true && conversation?.iAmInitiator == true

    // System back deselects the message (standard Android pattern); with no
    // selection, back closes the chat as usual.
    BackHandler(enabled = selectedMessage != null) {
        selectedMessage = null
    }

    // Recording state
    var recording by remember { mutableStateOf(false) }
    var recordSeconds by remember { mutableIntStateOf(0) }
    val recorder = remember { MediaRecorder() }
    var recordFile by remember { mutableStateOf<File?>(null) }

    val error by vm.error.collectAsState()
    LaunchedEffect(error) {
        error?.let {
            snackbarHostState.showSnackbar(it)
            vm.clearError()
        }
    }

    LaunchedEffect(conversationId) {
        vm.openChat(conversationId, peerId)
        while (true) {
            delay(5_000)
            vm.pollChat()
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            vm.closeChat()
            runCatching { if (recording) recorder.stop() }
            runCatching { recorder.release() }
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
            .collect { topIndex ->
                if (topIndex != null && messages.isNotEmpty() && topIndex >= messages.size - 4) {
                    vm.loadOlderMessages()
                }
            }
    }

    // Recording timer (+ auto-stop at the cap).
    LaunchedEffect(recording) {
        recordSeconds = 0
        while (recording) {
            delay(1_000)
            recordSeconds++
            if (recordSeconds >= MAX_AUDIO_SECONDS) {
                recording = false
                runCatching { recorder.stop() }
                runCatching { recorder.reset() }
                val file = recordFile
                recordFile = null
                uploading = true
                val bytes = file?.let { runCatching { it.readBytes() }.getOrNull() }
                val path = bytes?.let { vm.uploadChatMedia(it, "m4a") }
                if (path != null) vm.sendChatMedia("audio", path)
                uploading = false
                file?.delete()
                break
            }
        }
    }

    fun startRecording() {
        val file = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
        runCatching {
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setOutputFile(file.absolutePath)
            recorder.prepare()
            recorder.start()
            recordFile = file
            recording = true
        }.onFailure { e ->
            scope.launch { snackbarHostState.showSnackbar("Couldn't start recording: ${e.message}") }
        }
    }

    fun stopRecordingAndSend() {
        runCatching { if (recording) recorder.stop() }
        runCatching { recorder.reset() }
        recording = false
        val file = recordFile ?: return
        recordFile = null
        uploading = true
        scope.launch {
            val bytes = runCatching { file.readBytes() }.getOrNull()
            val path = bytes?.let { vm.uploadChatMedia(it, "m4a") }
            if (path != null) vm.sendChatMedia("audio", path)
            uploading = false
            file.delete()
        }
    }

    fun handlePickedMedia(uri: Uri, video: Boolean) {
        scope.launch {
            val resolver = context.contentResolver
            val mime = resolver.getType(uri) ?: return@launch
            val extension = when {
                mime == "image/jpeg" -> "jpg"
                mime == "image/png" -> "png"
                mime == "image/webp" -> "webp"
                mime == "image/gif" -> "gif"
                mime == "video/mp4" -> "mp4"
                else -> {
                    snackbarHostState.showSnackbar(if (video) "Only MP4 videos are supported" else "Unsupported image format")
                    return@launch
                }
            }
            val bytes = runCatching { resolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
                ?: return@launch
            val maxBytes = if (video) 25L * 1024 * 1024 else 5L * 1024 * 1024
            if (bytes.size > maxBytes) {
                snackbarHostState.showSnackbar(if (video) "Video must be under 25 MB" else "Image must be under 5 MB")
                return@launch
            }
            if (video) {
                val retriever = MediaMetadataRetriever()
                val durationMs = runCatching {
                    retriever.setDataSource(context, uri)
                    retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L
                }.getOrDefault(0L)
                retriever.release()
                if (durationMs > MAX_VIDEO_SECONDS * 1000L) {
                    snackbarHostState.showSnackbar("Keep videos under $MAX_VIDEO_SECONDS seconds")
                    return@launch
                }
            }
            uploading = true
            val path = vm.uploadChatMedia(bytes, extension)
            if (path != null) vm.sendChatMedia(if (video) "video" else "image", path)
            uploading = false
        }
    }

    // Photo/GIF + video pickers
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { handlePickedMedia(it, video = false) }
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { handlePickedMedia(it, video = true) }
    }

    // Microphone permission
    val recordPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording() else scope.launch { snackbarHostState.showSnackbar("Microphone permission needed for voice messages") }
    }
    fun requestRecord() {
        val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (ok) startRecording() else recordPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            AnimatedContent(
                targetState = selectedMessage,
                transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(110)) },
                label = "chatTopBar",
            ) { sel ->
                if (sel == null) {
                    CenterAlignedTopAppBar(
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (anonMasked) {
                                    Text("👽", fontSize = 22.sp)
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            "Unknown #${conversation?.anonHandle ?: "?"}",
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                        Text(
                                            "They can reveal themselves later",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                } else if (peer != null) {
                                    val lastActive = conversation?.peerLastActiveAt
                                    val online = lastActive != null &&
                                        System.currentTimeMillis() - lastActive < ONLINE_WINDOW_MS
                                    val iAmInitiator = conversation?.iAmInitiator == true
                                    val unrevealedAnon = conversation?.anonymous == true && conversation?.revealed != true
                                    UserAvatar(peer!!, 32.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(peer!!.displayName, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            when {
                                                unrevealedAnon && iAmInitiator ->
                                                    "They see you as 👽 Unknown #${conversation?.anonHandle ?: "?"}"
                                                online -> "Online now"
                                                lastActive != null -> "last seen ${timeAgo(lastActive)}"
                                                else -> "@${peer!!.username}"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (online) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                } else {
                                    Text("Chat", style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        },
                        navigationIcon = {
                            IconButton(onClick = onBack) {
                                Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                            }
                        },
                    )
                } else {
                    val mine = sel.senderId == me?.id
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .statusBarsPadding()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = CircleShape,
                            ) {
                                Text(
                                    "1",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp),
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                when {
                                    sel.deletedForEveryone -> "Message deleted"
                                    sel.mediaKind == "image" -> "Photo"
                                    sel.mediaKind == "video" -> "Video"
                                    sel.mediaKind == "audio" -> "Voice message"
                                    else -> sel.text
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.weight(1f),
                            )
                            ActionPill(
                                icon = ReplyIcon,
                                label = "Reply",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                enabled = !sel.deletedForEveryone,
                                onClick = {
                                    vm.chatReplyTo.value = sel
                                    selectedMessage = null
                                },
                            )
                            if (sel.mediaKind == "text" && !sel.deletedForEveryone) {
                                ActionPill(
                                    icon = CopyIcon,
                                    label = "Copy",
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(
                                        alpha = if (isSystemInDarkTheme()) 0.45f else 1f,
                                    ),
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    onClick = {
                                        clipboard.setText(AnnotatedString(sel.text))
                                        scope.launch { snackbarHostState.showSnackbar("Copied 📋") }
                                        selectedMessage = null
                                    },
                                )
                            }
                            ActionPill(
                                icon = DeleteIcon,
                                label = "Delete",
                                containerColor = if (isSystemInDarkTheme())
                                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)
                                else MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = LanternTide.signalRose(),
                                enabled = !sel.deletedForEveryone,
                                onClick = {
                                    if (mine) vm.deleteChatMessage(sel) else vm.deleteChatMessageForMe(sel)
                                    selectedMessage = null
                                },
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
        ) {
            if (messages.isEmpty() && !loadingOlder) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        "Say hi to ${peer?.displayName?.split(" ")?.firstOrNull() ?: "them"} 👋",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    state = listState,
                    reverseLayout = true,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (loadingOlder || uploading) {
                        item(key = "progress") {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            }
                        }
                    }
                    itemsIndexed(messages, key = { _, m -> m.id }) { index, m ->
                        val mine = m.senderId == me?.id
                        fun sameRun(other: Message?): Boolean = other != null &&
                            other.senderId == m.senderId &&
                            !other.deletedForEveryone &&
                            kotlin.math.abs(m.sentAt - other.sentAt) < GROUP_WINDOW_MS

                        val newer = messages.getOrNull(index - 1) // visually below
                        val older = messages.getOrNull(index + 1) // visually above
                        val position = when {
                            !sameRun(newer) && !sameRun(older) -> BubblePosition.Single
                            !sameRun(older) -> BubblePosition.First
                            !sameRun(newer) -> BubblePosition.Last
                            else -> BubblePosition.Middle
                        }
                        val showChip = !sameRun(newer) // timestamp under the run's bottom bubble

                        Row(
                            Modifier
                                .fillMaxWidth()
                                .animateItem()
                                .padding(top = if (sameRun(newer)) 3.dp else 14.dp),
                            horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
                        ) {
                            Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start) {
                                if (m.senderId == null && !sameRun(newer)) {
                                    Text(
                                        "👽 Unknown #${conversation?.anonHandle ?: "?"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 3.dp),
                                    )
                                }
                                ChatMessageContent(
                                    message = m,
                                    mine = mine,
                                    myId = me?.id,
                                    peerName = peer?.displayName,
                                    maskedLabel = if (anonMasked) "👽 Unknown #${conversation?.anonHandle ?: "?"}" else null,
                                    position = position,
                                    onLongPress = { selectedMessage = m },
                                    selected = selectedMessage?.id == m.id,
                                )
                                if (showChip) {
                                    val readByPeer = mine && conversation?.peerLastReadAt != null &&
                                        m.sentAt <= conversation!!.peerLastReadAt!!
                                    Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(
                                            alpha = if (isSystemInDarkTheme()) 0.35f else 0.8f,
                                        ),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.padding(top = 5.dp),
                                    ) {
                                        Text(
                                            timeAgo(m.sentAt) + if (readByPeer) " · Read" else "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (readByPeer) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Reveal banner for the anonymous initiator.
            if (canReveal) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "🤫 You're chatting anonymously",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { showRevealDialog = true }) {
                            Text("Reveal yourself", color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
            }

            // Reply context bar.
            AnimatedVisibility(
                visible = replyTo != null,
                enter = fadeIn(tween(180)) + slideInVertically(tween(180)) { -it / 2 },
                exit = fadeOut(tween(120)),
            ) {
                replyTo?.let { reply ->
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier
                                    .width(3.dp)
                                    .height(32.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Replying to ${if (reply.senderId == me?.id) "yourself" else peer?.displayName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    when {
                                        reply.deletedForEveryone -> "Message deleted"
                                        reply.mediaKind != "text" -> mediaLabel(reply.mediaKind)
                                        else -> reply.text
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            IconButton(onClick = { vm.chatReplyTo.value = null }, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = "Cancel reply",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // Input bar (or recording bar).
            if (recording) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(LanternTide.signalRose()),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "Recording… 0:${recordSeconds.toString().padStart(2, '0')} / $MAX_AUDIO_SECONDS s",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { recording = false; runCatching { recorder.stop() }; runCatching { recorder.reset() }; recordFile?.delete(); recordFile = null }) {
                        Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(
                        onClick = { stopRecordingAndSend() },
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                    ) {
                        Icon(
                            Icons.Filled.Send,
                            contentDescription = "Send voice message",
                            tint = if (isSystemInDarkTheme()) Color(0xFF14121D) else Color.White,
                        )
                    }
                }
            } else {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    IconButton(
                        onClick = { showAttachSheet = true },
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(
                                MaterialTheme.colorScheme.surfaceVariant.copy(
                                    alpha = if (isSystemInDarkTheme()) 0.45f else 1f,
                                ),
                            ),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Attach", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(4.dp))
                    val fieldInteraction = remember { MutableInteractionSource() }
                    val fieldFocused by fieldInteraction.collectIsFocusedAsState()
                    val borderColor by animateColorAsState(
                        if (fieldFocused) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant.copy(
                            alpha = if (isSystemInDarkTheme()) 0.45f else 1f,
                        ),
                        animationSpec = tween(180),
                        label = "fieldBorder",
                    )
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it.take(1000) },
                        placeholder = {
                            Text(
                                "Message…",
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            )
                        },
                        shape = RoundedCornerShape(26.dp),
                        maxLines = 4,
                        interactionSource = fieldInteraction,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(
                                alpha = if (isSystemInDarkTheme()) 0.40f else 0.50f,
                            ),
                            focusedBorderColor = borderColor,
                            unfocusedBorderColor = borderColor,
                        ),
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = {
                            if (draft.isNotBlank()) {
                                vm.sendChat(draft.trim())
                                draft = ""
                            }
                        }),
                    )
                    Spacer(Modifier.width(8.dp))
                    // Messenger-style: mic when idle, send once there's text.
                    if (draft.isBlank()) {
                        IconButton(
                            onClick = { requestRecord() },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                        ) {
                            Icon(
                                MicIcon,
                                contentDescription = "Record voice message",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    } else {
                        IconButton(
                            onClick = {
                                if (draft.isNotBlank()) {
                                    vm.sendChat(draft.trim())
                                    draft = ""
                                }
                            },
                            enabled = draft.isNotBlank(),
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        ) {
                            Icon(
                                Icons.Filled.Send,
                                contentDescription = "Send",
                                tint = if (isSystemInDarkTheme()) Color(0xFF14121D) else Color.White,
                            )
                        }
                    }
                }
            }
        }
    }

    // Reveal confirmation.
    if (showRevealDialog) {
        AlertDialog(
            onDismissRequest = { showRevealDialog = false },
            title = { Text("Reveal yourself?") },
            text = {
                Text(
                    "They'll see who you are — including your past messages in this chat. This can't be undone.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.revealConversation(conversationId)
                        showRevealDialog = false
                    },
                ) { Text("Reveal") }
            },
            dismissButton = { TextButton(onClick = { showRevealDialog = false }) { Text("Cancel") } },
        )
    }

    // Attachment sheet.
    if (showAttachSheet) {
        AlertDialog(
            onDismissRequest = { showAttachSheet = false },
            title = { Text("Attach") },
            text = {
                Column {
                    TextButton(
                        onClick = {
                            showAttachSheet = false
                            photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("📷 Photo or GIF") }
                    TextButton(
                        onClick = {
                            showAttachSheet = false
                            videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("🎬 Video (up to $MAX_VIDEO_SECONDS s)") }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showAttachSheet = false }) { Text("Cancel") } },
        )
    }
}

private const val GROUP_WINDOW_MS = 5 * 60_000L
private const val ONLINE_WINDOW_MS = 3 * 60_000L

/** Icon + label pill used in the selection action bar. */
@Composable
private fun ActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    contentColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    containerColor: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Transparent,
    enabled: Boolean = true,
) {
    val tint = contentColor.copy(alpha = if (enabled) 1f else 0.35f)
    Row(
        Modifier
            .clip(RoundedCornerShape(17.dp))
            .background(if (enabled) containerColor else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = tint)
    }
}

// Reply/Copy/Delete icons (not in the core icon set — embedded directly).
private val ReplyIcon: androidx.compose.ui.graphics.vector.ImageVector by lazy {
    androidx.compose.ui.graphics.vector.ImageVector.Builder(
        name = "Reply", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(
        pathData = androidx.compose.ui.graphics.vector.addPathNodes("M10 9V5l-7 7 7 7v-4.1c5 0 8.5 1.6 11 5.1-1-5-4-10-11-11z"),
        fill = androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.Color.Black),
    ).build()
}

private val CopyIcon: androidx.compose.ui.graphics.vector.ImageVector by lazy {
    androidx.compose.ui.graphics.vector.ImageVector.Builder(
        name = "Copy", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(
        pathData = androidx.compose.ui.graphics.vector.addPathNodes(
            "M16 1H4c-1.1 0-2 .9-2 2v14h2V3h12V1zm3 4H8c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h11c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2zm0 16H8V7h11v14z",
        ),
        fill = androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.Color.Black),
    ).build()
}

private val DeleteIcon: androidx.compose.ui.graphics.vector.ImageVector by lazy {
    androidx.compose.ui.graphics.vector.ImageVector.Builder(
        name = "Delete", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
    ).addPath(
        pathData = androidx.compose.ui.graphics.vector.addPathNodes(
            "M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z",
        ),
        fill = androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.Color.Black),
    ).build()
}

// Mic icon (not in the core icon set — embedded directly).
private val MicIcon: androidx.compose.ui.graphics.vector.ImageVector by lazy {
    androidx.compose.ui.graphics.vector.ImageVector.Builder(
        name = "Mic",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).addPath(
        pathData = androidx.compose.ui.graphics.vector.addPathNodes(
            "M12 14c1.66 0 2.99-1.34 2.99-3L15 5c0-1.66-1.34-3-3-3S9 3.34 9 5v6c0 1.66 1.34 3 3 3zm5.3-3c0 3-2.54 5.1-5.3 5.1S6.7 14 6.7 11H5c0 3.41 2.72 6.23 6 6.72V21h2v-3.28c3.28-.48 6-3.3 6-6.72h-1.7z",
        ),
        fill = androidx.compose.ui.graphics.SolidColor(androidx.compose.ui.graphics.Color.Black),
    ).build()
}

private fun mediaLabel(kind: String): String = when (kind) {
    "image" -> "📷 Photo"
    "video" -> "🎬 Video"
    "audio" -> "🎤 Voice message"
    else -> "Message"
}
