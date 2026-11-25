package com.workofaditya.scinet

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import android.widget.Toast
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.atan2

private val Background = Color(0xFF080B10)
private val LocalNodeColor = Color(0xFFF0F4F8)
private val PeerNodeColor = Color(0xFF83C9B0)
private val RadioAccent = Color(0xFF91A1FF)
private val OfflineNodeColor = Color(0xFF596575)
private val ActiveLinkColor = Color(0xFF6CA995)
private val InactiveLinkColor = Color(0xFF35404D)
private val PanelColor = Color(0xF0111720)
private val LabelColor = Color(0xFFB1BECA)
private val LabelPaintColor = android.graphics.Color.rgb(177, 190, 202)

private data class PeerTarget(val id: String, val name: String, val isSelf: Boolean = false)

private data class NodeConnectionEffect(
    val id: String,
    val connected: Boolean,
    val position: Offset?,
    val startedAt: Long
)

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_OPEN_CHAT_PEER_ID = "com.workofaditya.scinet.OPEN_CHAT_PEER_ID"
        @Volatile var isAppVisible: Boolean = false
        @Volatile var pendingChatPeerId: String? = null
    }

    override fun onStart() {
        super.onStart()
        isAppVisible = true
    }

    override fun onStop() {
        isAppVisible = false
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingChatPeerId = intent.getStringExtra(EXTRA_OPEN_CHAT_PEER_ID)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 7301)
        }

        val serviceIntent = Intent(this, PeerNetworkService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }

        setContent {
            var radioModeEnabled by remember { mutableStateOf(RadioManager.radioModeEnabled) }
            val accent = if (radioModeEnabled) RadioAccent else PeerNodeColor
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Background,
                    surface = Background,
                    primary = accent,
                    secondary = accent,
                    onPrimary = Background,
                    onBackground = LocalNodeColor,
                    onSurface = LocalNodeColor
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Background) {
                    MeshGraphScreen(
                        isRadioMode = radioModeEnabled,
                        onModeChange = { enabled ->
                            val enteringRadioMode = enabled && !radioModeEnabled
                            radioModeEnabled = enabled
                            RadioManager.setRadioMode(enabled)
                            if (enteringRadioMode) {
                                FileTransferManager.cancelActiveTransfers(applicationContext)
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingChatPeerId = intent.getStringExtra(EXTRA_OPEN_CHAT_PEER_ID)
    }
}

@Composable
private fun MeshGraphScreen(
    isRadioMode: Boolean,
    onModeChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    var topology by remember { mutableStateOf(JSONObject()) }
    var transfers by remember { mutableStateOf(emptyList<TransferUiItem>()) }
    var messagePulses by remember { mutableStateOf(emptyList<MessagePulse>()) }
    var meshTransferActivities by remember { mutableStateOf(emptyList<MeshTransferActivity>()) }
    var pendingFilePeer by remember { mutableStateOf<PeerTarget?>(null) }
    var messageTarget by remember { mutableStateOf<PeerTarget?>(null) }
    var messageDraft by remember { mutableStateOf("") }
    var pendingFileBroadcast by remember { mutableStateOf(false) }
    var dropSession by remember { mutableStateOf<SciNETDropSession?>(null) }
    var broadcastedDropToken by remember { mutableStateOf<String?>(null) }
    var apkShareSession by remember { mutableStateOf<ApkShareSession?>(null) }
    var selectedPeer by remember { mutableStateOf<PeerConnectionInfo?>(null) }
    var activeConversation by remember { mutableStateOf<PeerConnectionInfo?>(null) }
    var pendingFolderPeer by remember { mutableStateOf<PeerConnectionInfo?>(null) }
    var pendingNotifications by remember { mutableStateOf(emptyList<ChatMessage>()) }
    var currentNotification by remember { mutableStateOf<ChatMessage?>(null) }
    var notificationVisible by remember { mutableStateOf(false) }
    var knownIncomingMessageIds by remember { mutableStateOf(emptySet<String>()) }
    var notificationHistoryInitialized by remember { mutableStateOf(false) }
    var pairingQrVisible by remember { mutableStateOf(false) }
    var legacyNetworkDialogVisible by remember { mutableStateOf(false) }
    var pendingWifiScan by remember { mutableStateOf(false) }
    val pairingState by PairingStatus.state.collectAsState()
    var pendingPairingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val coroutineScope = rememberCoroutineScope()

    var pendingAudioAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val microphonePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingAudioAction
        pendingAudioAction = null
        if (granted) action?.invoke()
        else Toast.makeText(context, "Microphone permission is required for Radio Mode", Toast.LENGTH_SHORT).show()
    }

    fun withMicrophonePermission(action: () -> Unit) {
        if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            action()
        } else {
            pendingAudioAction = action
            microphonePermission.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }

    val qrScanOptions = remember {
        ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt("Scan a SciNET pairing code")
            setBeepEnabled(false)
            setOrientationLocked(false)
        }
    }
    val qrScanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        val contents = result.contents
        if (!contents.isNullOrBlank()) {
            if (PairingCodeCodec.decode(contents) == null) {
                Toast.makeText(context, "This is not a valid SciNET pairing QR", Toast.LENGTH_SHORT).show()
            } else {
                val action = {
                    requestPairingAction(context, ACTION_PAIRING_SCAN_QR, contents)
                }
                pendingPairingAction = action
                action()
            }
        }
    }

    val cameraPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) qrScanner.launch(qrScanOptions)
        else Toast.makeText(context, "Camera permission is required to scan a QR code", Toast.LENGTH_LONG).show()
    }

    val wifiSettings = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (pendingWifiScan) {
            pendingWifiScan = false
            val wifiManager = context.getSystemService(android.net.wifi.WifiManager::class.java)
            if (wifiManager?.isWifiEnabled == true) {
                if (context.checkSelfPermission(android.Manifest.permission.CAMERA) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                ) qrScanner.launch(qrScanOptions)
                else cameraPermission.launch(android.Manifest.permission.CAMERA)
            } else {
                Toast.makeText(context, "Turn on Wi-Fi to scan a SciNET pairing code.", Toast.LENGTH_LONG).show()
            }
        }
    }

    val pairingPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingPairingAction
        pendingPairingAction = null
        if (granted) {
            action?.invoke()
        } else {
            PairingStatus.update(
                PairingUiState(
                    phase = PairingPhase.ERROR,
                    message = "Nearby Wi-Fi permission was not granted."
                )
            )
        }
    }

    LaunchedEffect(pairingState.permissionNeeded) {
        val permission = pairingState.permissionNeeded ?: return@LaunchedEffect
        if (context.checkSelfPermission(permission) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            val action = pendingPairingAction
            pendingPairingAction = null
            action?.invoke()
        } else {
            pairingPermission.launch(permission)
        }
    }

    LaunchedEffect(pairingState.manualNetworkSsid) {
        legacyNetworkDialogVisible = pairingState.manualNetworkSsid != null
    }

    LaunchedEffect(pairingState.phase) {
        if (pairingState.phase == PairingPhase.CONNECTED) {
            pairingQrVisible = false
            legacyNetworkDialogVisible = false
        }
    }

    fun launchQrScanner() {
        if (context.checkSelfPermission(android.Manifest.permission.CAMERA) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            qrScanner.launch(qrScanOptions)
        } else {
            cameraPermission.launch(android.Manifest.permission.CAMERA)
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
        }

        if (pendingFileBroadcast && uris.isNotEmpty()) {
            coroutineScope.launch {
                runCatching {
                    withContext(Dispatchers.IO) { SciNETDropManager.start(context, uris) }
                }.onSuccess { session ->
                    dropSession = session
                    broadcastedDropToken = null
                    if (session == null) {
                        Toast.makeText(
                            context,
                            "Could not prepare SciNET Drop. Check the local network and file access.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }.onFailure {
                    Toast.makeText(
                        context,
                        "Could not start SciNET Drop: ${it.message ?: "unknown error"}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        } else if (!pendingFileBroadcast) {
            pendingFilePeer?.let { target ->
                uris.forEach { uri ->
                    FileTransferManager.beginOutgoing(
                        context = context,
                        peerId = target.id,
                        peerName = target.name,
                        uri = uri,
                        asChatMessage = true,
                        messageKind = "file"
                    )
                }
            }
        }

        pendingFilePeer = null
        pendingFileBroadcast = false
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
        val target = pendingFolderPeer
        pendingFolderPeer = null
        if (treeUri != null && target != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            coroutineScope.launch {
                runCatching {
                    val archiveUri = withContext(Dispatchers.IO) {
                        FolderArchive.create(context, treeUri)
                    }
                    val sent = withContext(Dispatchers.IO) {
                        FileTransferManager.beginOutgoing(
                            context = context,
                            peerId = target.id,
                            peerName = target.name,
                            uri = archiveUri,
                            asChatMessage = true,
                            messageKind = "folder"
                        )
                    }
                    if (!sent) throw IllegalStateException("The folder could not be sent")
                }.onFailure {
                    Toast.makeText(context, "Folder sharing failed: ${it.message ?: "unknown error"}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        RadioManager.initialize(context)
        while (true) {
            topology = PeerNetworkState.topology()
            transfers = FileTransferManager.items()
            dropSession = SciNETDropManager.currentSession()
            delay(300)
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            messagePulses = FileTransferManager.messagePulses()
            meshTransferActivities = FileTransferManager.meshTransferActivities()
            delay(40)
        }
    }

    LaunchedEffect(activeConversation?.id) {
        while (true) {
            activeConversation?.let { ChatStore.markConversationRead(context, it.id) }
            val unread = ChatStore.unreadMessages(context)
            if (!notificationHistoryInitialized) {
                knownIncomingMessageIds = unread.map { it.id }.toSet()
                notificationHistoryInitialized = true
            } else {
                val freshMessages = unread.filter {
                    it.peerId != activeConversation?.id && it.id !in knownIncomingMessageIds
                }
                if (freshMessages.isNotEmpty()) {
                    pendingNotifications = (pendingNotifications + freshMessages)
                        .distinctBy { it.id }
                        .takeLast(30)
                }
                knownIncomingMessageIds = (knownIncomingMessageIds + unread.map { it.id })
                    .toList().takeLast(512).toSet()
            }
            activeConversation?.let { openPeer ->
                pendingNotifications = pendingNotifications.filterNot { it.peerId == openPeer.id }
                if (currentNotification?.peerId == openPeer.id) notificationVisible = false
            }
            delay(350)
        }
    }

    LaunchedEffect(pendingNotifications, currentNotification?.id) {
        if (currentNotification == null && pendingNotifications.isNotEmpty()) {
            currentNotification = pendingNotifications.first()
            pendingNotifications = pendingNotifications.drop(1)
            notificationVisible = true
        }
    }

    LaunchedEffect(currentNotification?.id) {
        if (currentNotification != null) {
            notificationVisible = true
            delay(2_000L)
            notificationVisible = false
        }
    }

    LaunchedEffect(notificationVisible, currentNotification?.id) {
        val displayed = currentNotification ?: return@LaunchedEffect
        if (!notificationVisible) {
            delay(240L)
            if (!notificationVisible && currentNotification?.id == displayed.id) {
                currentNotification = null
            }
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            val peerId = MainActivity.pendingChatPeerId
            if (!peerId.isNullOrBlank()) {
                val lastMessage = ChatStore.messages(context, peerId).lastOrNull()
                val peerRecord = PeerNetworkState.peers[peerId]
                activeConversation = PeerNetworkState.connectionInfo(peerId) ?: PeerConnectionInfo(
                    id = peerId,
                    name = lastMessage?.peerName ?: peerRecord?.optString("name")?.ifBlank { "SciNET device" } ?: "SciNET device",
                    ipAddress = peerRecord?.optString("host").orEmpty(),
                    latencyMs = -1L
                )
                MainActivity.pendingChatPeerId = null
            }
            delay(250)
        }
    }

    val nodes = remember(topology) {
        val array = topology.optJSONArray("nodes")
        if (array == null) emptyList() else
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { JSONObject(it.toString()) }
            }
    }
    val links = remember(topology) {
        val array = topology.optJSONArray("links")
        if (array == null) emptyList() else
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { JSONObject(it.toString()) }
            }
    }
    val radioLinks = remember(topology) {
        val array = topology.optJSONArray("radioLinks")
        if (array == null) emptyList() else
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let { JSONObject(it.toString()) }
            }
    }
    val radioState by RadioManager.state.collectAsState()
    val selfId = topology.optString("selfId")
    val visibleTransfers = if (isRadioMode) emptyList() else transfers.filter { it.status != "offered" }.takeLast(3)
    val offeredFile = if (isRadioMode) null else transfers.firstOrNull {
        it.direction == "incoming" && it.status == "offered" &&
            (!it.isChatMessage || it.peerId != activeConversation?.id)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        MeshGraph(
            nodes = nodes,
            links = links,
            selfId = selfId,
            activeTransfers = if (isRadioMode) emptyList() else transfers.filter { it.status == "transferring" && !it.isDrop },
            meshTransferActivities = if (isRadioMode) emptyList() else meshTransferActivities,
            messagePulses = messagePulses,
            radioLinks = radioLinks,
            accentColor = MaterialTheme.colorScheme.primary,
            onPeerTap = { peer ->
                if (peer.isSelf) {
                    if (isRadioMode) {
                        val toggleBroadcast = {
                            if (!RadioManager.toggleBroadcast()) {
                                Toast.makeText(
                                    context,
                                    "End the current radio session first",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                        if (radioState.broadcasting) toggleBroadcast()
                        else withMicrophonePermission(toggleBroadcast)
                    } else {
                        pendingFileBroadcast = true
                        filePicker.launch(arrayOf("*/*"))
                    }
                } else {
                    selectedPeer = PeerNetworkState.connectionInfo(peer.id)
                    if (selectedPeer == null) {
                        Toast.makeText(context, "Device is no longer connected", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onPeerLongPress = { peer ->
                activeConversation = PeerNetworkState.connectionInfo(peer.id)
            },
            onSelfLongPress = {
                messageTarget = PeerTarget(selfId, "All connected devices", isSelf = true)
                messageDraft = ""
            },
            onSelfDoubleTap = {
                runCatching { ApkBootstrap.create(context) }
                    .onSuccess { apkShareSession = it }
                    .onFailure {
                        Toast.makeText(context, "Could not prepare SciNET APK: ${it.message ?: "unknown error"}", Toast.LENGTH_LONG).show()
                    }
            }
        )

        Text(
            if (isRadioMode) "Mesh Radio" else "Mesh Transfer",
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 58.dp, end = 18.dp)
                .clickable { onModeChange(!isRadioMode) },
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        pairingQrVisible = true
                        val action = { requestPairingAction(context, ACTION_PAIRING_SHOW_QR) }
                        pendingPairingAction = action
                        action()
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.QrCode, contentDescription = null)
                    Text("Show QR", modifier = Modifier.padding(start = 8.dp))
                }
                OutlinedButton(
                    onClick = {
                        val wifiManager = context.getSystemService(android.net.wifi.WifiManager::class.java)
                        if (wifiManager?.isWifiEnabled != true) {
                            pendingWifiScan = true
                            Toast.makeText(
                                context,
                                "Turn on Wi-Fi to scan a SciNET pairing code. Opening Wi-Fi settings…",
                                Toast.LENGTH_LONG
                            ).show()
                            wifiSettings.launch(Intent(Settings.ACTION_WIFI_SETTINGS))
                        } else {
                            launchQrScanner()
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.QrCodeScanner, contentDescription = null)
                    Text("Scan QR", modifier = Modifier.padding(start = 8.dp))
                }
            }
        }

        if (radioState.broadcasting || radioState.activePeerId != null ||
            radioState.waitingPeerId != null || radioState.receivingBroadcastFrom != null
        ) {
            val radioPeerId = radioState.activePeerId
                ?: radioState.waitingPeerId
                ?: radioState.receivingBroadcastFrom
            val radioPeerName = radioPeerId?.let { id ->
                PeerNetworkState.peers[id]?.optString("name")
                    ?: PeerNetworkState.knownPeers[id]?.optString("name")
            }
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 104.dp),
                color = PanelColor,
                shape = RoundedCornerShape(18.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        when {
                            radioState.broadcasting && PeerNetworkState.radioCapablePeerIds().isEmpty() ->
                                "Broadcasting · waiting for devices"
                            radioState.broadcasting -> "Broadcasting voice"
                            radioState.waitingPeerId != null -> "Waiting for ${radioPeerName ?: "device"}"
                            radioState.activePeerId != null -> "Radio · ${radioPeerName ?: "connected device"}"
                            else -> "Receiving broadcast"
                        },
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.weight(1f)
                    )
                    if (radioState.broadcasting || radioState.activePeerId != null) {
                        TextButton(onClick = { RadioManager.stopCurrentSession() }) {
                            Text("End", color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }

        if (activeConversation != null) {
            ConversationScreen(
                peer = activeConversation!!,
                onBack = { activeConversation = null },
                allowAttachments = !isRadioMode
            )
        }

        if (visibleTransfers.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(bottom = if (activeConversation != null) 176.dp else 96.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                visibleTransfers.forEach { item ->
                    TransferRow(
                        item = item,
                        onPauseResume = {
                            FileTransferManager.control(
                                context, item.id,
                                if (item.status == "paused") "resume" else "pause"
                            )
                        },
                        onCancel = {
                            if (item.isDrop) {
                                SciNETDropManager.endForTransfer(item.id)
                                dropSession = null
                            } else {
                                FileTransferManager.dismissTransfer(context, item.id)
                            }
                        },
                        onOpen = {
                            item.openUri?.let { openTransferredFile(context, it, item.mimeType) }
                        }
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = notificationVisible && currentNotification != null,
            modifier = Modifier.align(Alignment.BottomCenter)
                .padding(horizontal = 12.dp)
                .padding(bottom = if (visibleTransfers.isNotEmpty()) 252.dp else 116.dp),
            enter = fadeIn(animationSpec = tween(160)) +
                slideInVertically(animationSpec = tween(220, easing = FastOutSlowInEasing)) { -it / 3 } +
                scaleIn(animationSpec = tween(220, easing = FastOutSlowInEasing), initialScale = 0.97f),
            exit = fadeOut(animationSpec = tween(180)) +
                slideOutVertically(animationSpec = tween(180, easing = FastOutSlowInEasing)) { -it / 4 }
        ) {
            currentNotification?.let { message ->
                IncomingMessagePopup(message) {
                    ChatStore.markConversationRead(context, message.peerId)
                    pendingNotifications = pendingNotifications.filterNot { it.peerId == message.peerId }
                    notificationVisible = false
                    activeConversation = PeerNetworkState.connectionInfo(message.peerId) ?: PeerConnectionInfo(
                        id = message.peerId,
                        name = message.peerName,
                        ipAddress = "",
                        latencyMs = -1L
                    )
                }
            }
        }
    }


    if (legacyNetworkDialogVisible && pairingState.manualNetworkSsid != null) {
        val ssid = pairingState.manualNetworkSsid!!
        val passphrase = pairingState.manualNetworkPassphrase.orEmpty()
        AlertDialog(
            onDismissRequest = { legacyNetworkDialogVisible = false },
            title = { Text("Join the temporary Wi-Fi") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "This Android version needs the system Wi-Fi screen to join a new network. Connect to the network below; SciNET will finish pairing automatically.",
                        color = LabelColor,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text("Network", color = LabelColor, style = MaterialTheme.typography.labelSmall)
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(ssid, color = LocalNodeColor, style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("Password", color = LabelColor, style = MaterialTheme.typography.labelSmall)
                    androidx.compose.foundation.text.selection.SelectionContainer {
                        Text(passphrase, color = LocalNodeColor, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    legacyNetworkDialogVisible = false
                    context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                }) { Text("Open Wi-Fi Settings") }
            },
            dismissButton = {
                TextButton(onClick = { legacyNetworkDialogVisible = false }) { Text("Close") }
            },
            containerColor = Color(0xFF121923),
            titleContentColor = LocalNodeColor,
            textContentColor = LabelColor
        )
    }

    if (pairingQrVisible) {
        val payload = pairingState.qrPayload
        val pairingCode = remember(payload) { payload?.let { PairingCodeCodec.decode(it) } }
        val qrBitmap = remember(payload) {
            payload?.let { PairingCodeCodec.createQrBitmap(it) }
        }
        AlertDialog(
            onDismissRequest = { pairingQrVisible = false },
            title = { Text("Connect another device") },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "SciNET device pairing QR code",
                            modifier = Modifier.size(232.dp)
                        )
                    } else {
                        Text(
                            "Preparing a connection…",
                            color = LabelColor,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Text(
                        when (pairingState.phase) {
                            PairingPhase.PREPARING -> "Getting your connection ready…"
                            PairingPhase.READY -> when (pairingCode?.mode) {
                                PairingMode.JOIN_LAN ->
                                    "On the other device, join this same Wi-Fi network and scan the code."
                                PairingMode.JOIN_HOTSPOT ->
                                    "Scan this code on the other device. It will join this temporary Wi-Fi network and connect to you."
                                null -> "Your SciNET connection code is ready to scan."
                            }
                            PairingPhase.CONNECTING -> pairingState.message
                            PairingPhase.CONNECTED -> "You're connected to the other device."
                            PairingPhase.ERROR -> pairingState.message
                            PairingPhase.PERMISSION_REQUIRED -> pairingState.message
                            PairingPhase.IDLE -> "Create a connection code to invite another device."
                        },
                        color = when (pairingState.phase) {
                            PairingPhase.ERROR -> Color(0xFFE28B83)
                            PairingPhase.READY, PairingPhase.CONNECTED -> PeerNodeColor
                            else -> LabelColor
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (pairingCode?.mode == PairingMode.JOIN_HOTSPOT) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text("Wi-Fi network", color = LabelColor, style = MaterialTheme.typography.labelSmall)
                            androidx.compose.foundation.text.selection.SelectionContainer {
                                Text(pairingCode.ssid.orEmpty(), color = LocalNodeColor, style = MaterialTheme.typography.bodyMedium)
                            }
                            Text("Password", color = LabelColor, style = MaterialTheme.typography.labelSmall)
                            androidx.compose.foundation.text.selection.SelectionContainer {
                                Text(pairingCode.passphrase.orEmpty(), color = LocalNodeColor, style = MaterialTheme.typography.bodyMedium)
                            }
                            Text(
                                "The other device can scan the code to join automatically, or use these details in Wi-Fi settings.",
                                color = LabelColor,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pairingQrVisible = false }) { Text("Close") }
            },
            containerColor = Color(0xFF121923),
            titleContentColor = LocalNodeColor,
            textContentColor = LabelColor
        )
    }

    if (apkShareSession != null) {
        val session = apkShareSession!!
        AlertDialog(
            onDismissRequest = { apkShareSession = null },
            title = { Text("Install SciNET on another device") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Image(
                        bitmap = session.qr.asImageBitmap(),
                        contentDescription = "SciNET APK download QR code",
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .size(220.dp)
                    )
                    Text(
                        "Connect the other device to this phone's Wi-Fi or hotspot, then scan the QR code or open one of these addresses in its browser.",
                        color = LabelColor,
                        style = MaterialTheme.typography.bodySmall
                    )
                    session.urls.forEach { address ->
                        androidx.compose.foundation.text.selection.SelectionContainer {
                            Text(address, color = PeerNodeColor, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text(
                        "Keep SciNET open until the APK finishes downloading.",
                        color = LabelColor,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val copied = session.urls.firstOrNull().orEmpty()
                    context.getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("SciNET APK address", copied))
                    Toast.makeText(context, "Download address copied", Toast.LENGTH_SHORT).show()
                }) { Text("Copy address") }
            },
            dismissButton = {
                TextButton(onClick = { apkShareSession = null }) { Text("Close") }
            },
            containerColor = Color(0xFF121923),
            titleContentColor = LocalNodeColor,
            textContentColor = LabelColor
        )
    }

    if (dropSession != null) {
        val session = dropSession!!
        val qrBitmap = remember(session.token) {
            PairingCodeCodec.createQrBitmap(session.url, 560)
        }
        val totalBytes = session.files.sumOf { it.size }
        val fileLabel = if (session.files.size == 1) {
            session.files.single().fileName
        } else {
            "${session.files.size} files"
        }

        AlertDialog(
            onDismissRequest = {
                SciNETDropManager.end(session.token)
                dropSession = null
            },
            title = { Text("SciNET Drop") },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "SciNET Drop QR code",
                        modifier = Modifier.size(216.dp)
                    )
                    Text(
                        fileLabel,
                        color = LocalNodeColor,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (session.files.size == 1) formatBytes(totalBytes) else "${formatBytes(totalBytes)} total",
                        color = LabelColor,
                        style = MaterialTheme.typography.bodySmall
                    )
                    TextButton(
                        onClick = {
                            context.getSystemService(ClipboardManager::class.java)
                                .setPrimaryClip(ClipData.newPlainText("SciNET Drop link", session.url))
                            Toast.makeText(context, "Link copied", Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Text("Copy link")
                    }
                    Text(
                        "Broadcast to connected devices?",
                        color = LabelColor,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = broadcastedDropToken != session.token && PeerNetworkState.peers.isNotEmpty(),
                    onClick = {
                        broadcastedDropToken = session.token
                        coroutineScope.launch {
                            runCatching {
                                withContext(Dispatchers.IO) {
                                    SciNETDropManager.broadcast(context, session.token)
                                }
                            }.onSuccess { sent ->
                                Toast.makeText(
                                    context,
                                    if (sent > 0) "Broadcast started" else "No connected devices",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }.onFailure {
                                broadcastedDropToken = null
                                Toast.makeText(
                                    context,
                                    "Broadcast failed: ${it.message ?: "unknown error"}",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                ) {
                    Text("Broadcast")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        SciNETDropManager.end(session.token)
                        dropSession = null
                    }
                ) {
                    Text("End sharing")
                }
            },
            containerColor = Color(0xFF121923),
            titleContentColor = LocalNodeColor,
            textContentColor = LabelColor
        )
    }

    if (selectedPeer != null) {
        val peer = selectedPeer!!
        DeviceActionSheet(
            peer = peer,
            radioMode = isRadioMode,
            onOpenRadioConversation = {
                selectedPeer = null
                if (!PeerNetworkState.isRadioCapable(peer.id)) {
                    Toast.makeText(context, "This device needs a Radio Mode-capable SciNET version", Toast.LENGTH_SHORT).show()
                } else {
                    withMicrophonePermission {
                        if (!RadioManager.requestConversation(peer.id)) {
                            Toast.makeText(context, "Could not request a radio conversation", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            },
            onDismiss = { selectedPeer = null },
            onSendFiles = {
                selectedPeer = null
                pendingFilePeer = PeerTarget(peer.id, peer.name)
                pendingFileBroadcast = false
                filePicker.launch(arrayOf("*/*"))
            },
            onSendFolder = {
                pendingFolderPeer = peer
                selectedPeer = null
                folderPicker.launch(null)
            },
            onOpenMessages = {
                activeConversation = peer
                selectedPeer = null
            }
        )
    }

    if (radioState.incomingRequestPeerId != null) {
        val requestPeerId = radioState.incomingRequestPeerId!!
        val requestPeerName = PeerNetworkState.peers[requestPeerId]?.optString("name")
            ?.ifBlank { "SciNET device" } ?: "SciNET device"
        AlertDialog(
            onDismissRequest = { RadioManager.rejectIncomingRequest(requestPeerId) },
            title = { Text("Radio conversation request") },
            text = {
                Text(
                    "$requestPeerName wants to start a two-way voice conversation.",
                    color = LabelColor
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onModeChange(true)
                    activeConversation = null
                    coroutineScope.launch {
                        delay(120L)
                        withMicrophonePermission {
                            if (!RadioManager.acceptIncomingRequest(requestPeerId)) {
                                Toast.makeText(context, "Could not start the radio conversation", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }) { Text("Accept") }
            },
            dismissButton = {
                TextButton(onClick = { RadioManager.rejectIncomingRequest(requestPeerId) }) { Text("Decline") }
            },
            containerColor = Color(0xFF121923),
            titleContentColor = LocalNodeColor,
            textContentColor = LabelColor
        )
    }

    if (radioState.waitingPeerId != null) {
        AlertDialog(
            onDismissRequest = { RadioManager.stopCurrentSession() },
            title = { Text("Requesting radio conversation") },
            text = { Text("Waiting for the other device to accept.", color = LabelColor) },
            confirmButton = {
                TextButton(onClick = { RadioManager.stopCurrentSession() }) { Text("Cancel request") }
            },
            containerColor = Color(0xFF121923),
            titleContentColor = LocalNodeColor,
            textContentColor = LabelColor
        )
    }

    if (messageTarget != null) {
        val target = messageTarget!!
        AlertDialog(
            onDismissRequest = { messageTarget = null },
            title = {
                Text(
                    if (target.isSelf) "Broadcast message" else "Message · " + target.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = messageDraft,
                        onValueChange = { messageDraft = it.take(16000) },
                        placeholder = { Text("Write a message") },
                        minLines = 2,
                        maxLines = 6
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = messageDraft.isNotBlank(),
                    onClick = {
                        if (target.isSelf) {
                            FileTransferManager.sendTextToAll(messageDraft)
                        } else {
                            FileTransferManager.sendText(target.id, messageDraft)
                        }
                        messageTarget = null
                    }
                ) { Text("Send") }
            },
            dismissButton = {
                TextButton(onClick = { messageTarget = null }) { Text("Cancel") }
            },
            containerColor = Color(0xFF121923),
            titleContentColor = LocalNodeColor,
            textContentColor = LabelColor
        )
    }

    if (offeredFile != null) {
        AlertDialog(
            onDismissRequest = { FileTransferManager.declineIncoming(context, offeredFile.id) },
            title = { Text("Incoming file") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(offeredFile.fileName, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        offeredFile.peerName + " · " + formatBytes(offeredFile.totalBytes),
                        color = LabelColor,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { FileTransferManager.acceptIncoming(context, offeredFile.id) }) {
                    Text("Accept")
                }
            },
            dismissButton = {
                TextButton(onClick = { FileTransferManager.declineIncoming(context, offeredFile.id) }) {
                    Text("Decline")
                }
            },
            containerColor = Color(0xFF121923),
            titleContentColor = LocalNodeColor,
            textContentColor = LabelColor
        )
    }
}

@Composable
private fun TransferRow(
    item: TransferUiItem,
    onPauseResume: () -> Unit,
    onCancel: () -> Unit,
    onOpen: () -> Unit
) {
    val progress = if (item.totalBytes > 0L) {
        item.transferredBytes.toFloat() / item.totalBytes.toFloat()
    } else if (item.status == "completed") 1f else 0f
    val terminal = item.status in setOf("completed", "cancelled", "rejected", "failed")
    val statusLabel = when (item.status) {
        "offering" -> "Waiting"
        "paused" -> "Paused"
        "verifying" -> "Saving"
        "completed" -> "Complete"
        "cancelled" -> "Cancelled"
        "rejected" -> "Declined"
        "failed" -> "Failed"
        else -> formatBytes(item.transferredBytes) + " / " + formatBytes(item.totalBytes)
    }

    Card(
        modifier = Modifier.fillMaxWidth().clickable(
            enabled = item.status == "completed" && item.openUri != null,
            onClick = onOpen
        ),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = PanelColor)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    item.fileName,
                    color = LocalNodeColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.weight(1f).height(3.dp),
                        color = PeerNodeColor,
                        trackColor = InactiveLinkColor
                    )
                    Text(
                        statusLabel,
                        color = LabelColor,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                }
            }
            if (!terminal && item.status != "offering" && item.status != "verifying" && !item.isDrop) {
                IconButton(onClick = onPauseResume, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = if (item.status == "paused") Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = if (item.status == "paused") "Resume transfer" else "Pause transfer",
                        tint = LocalNodeColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            IconButton(onClick = onCancel, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = if (terminal) "Dismiss transfer" else "Cancel transfer",
                    tint = LabelColor,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun MeshGraph(
    nodes: List<JSONObject>,
    links: List<JSONObject>,
    selfId: String,
    activeTransfers: List<TransferUiItem>,
    meshTransferActivities: List<MeshTransferActivity>,
    messagePulses: List<MessagePulse>,
    radioLinks: List<JSONObject>,
    accentColor: Color,
    onPeerTap: (PeerTarget) -> Unit,
    onPeerLongPress: (PeerTarget) -> Unit,
    onSelfLongPress: () -> Unit,
    onSelfDoubleTap: () -> Unit
) {
    val density = LocalDensity.current
    val labelSize = with(density) { 11.sp.toPx() }
    val peerRadius = with(density) { 7.dp.toPx() }
    val labelOffset = with(density) { 20.dp.toPx() }
    val currentNodes by rememberUpdatedState(nodes)
    val currentSelfId by rememberUpdatedState(selfId)
    val currentLabelSize by rememberUpdatedState(labelSize)
    val currentPeerRadius by rememberUpdatedState(peerRadius)
    val currentLabelOffset by rememberUpdatedState(labelOffset)
    val currentOnPeerTap by rememberUpdatedState(onPeerTap)
    val currentOnPeerLongPress by rememberUpdatedState(onPeerLongPress)
    val currentOnSelfLongPress by rememberUpdatedState(onSelfLongPress)
    val currentOnSelfDoubleTap by rememberUpdatedState(onSelfDoubleTap)
    var draggedNodePositions by remember { mutableStateOf(emptyMap<String, Offset>()) }
    val currentDraggedNodePositions by rememberUpdatedState(draggedNodePositions)
    var draggedNodeId by remember { mutableStateOf<String?>(null) }
    val connectedNodeSnapshot = nodes
        .filter { it.optString("id").isNotBlank() && (it.optString("id") == selfId || it.optBoolean("self") || it.optBoolean("connected")) }
        .distinctBy { it.optString("id") }
        .sortedBy { it.optString("id") }
    val activeRadioPairs = remember(radioLinks) {
        radioLinks.mapNotNull { link ->
            val a = link.optString("a")
            val b = link.optString("b")
            if (a.isBlank() || b.isBlank()) null else listOf(a, b).sorted().joinToString("|")
        }.toSet()
    }
    val connectionSnapshot = connectedNodeSnapshot
        .filterNot { it.optString("id") == selfId || it.optBoolean("self") }
        .map { it.optString("id") }.toSet()
    var previousConnectedIds by remember { mutableStateOf<Set<String>?>(null) }
    var connectionEffects by remember { mutableStateOf(emptyList<NodeConnectionEffect>()) }
    val lastDrawnPositions = remember { mutableMapOf<String, Offset>() }
    var animationTime by remember { mutableStateOf(System.currentTimeMillis()) }

    LaunchedEffect(connectionSnapshot, selfId) {
        val previous = previousConnectedIds
        if (previous != null) {
            val now = System.currentTimeMillis()
            val added = connectionSnapshot - previous
            val removed = previous - connectionSnapshot
            val effects = buildList {
                added.forEach { id ->
                    add(NodeConnectionEffect(id, true, null, now))
                }
                removed.forEach { id ->
                    add(NodeConnectionEffect(id, false, lastDrawnPositions[id], now))
                }
            }
            if (effects.isNotEmpty()) connectionEffects = (connectionEffects + effects).takeLast(12)
        }
        previousConnectedIds = connectionSnapshot
    }

    LaunchedEffect(Unit) {
        while (true) {
            animationTime = System.currentTimeMillis()
            delay(16)
        }
    }

    LaunchedEffect(connectionEffects) {
        if (connectionEffects.isNotEmpty()) {
            delay(900L)
            val now = System.currentTimeMillis()
            connectionEffects = connectionEffects.filter { now - it.startedAt < 850L }
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(currentNodes, currentSelfId) {
                detectDragGestures(
                    onDragStart = { position ->
                        val target = findNodeAt(
                            position.x, position.y, currentNodes, currentSelfId,
                            size.width.toFloat(), size.height.toFloat(),
                            currentLabelSize, currentPeerRadius, currentLabelOffset,
                            currentDraggedNodePositions
                        )
                        draggedNodeId = target?.takeUnless { it.isSelf }?.id
                    },
                    onDrag = { change, dragAmount ->
                        val id = draggedNodeId ?: return@detectDragGestures
                        change.consume()
                        val graphNodes = currentNodes
                            .filter { it.optString("id").isNotBlank() && (it.optString("id") == currentSelfId || it.optBoolean("self") || it.optBoolean("connected")) }
                            .distinctBy { it.optString("id") }
                            .sortedBy { it.optString("id") }
                        val point = graphNodePositions(
                            graphNodes, size.width.toFloat(), size.height.toFloat(),
                            currentSelfId, currentDraggedNodePositions
                        )[id] ?: return@detectDragGestures
                        val edge = 28.dp.toPx()
                        draggedNodePositions = currentDraggedNodePositions + (
                            id to Offset(
                                (point.x + dragAmount.x).coerceIn(edge, size.width.toFloat() - edge),
                                (point.y + dragAmount.y).coerceIn(edge, size.height.toFloat() - edge)
                            )
                        )
                    },
                    onDragEnd = { draggedNodeId = null },
                    onDragCancel = { draggedNodeId = null }
                )
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { position ->
                        findNodeAt(
                            position.x, position.y, currentNodes, currentSelfId,
                            size.width.toFloat(), size.height.toFloat(),
                            currentLabelSize, currentPeerRadius, currentLabelOffset,
                            currentDraggedNodePositions
                        )?.let { target ->
                            if (target.isSelf) currentOnSelfDoubleTap() else currentOnPeerTap(target)
                        }
                    },
                    onTap = { position ->
                        findNodeAt(
                            position.x, position.y, currentNodes, currentSelfId,
                            size.width.toFloat(), size.height.toFloat(),
                            currentLabelSize, currentPeerRadius, currentLabelOffset,
                            currentDraggedNodePositions
                        )?.let(currentOnPeerTap)
                    },
                    onLongPress = { position ->
                        findNodeAt(
                            position.x, position.y, currentNodes, currentSelfId,
                            size.width.toFloat(), size.height.toFloat(),
                            currentLabelSize, currentPeerRadius, currentLabelOffset,
                            currentDraggedNodePositions
                        )?.let { target ->
                            if (target.isSelf) currentOnSelfLongPress() else currentOnPeerLongPress(target)
                        }
                    }
                )
            }
    ) {
        val connectedNodes = connectedNodeSnapshot
        val positions = graphNodePositions(connectedNodes, size.width, size.height, selfId, draggedNodePositions)
        positions.forEach { (id, point) -> lastDrawnPositions[id] = point }
        val connectedIds = connectedNodes.map { it.optString("id") }

        // Every pair has a base mesh link, including peer-to-peer links.
        for (i in connectedIds.indices) {
            for (j in i + 1 until connectedIds.size) {
                val firstId = connectedIds[i]
                val secondId = connectedIds[j]
                val a = positions[firstId] ?: continue
                val b = positions[secondId] ?: continue
                val localLink = firstId == selfId || secondId == selfId
                if (!localLink) continue
                val radioActive = listOf(firstId, secondId).sorted().joinToString("|") in activeRadioPairs
                if (radioActive) {
                    val glowPulse = 0.14f + 0.08f * (0.5f + 0.5f * sin(animationTime / 380.0).toFloat())
                    drawLine(
                        color = accentColor.copy(alpha = glowPulse),
                        start = a,
                        end = b,
                        strokeWidth = 11.dp.toPx()
                    )
                    drawLine(
                        color = accentColor.copy(alpha = 0.92f),
                        start = a,
                        end = b,
                        strokeWidth = 2.1.dp.toPx()
                    )
                    drawLine(
                        color = Color.White.copy(alpha = 0.38f),
                        start = a,
                        end = b,
                        strokeWidth = 0.65.dp.toPx()
                    )
                } else {
                    drawLine(
                        color = accentColor.copy(alpha = if (localLink) 0.78f else 0.62f),
                        start = a,
                        end = b,
                        strokeWidth = if (localLink) 1.55.dp.toPx() else 1.3.dp.toPx()
                    )
                }
            }
        }

        val center = Offset(size.width / 2f, size.height / 2f)
        val localPoint = positions[selfId] ?: center

        // Original SciNET discovery/radar signal, restored unchanged.
        val signalPhase = (animationTime % 6000L).toFloat() / 6000f
        val signalMaxRadius = kotlin.math.sqrt(
            maxOf(
                center.x * center.x + center.y * center.y,
                (size.width - center.x) * (size.width - center.x) +
                    (size.height - center.y) * (size.height - center.y)
            )
        )
        drawCircle(
            color = accentColor.copy(alpha = 0.42f * (1f - signalPhase)),
            radius = (signalMaxRadius * signalPhase).coerceAtLeast(0.5f),
            center = center,
            style = Stroke(width = 1.15.dp.toPx())
        )

        // File transfers use the original moving teal data packet.
        activeTransfers.forEach { transfer ->
            val peerPoint = positions[transfer.peerId] ?: return@forEach
            val localToPeer = transfer.direction == "outgoing"
            val start = if (localToPeer) localPoint else peerPoint
            val end = if (localToPeer) peerPoint else localPoint
            val progress = (animationTime % 1450L).toFloat() / 1450f
            drawDataPacket(start, end, progress, 2.4.dp.toPx())
        }
        meshTransferActivities
            .filter { it.fromPeerId != selfId && it.toPeerId != selfId }
            .forEach { activity ->
                val start = positions[activity.fromPeerId] ?: return@forEach
                val end = positions[activity.toPeerId] ?: return@forEach
                val progress = (animationTime % 1450L).toFloat() / 1450f
                drawDataPacket(start, end, progress, 2.4.dp.toPx())
            }

        // Each message event is drawn separately, never collapsed by edge.
        // Message packets are pale, envelope-shaped and travel independently.
        messagePulses.forEach { pulse ->
            val age = (animationTime - pulse.createdAt).coerceAtLeast(0L)
            if (age > 900L) return@forEach
            val start = positions[pulse.fromPeerId] ?: return@forEach
            val end = positions[pulse.toPeerId] ?: return@forEach
            drawMessagePacket(start, end, (age / 900f).coerceIn(0f, 1f), 4.0.dp.toPx())
        }

        connectionEffects.forEach { effect ->
            val point = positions[effect.id] ?: effect.position ?: return@forEach
            val progress = ((animationTime - effect.startedAt).coerceAtLeast(0L) / 850f).coerceIn(0f, 1f)
            val effectColor = if (effect.connected) accentColor else Color(0xFFE28B83)
            val alpha = (1f - progress) * 0.52f
            val radius = peerRadius + 5.dp.toPx() + progress * 24.dp.toPx()
            drawCircle(
                color = effectColor.copy(alpha = alpha),
                radius = radius,
                center = point,
                style = Stroke(width = (2.2f * (1f - progress)).coerceAtLeast(0.35f).dp.toPx())
            )
            drawCircle(
                color = effectColor.copy(alpha = alpha * 0.42f),
                radius = radius + 5.dp.toPx(),
                center = point,
                style = Stroke(width = 0.8.dp.toPx())
            )
        }

        val nativeCanvas = drawContext.canvas.nativeCanvas
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = LabelPaintColor
            textSize = labelSize
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

        nodes.forEach { node ->
            val id = node.optString("id")
            val point = positions[id] ?: return@forEach
            val isSelf = id == selfId || node.optBoolean("self")
            val isConnected = isSelf || node.optBoolean("connected")
            val nodeColor = when {
                isSelf -> LocalNodeColor
                isConnected -> accentColor
                else -> OfflineNodeColor
            }
            val radius = if (isSelf) 9.dp.toPx() else peerRadius

            if (isSelf) {
                drawCircle(
                    color = LocalNodeColor.copy(alpha = 0.10f),
                    radius = 25.dp.toPx(),
                    center = point
                )
                drawCircle(
                    color = LocalNodeColor.copy(alpha = 0.42f),
                    radius = 17.dp.toPx(),
                    center = point,
                    style = Stroke(width = 1.dp.toPx())
                )
            } else if (isConnected) {
                drawCircle(
                    color = accentColor.copy(alpha = 0.10f),
                    radius = 17.dp.toPx(),
                    center = point
                )
            }

            drawCircle(color = nodeColor, radius = radius, center = point)
            nativeCanvas.drawText(
                node.optString("name").ifBlank { "SciNET node" }.take(22),
                point.x,
                point.y + radius + labelOffset,
                labelPaint
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDataPacket(
    start: Offset,
    end: Offset,
    progress: Float,
    radius: Float
) {
    val dx = end.x - start.x
    val dy = end.y - start.y
    val distance = kotlin.math.sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
    val point = Offset(start.x + dx * progress, start.y + dy * progress)
    val angle = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat()
    val trailX = dx / distance
    val trailY = dy / distance

    drawCircle(PeerNodeColor.copy(alpha = 0.34f), radius * 0.62f, Offset(point.x - trailX * radius * 3.1f, point.y - trailY * radius * 3.1f))
    drawCircle(PeerNodeColor.copy(alpha = 0.58f), radius * 0.82f, Offset(point.x - trailX * radius * 1.8f, point.y - trailY * radius * 1.8f))
    rotate(degrees = angle, pivot = point) {
        drawRoundRect(
            color = PeerNodeColor,
            topLeft = Offset(point.x - radius * 2f, point.y - radius),
            size = Size(radius * 4f, radius * 2f),
            cornerRadius = CornerRadius(radius)
        )
        drawCircle(Color.White.copy(alpha = 0.9f), radius * 0.42f, point)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMessagePacket(
    start: Offset,
    end: Offset,
    progress: Float,
    size: Float
) {
    val point = Offset(start.x + (end.x - start.x) * progress, start.y + (end.y - start.y) * progress)
    val alpha = (1f - (progress * 0.22f)).coerceIn(0f, 1f)
    drawCircle(Color(0xFFDBE9FF).copy(alpha = 0.16f * alpha), size * 1.9f, point)
    drawRoundRect(
        color = Color(0xFFEAF2FF).copy(alpha = alpha),
        topLeft = Offset(point.x - size * 1.45f, point.y - size),
        size = Size(size * 2.9f, size * 2f),
        cornerRadius = CornerRadius(size * 0.42f)
    )
    val fold = Path().apply {
        moveTo(point.x - size * 1.25f, point.y - size * 0.72f)
        lineTo(point.x, point.y + size * 0.12f)
        lineTo(point.x + size * 1.25f, point.y - size * 0.72f)
    }
    drawPath(fold, color = Color(0xFF24364C).copy(alpha = alpha), style = Stroke(width = size * 0.22f))
}

private fun graphNodePositions(
    nodes: List<JSONObject>,
    width: Float,
    height: Float,
    selfId: String,
    manualPositions: Map<String, Offset> = emptyMap()
): Map<String, Offset> {
    val center = Offset(width / 2f, height / 2f)
    val maxRadius = minOf(width, height) * 0.36f
    val positions = HashMap<String, Offset>()
    if (nodes.isEmpty()) return positions

    val localId = selfId.ifBlank {
        nodes.firstOrNull { it.optBoolean("self") }?.optString("id").orEmpty()
    }
    nodes.firstOrNull { it.optString("id") == localId || it.optBoolean("self") }?.let {
        positions[it.optString("id")] = center
    }

    val peers = nodes
        .filter { it.optString("id") != localId && !it.optBoolean("self") }
        .sortedBy { it.optString("id") }
    if (peers.isEmpty()) return positions

    val ringCount = kotlin.math.ceil(peers.size / 8.0).toInt().coerceAtLeast(1)
    val baseCount = peers.size / ringCount
    val extra = peers.size % ringCount
    var index = 0
    for (ring in 0 until ringCount) {
        val ringSize = baseCount + if (ring < extra) 1 else 0
        val radius = if (ringCount == 1) maxRadius else {
            maxRadius * (0.42f + 0.58f * (ring.toFloat() / (ringCount - 1).toFloat()))
        }
        for (slot in 0 until ringSize) {
            val angle = if (ringSize == 2) {
                -PI / 2.0 + (PI * slot)
            } else {
                -PI / 2.0 + (2.0 * PI * slot / ringSize) + (ring * PI / ringCount)
            }
            val id = peers[index].optString("id")
            val automatic = Offset(
                center.x + cos(angle).toFloat() * radius,
                center.y + sin(angle).toFloat() * radius
            )
            positions[id] = manualPositions[id] ?: automatic
            index++
        }
    }
    return positions
}

private fun findNodeAt(
    x: Float,
    y: Float,
    nodes: List<JSONObject>,
    selfId: String,
    width: Float,
    height: Float,
    labelSize: Float,
    peerRadius: Float,
    labelOffset: Float,
    manualPositions: Map<String, Offset> = emptyMap()
): PeerTarget? {
    val connectedNodes = nodes
        .filter { it.optString("id").isNotBlank() && (it.optString("id") == selfId || it.optBoolean("self") || it.optBoolean("connected")) }
        .distinctBy { it.optString("id") }
        .sortedBy { it.optString("id") }
    val positions = graphNodePositions(connectedNodes, width, height, selfId, manualPositions)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = labelSize }

    val selfNode = nodes.firstOrNull { it.optString("id") == selfId || it.optBoolean("self") }
    if (selfNode != null) {
        val point = positions[selfId] ?: Offset(width / 2f, height / 2f)
        val name = selfNode.optString("name").ifBlank { "This device" }.take(22)
        val halfWidth = paint.measureText(name) / 2f + 9f
        val baseline = point.y + peerRadius * 9f / 7f + labelOffset
        val selfHitRadius = peerRadius * 24f / 7f
        val onDot = (x - point.x) * (x - point.x) + (y - point.y) * (y - point.y) <= selfHitRadius * selfHitRadius
        val onLabel = x >= point.x - halfWidth && x <= point.x + halfWidth &&
            y >= baseline - labelSize - 4f && y <= baseline + 5f
        if (onDot || onLabel) {
            return PeerTarget(selfId, selfNode.optString("name").ifBlank { "This device" }, isSelf = true)
        }
    }

    return connectedNodes.firstOrNull { node ->
        if (node.optString("id") == selfId || node.optBoolean("self") || !node.optBoolean("connected")) return@firstOrNull false
        val point = positions[node.optString("id")] ?: return@firstOrNull false
        val name = node.optString("name").ifBlank { "SciNET node" }.take(22)
        val halfWidth = paint.measureText(name) / 2f + 9f
        val baseline = point.y + peerRadius + labelOffset
        val hitRadius = peerRadius + 12f
        val onDot = (x - point.x) * (x - point.x) + (y - point.y) * (y - point.y) <= hitRadius * hitRadius
        val onLabel = x >= point.x - halfWidth && x <= point.x + halfWidth &&
            y >= baseline - labelSize - 4f && y <= baseline + 5f
        onDot || onLabel
    }?.let { node ->
        PeerTarget(
            node.optString("id"),
            node.optString("name").ifBlank { "SciNET device" },
        )
    }
}

private fun openTransferredFile(context: android.content.Context, uri: Uri, mimeType: String) {
    val viewIntent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, mimeType.ifBlank { "*/*" })
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(viewIntent) }
        .onFailure {
            Toast.makeText(context, "No app can open this file", Toast.LENGTH_SHORT).show()
        }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> String.format("%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format("%.0f KB", bytes / 1024.0)
    else -> bytes.toString() + " B"
}
