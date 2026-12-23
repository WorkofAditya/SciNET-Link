package com.workofaditya.scinet

import android.Manifest
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.delay

private val MessengerBackground = Color(0xFF080B10)
private val MessengerPanel = Color(0xFF121923)
private val MessengerText = Color(0xFFEAF1F4)
private val MessengerMuted = Color(0xFF8F9DA9)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DeviceActionSheet(
    peer: PeerConnectionInfo,
    onDismiss: () -> Unit,
    onSendFiles: () -> Unit,
    onSendFolder: () -> Unit,
    onOpenMessages: () -> Unit,
    radioMode: Boolean = false,
    onOpenRadioConversation: () -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var livePeer by remember(peer.id) { mutableStateOf(peer) }

    LaunchedEffect(peer.id) {
        while (true) {
            PeerNetworkState.connectionInfo(peer.id)?.let { livePeer = it }
            delay(750)
        }
    }

    val qualityColor = when (livePeer.linkQuality) {
        "Good" -> MaterialTheme.colorScheme.primary
        "Fair" -> Color(0xFFE7C77A)
        "Poor" -> Color(0xFFE28B83)
        else -> MessengerMuted
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MessengerPanel,
        contentColor = MessengerText,
        dragHandle = { BottomSheetDefaults.DragHandle(color = MessengerMuted.copy(alpha = 0.55f)) }
    ) {
        AnimatedVisibility(
            visible = true,
            enter = fadeIn(animationSpec = tween(180)) +
                slideInVertically(animationSpec = tween(240, easing = FastOutSlowInEasing)) { it / 14 }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    livePeer.name,
                    color = MessengerText,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(Icons.Default.Wifi, null, tint = qualityColor, modifier = Modifier.size(16.dp))
                    Text(livePeer.linkQuality, color = qualityColor, style = MaterialTheme.typography.labelMedium)
                    if (livePeer.latencyMs >= 0L) {
                        Text("· ${livePeer.latencyMs} ms", color = MessengerMuted, style = MaterialTheme.typography.labelSmall)
                    }
                }
                Text(
                    livePeer.ipAddress.ifBlank { "IP address unavailable" },
                    color = MessengerMuted,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (radioMode) {
                    DeviceActionRow(
                        icon = Icons.Default.Mic,
                        title = "Radio conversation",
                        description = "Request a two-way live voice connection",
                        onClick = onOpenRadioConversation
                    )
                    DeviceActionRow(
                        icon = Icons.Default.ChatBubbleOutline,
                        title = "Msg conversation",
                        description = "Open a text-only conversation",
                        onClick = onOpenMessages
                    )
                } else {
                    DeviceActionRow(
                        icon = Icons.Default.AttachFile,
                        title = "Send files",
                        description = "Share one or more files",
                        onClick = onSendFiles
                    )
                    DeviceActionRow(
                        icon = Icons.Default.FolderOpen,
                        title = "Send folder",
                        description = "Package a folder and share it",
                        onClick = onSendFolder
                    )
                    DeviceActionRow(
                        icon = Icons.Default.ChatBubbleOutline,
                        title = "Messages",
                        description = "Open your conversation",
                        onClick = onOpenMessages
                    )
                }
            }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SelfDeviceActionSheet(
    deviceName: String,
    onDismiss: () -> Unit,
    onBroadcast: () -> Unit,
    onShareDrop: () -> Unit,
    onShareApk: () -> Unit,
    onRename: () -> Unit,
    radioMode: Boolean = false
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MessengerPanel,
        contentColor = MessengerText,
        dragHandle = { BottomSheetDefaults.DragHandle(color = MessengerMuted.copy(alpha = 0.55f)) }
    ) {
        AnimatedVisibility(
            visible = true,
            enter = fadeIn(animationSpec = tween(180)) +
                slideInVertically(animationSpec = tween(240, easing = FastOutSlowInEasing)) { it / 14 }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        deviceName,
                        color = MessengerText,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "This device",
                        color = MessengerMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (radioMode) {
                        DeviceActionRow(
                            icon = Icons.Default.Mic,
                            title = "Broadcast",
                            description = "Start a live voice broadcast for all connected devices",
                            onClick = onBroadcast
                        )
                        DeviceActionRow(
                            icon = Icons.Default.Edit,
                            title = "Rename device",
                            description = "Choose how your device appears to others",
                            onClick = onRename
                        )
                    } else {
                        DeviceActionRow(
                            icon = Icons.Default.Send,
                            title = "Broadcast",
                            description = "Send messages and files to all connected devices",
                            onClick = onBroadcast
                        )
                        DeviceActionRow(
                            icon = Icons.Default.QrCode,
                            title = "SciNET Drop",
                            description = "Share files through a QR code",
                            onClick = onShareDrop
                        )
                        DeviceActionRow(
                            icon = Icons.Default.Android,
                            title = "Share SciNET Link APK",
                            description = "Send the app installer to another device",
                            onClick = onShareApk
                        )
                        DeviceActionRow(
                            icon = Icons.Default.Edit,
                            title = "Rename device",
                            description = "Choose how your device appears to others",
                            onClick = onRename
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = MessengerText, fontWeight = FontWeight.Medium)
            Text(description, color = MessengerMuted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun ConversationScreen(
    peer: PeerConnectionInfo,
    onBack: () -> Unit,
    allowAttachments: Boolean = true,
    broadcastToAll: Boolean = false
) {
    val context = LocalContext.current
    var messages by remember(peer.id, broadcastToAll) {
        mutableStateOf(
            if (broadcastToAll) ChatStore.broadcastMessages(context)
            else ChatStore.messages(context, peer.id)
        )
    }
    val knownMessageIds = remember(peer.id, broadcastToAll) {
        messages.mapTo(mutableSetOf()) { it.id }
    }
    var animatedMessageIds by remember(peer.id) { mutableStateOf(emptySet<String>()) }
    var draft by remember { mutableStateOf("") }
    var isRecording by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recordingFile by remember { mutableStateOf<File?>(null) }
    val listState = rememberLazyListState()
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)

    fun sendAttachment(uri: Uri, kind: String) {
        if (broadcastToAll) {
            val sentCount = FileTransferManager.beginOutgoingToAll(
                context = context,
                uri = uri,
                asChatMessage = true,
                messageKind = kind
            )
            if (sentCount == 0) {
                Toast.makeText(
                    context,
                    "No connected devices could receive this attachment.",
                    Toast.LENGTH_SHORT
                ).show()
            }
            return
        }

        val started = FileTransferManager.beginOutgoing(
            context = context,
            peerId = peer.id,
            peerName = peer.name,
            uri = uri,
            asChatMessage = true,
            messageKind = kind
        )
        if (!started) {
            Toast.makeText(context, "Could not send this attachment", Toast.LENGTH_SHORT).show()
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            sendAttachment(uri, "file")
        }
    }

    fun startRecording() {
        val directory = File(context.filesDir, "voice-messages").apply { mkdirs() }
        val file = File(directory, "voice-${System.currentTimeMillis()}.m4a")
        var candidate: MediaRecorder? = null

        runCatching {
            val activeRecorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            candidate = activeRecorder
            activeRecorder.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(96000)
                setAudioSamplingRate(44100)
                setMaxDuration(120_000)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = activeRecorder
            recordingFile = file
            recordingSeconds = 0
            isRecording = true
        }.onFailure {
            candidate?.let { runCatching { it.release() } }
            recorder = null
            file.delete()
            recordingFile = null
            Toast.makeText(context, "Could not start voice recording: ${it.message}", Toast.LENGTH_LONG).show()
        }
    }

    fun stopRecording() {
        val activeRecorder = recorder
        val file = recordingFile
        recorder = null
        recordingFile = null
        isRecording = false
        recordingSeconds = 0
        if (activeRecorder != null) {
            runCatching { activeRecorder.stop() }
            runCatching { activeRecorder.reset() }
            runCatching { activeRecorder.release() }
        }
        if (file == null || !file.isFile || file.length() == 0L) {
            file?.delete()
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
            sendAttachment(uri, "voice")
        }.onFailure {
            Toast.makeText(context, "Could not prepare the voice message", Toast.LENGTH_LONG).show()
        }
    }

    val microphonePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startRecording()
        else Toast.makeText(context, "Microphone permission is required for voice messages", Toast.LENGTH_SHORT).show()
    }

    val latestRecorder = rememberUpdatedState(recorder)
    val latestRecordingFile = rememberUpdatedState(recordingFile)
    val latestIsRecording = rememberUpdatedState(isRecording)
    DisposableEffect(Unit) {
        onDispose {
            latestRecorder.value?.let { active ->
                runCatching { active.stop() }
                runCatching { active.release() }
            }
            // Leaving the composer cancels an unfinished recording rather than
            // leaving a silent, incomplete file in app-private storage.
            if (latestIsRecording.value) latestRecordingFile.value?.delete()
        }
    }

    LaunchedEffect(peer.id) {
        ChatStore.markConversationRead(context, peer.id)
        while (true) {
            val refreshedMessages = if (broadcastToAll) {
                ChatStore.broadcastMessages(context)
            } else {
                ChatStore.messages(context, peer.id)
            }
            val newlyAddedIds = refreshedMessages
                .filter { knownMessageIds.add(it.id) }
                .map { it.id }
                .toSet()
            if (newlyAddedIds.isNotEmpty()) {
                animatedMessageIds = animatedMessageIds + newlyAddedIds
            }
            messages = refreshedMessages
            ChatStore.markConversationRead(context, peer.id)
            delay(300)
        }
    }

    LaunchedEffect(animatedMessageIds) {
        if (animatedMessageIds.isNotEmpty()) {
            delay(620L)
            animatedMessageIds = emptySet()
        }
    }

    LaunchedEffect(messages.size, imeBottom) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    LaunchedEffect(isRecording) {
        while (isRecording && recordingSeconds < 120) {
            delay(1000)
            recordingSeconds += 1
        }
        if (isRecording && recordingSeconds >= 120) stopRecording()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MessengerBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().background(MessengerPanel).padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = MessengerText)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(peer.name, color = MessengerText, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(
                    if (broadcastToAll) "Broadcast chat" else if (peer.ipAddress.isBlank()) peer.linkQuality else "${peer.ipAddress} · ${peer.linkQuality.lowercase()}",
                    color = MessengerMuted,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
            }
            Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
            Spacer(Modifier.width(10.dp))
        }

        if (messages.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.ChatBubbleOutline, null, tint = MessengerMuted.copy(alpha = 0.55f), modifier = Modifier.size(34.dp))
                    Text("Your conversation starts here", color = MessengerMuted, style = MaterialTheme.typography.bodyMedium)
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                state = listState,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages, key = { it.id }) { message ->
                    val animateEntry = message.id in animatedMessageIds
                    AnimatedVisibility(
                        visible = true,
                        enter = if (animateEntry) {
                            fadeIn(animationSpec = tween(170)) +
                                slideInVertically(animationSpec = tween(230, easing = FastOutSlowInEasing)) { it / 7 } +
                                scaleIn(animationSpec = tween(230, easing = FastOutSlowInEasing), initialScale = 0.975f)
                        } else EnterTransition.None
                    ) {
                        ConversationMessageBubble(
                            message = message,
                            onAccept = { message.transferId?.let { FileTransferManager.acceptIncoming(context, it) } },
                            onDecline = { message.transferId?.let { FileTransferManager.declineIncoming(context, it) } },
                            onOpen = { message.attachmentUri?.let { openChatAttachment(context, it, message.kind) } }
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = allowAttachments && isRecording,
            enter = fadeIn() + slideInVertically { it / 3 },
            exit = fadeOut() + slideOutVertically { it / 3 }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    RecordingWaveform()
                    Text("Recording voice message", color = Color(0xFFE28B83), style = MaterialTheme.typography.labelMedium)
                }
                Text(formatRecordingTime(recordingSeconds), color = MessengerMuted, style = MaterialTheme.typography.labelMedium)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().background(MessengerPanel).padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (allowAttachments) {
                IconButton(onClick = { filePicker.launch(arrayOf("*/*")) }, enabled = !isRecording) {
                    Icon(Icons.Default.AttachFile, contentDescription = "Attach file", tint = MessengerMuted)
                }
            }
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.take(16000) },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Message", color = MessengerMuted) },
                maxLines = 4,
                shape = RoundedCornerShape(22.dp)
            )
            if (draft.isNotBlank() && !isRecording) {
                IconButton(onClick = {
                    val message = draft.trim()
                    val sent = if (broadcastToAll) {
                        FileTransferManager.sendChatTextToAll(context, message) > 0
                    } else {
                        FileTransferManager.sendChatText(context, peer.id, peer.name, message)
                    }
                    if (sent) {
                        draft = ""
                    } else {
                        Toast.makeText(
                            context,
                            if (broadcastToAll) "No connected devices could receive this message."
                            else "Message could not be sent. Check that the device is connected.",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }) {
                    Icon(Icons.Default.Send, contentDescription = "Send message", tint = MaterialTheme.colorScheme.primary)
                }
            } else if (allowAttachments) {
                IconButton(onClick = {
                    if (isRecording) {
                        stopRecording()
                    } else if (
                        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                    ) {
                        startRecording()
                    } else {
                        microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }) {
                    Icon(
                        if (isRecording) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = if (isRecording) "Stop and send voice message" else "Record voice message",
                        tint = if (isRecording) Color(0xFFE28B83) else MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordingWaveform() {
    val transition = rememberInfiniteTransition(label = "recording-waveform")
    val first by transition.animateFloat(0.25f, 0.95f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "wave-1")
    val second by transition.animateFloat(0.45f, 1.0f, infiniteRepeatable(tween(510), RepeatMode.Reverse), label = "wave-2")
    val third by transition.animateFloat(0.20f, 0.78f, infiniteRepeatable(tween(390), RepeatMode.Reverse), label = "wave-3")
    val fourth by transition.animateFloat(0.35f, 0.90f, infiniteRepeatable(tween(470), RepeatMode.Reverse), label = "wave-4")
    val fifth by transition.animateFloat(0.18f, 0.68f, infiniteRepeatable(tween(440), RepeatMode.Reverse), label = "wave-5")

    Canvas(modifier = Modifier.size(width = 28.dp, height = 18.dp)) {
        val levels = listOf(first, second, third, fourth, fifth)
        val barWidth = 3.dp.toPx()
        val step = 6.dp.toPx()
        levels.forEachIndexed { index, level ->
            val barHeight = size.height * (0.22f + level * 0.78f)
            drawRoundRect(
                color = Color(0xFFE28B83).copy(alpha = 0.82f),
                topLeft = Offset(index * step, (size.height - barHeight) / 2f),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f)
            )
        }
    }
}

@Composable
private fun ConversationMessageBubble(
    message: ChatMessage,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onOpen: () -> Unit
) {
    val alignment = if (message.outgoing) Alignment.End else Alignment.Start
    val bubbleColor = if (message.outgoing) Color(0xFF17332F) else MessengerPanel

    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = alignment) {
        if (message.peerName.startsWith("Broadcast ·")) {
            Text(
                "BROADCAST",
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(0.84f).animateContentSize(),
            color = bubbleColor,
            shape = RoundedCornerShape(
                topStart = 17.dp,
                topEnd = 17.dp,
                bottomStart = if (message.outgoing) 17.dp else 5.dp,
                bottomEnd = if (message.outgoing) 5.dp else 17.dp
            )
        ) {
            when (message.kind) {
                "voice" -> VoiceMessageContent(message, onAccept, onDecline, onOpen)
                "file", "folder" -> FileMessageContent(message, onAccept, onDecline, onOpen)
                else -> Text(
                    message.text,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    color = MessengerText,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        Text(
            DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(message.createdAt)) +
                when (message.status) {
                    "sent" -> "  ·  Sent"
                    "received" -> ""
                    "offering" -> "  ·  Waiting"
                    "transferring" -> "  ·  Sending"
                    "completed" -> "  ·  Complete"
                    "failed" -> "  ·  Failed"
                    "rejected" -> "  ·  Declined"
                    "cancelled" -> "  ·  Cancelled"
                    else -> ""
                },
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 3.dp),
            color = MessengerMuted,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

@Composable
private fun FileMessageContent(
    message: ChatMessage,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onOpen: () -> Unit
) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(
                if (message.kind == "folder") Icons.Default.FolderOpen else Icons.Default.InsertDriveFile,
                null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    message.attachmentName,
                    color = MessengerText,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (message.kind == "folder") "Folder archive" else "File attachment",
                    color = MessengerMuted,
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
        AttachmentActions(message, onAccept, onDecline, onOpen)
    }
}

@Composable
private fun VoiceMessageContent(
    message: ChatMessage,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onOpen: () -> Unit
) {
    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Mic, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Text("Voice message", color = MessengerText, style = MaterialTheme.typography.bodyMedium)
        }
        when {
            message.status == "completed" && !message.attachmentUri.isNullOrBlank() ->
                VoicePlayback(message.attachmentUri)
            message.status == "offered" -> AttachmentActions(message, onAccept, onDecline, onOpen)
            else -> AttachmentStatus(message.status)
        }
    }
}

@Composable
private fun AttachmentActions(
    message: ChatMessage,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onOpen: () -> Unit
) {
    when {
        message.status == "offered" && !message.outgoing -> {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onAccept) { Text("Accept", color = MaterialTheme.colorScheme.primary) }
                TextButton(onClick = onDecline) { Text("Decline", color = MessengerMuted) }
            }
        }
        message.status == "completed" && !message.attachmentUri.isNullOrBlank() -> {
            TextButton(onClick = onOpen) { Text("Open file", color = MaterialTheme.colorScheme.primary) }
        }
        else -> AttachmentStatus(message.status)
    }
}

@Composable
private fun AttachmentStatus(status: String) {
    val label = when (status) {
        "offering" -> "Waiting for the other device"
        "transferring" -> "Transferring…"
        "failed" -> "Transfer failed"
        "rejected" -> "Declined"
        "cancelled" -> "Cancelled"
        "completed" -> "Transfer complete"
        else -> status.replaceFirstChar { it.uppercase() }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (status == "completed") {
            Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
        }
        Text(label, color = MessengerMuted, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun VoicePlayback(uri: String) {
    val context = LocalContext.current
    var player by remember(uri) { mutableStateOf<MediaPlayer?>(null) }
    var isPlaying by remember(uri) { mutableStateOf(false) }
    var isPreparing by remember(uri) { mutableStateOf(false) }

    val latestPlayer = rememberUpdatedState(player)
    DisposableEffect(uri) {
        onDispose {
            latestPlayer.value?.let { runCatching { it.release() } }
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            enabled = !isPreparing,
            onClick = {
                val current = player
                if (current?.isPlaying == true) {
                    current.pause()
                    isPlaying = false
                } else if (current != null) {
                    current.start()
                    isPlaying = true
                } else {
                    isPreparing = true
                    runCatching {
                        MediaPlayer().also { created ->
                            created.setDataSource(context, Uri.parse(uri))
                            created.setOnPreparedListener {
                                isPreparing = false
                                isPlaying = true
                                it.start()
                            }
                            created.setOnCompletionListener {
                                isPlaying = false
                                it.seekTo(0)
                            }
                            created.setOnErrorListener { mediaPlayer, _, _ ->
                                isPreparing = false
                                isPlaying = false
                                mediaPlayer.release()
                                player = null
                                true
                            }
                            player = created
                            created.prepareAsync()
                        }
                    }.onFailure {
                        isPreparing = false
                        Toast.makeText(context, "Could not play this voice message", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        ) {
            Icon(
                if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (isPlaying) "Pause voice message" else "Play voice message",
                tint = MaterialTheme.colorScheme.primary
            )
        }
        Text(
            when {
                isPreparing -> "Loading audio…"
                isPlaying -> "Playing voice message"
                else -> "Play voice message"
            },
            color = MessengerMuted,
            style = MaterialTheme.typography.labelMedium
        )
    }
}

private fun openChatAttachment(context: Context, uri: String, kind: String) {
    val mime = when (kind) { "voice" -> "audio/mp4"; "folder" -> "application/zip"; else -> "*/*" }
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(Uri.parse(uri), mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(intent) }
        .onFailure {
            Toast.makeText(context, "No app can open this attachment", Toast.LENGTH_SHORT).show()
        }
}
 
private fun formatRecordingTime(seconds: Int): String =
    "%02d:%02d".format(seconds / 60, seconds % 60)


@Composable
internal fun IncomingMessagePopup(
    message: ChatMessage,
    onOpenConversation: () -> Unit
) {
    val preview = when (message.kind) {
        "voice" -> "Voice message"
        "folder" -> "Folder · ${message.attachmentName}"
        "file" -> "File · ${message.attachmentName}"
        else -> message.text
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(15.dp))
            .clickable(onClick = onOpenConversation),
        color = Color(0xF018222B),
        shape = RoundedCornerShape(15.dp),
        shadowElevation = 10.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    message.peerName,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    preview,
                    color = MessengerText,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
