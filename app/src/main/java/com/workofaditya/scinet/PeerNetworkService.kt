package com.workofaditya.scinet

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.media.AudioManager
import android.media.ToneGenerator
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkRequest
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.ext.SdkExtensions
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.selects.select
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.net.Inet4Address
import java.net.InetAddress
import java.net.Proxy
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.seconds

private const val NETWORK_LOG_TAG = NetworkLogStore.TAG
private const val PEER_PORT = 8765
private const val PEER_SERVICE_TYPE = "_scinet._tcp."
private const val PEER_PROTOCOL_VERSION = 2
private const val RADIO_CAPABILITY_LEGACY = "radio-pcm16-v1"
private const val RADIO_CAPABILITY_HIGH_QUALITY = "radio-pcm24k-v2"
private const val ACTION_RADIO_MICROPHONE_ACTIVE = "com.workofaditya.scinet.RADIO_MICROPHONE_ACTIVE"
private const val ACTION_RADIO_MICROPHONE_STOPPED = "com.workofaditya.scinet.RADIO_MICROPHONE_STOPPED"
private const val ACTION_STOP_PEER_SERVICE = "com.workofaditya.scinet.STOP_PEER_SERVICE"
private const val ACTION_RENAME_LOCAL_DEVICE = "com.workofaditya.scinet.RENAME_LOCAL_DEVICE"
private const val EXTRA_LOCAL_DEVICE_NAME = "com.workofaditya.scinet.EXTRA_LOCAL_DEVICE_NAME"

internal fun requestLocalDeviceRename(context: Context, name: String) {
    context.startService(
        Intent(context, PeerNetworkService::class.java)
            .setAction(ACTION_RENAME_LOCAL_DEVICE)
            .putExtra(EXTRA_LOCAL_DEVICE_NAME, name)
    )
}

internal fun updateRadioMicrophoneForeground(context: Context, active: Boolean) {
    val intent = Intent(context, PeerNetworkService::class.java).setAction(
        if (active) ACTION_RADIO_MICROPHONE_ACTIVE else ACTION_RADIO_MICROPHONE_STOPPED
    )
    if (active && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
    } else {
        context.startService(intent)
    }
}

private const val PEER_CHANNEL_ID = "scinet-mesh-network"
private const val PEER_NOTIFICATION_ID = 8765
private const val NSD_RESOLUTION_TIMEOUT_MS = 10000L
private const val NSD_DISCOVERY_REFRESH_MS = 60000L
private const val PEER_ENDPOINT_LOSS_GRACE_MS = 30000L
private const val PEER_ENDPOINT_TTL_MS = 120000L
private const val PEER_FALLBACK_ENDPOINT_TTL_MS = 60000L
private const val PEER_HEARTBEAT_TIMEOUT_MS = 25000L

internal object PeerNetworkState {
    @Volatile var localDeviceId: String = ""
    @Volatile var localDeviceName: String = "Android device"

    val peers = ConcurrentHashMap<String, JSONObject>()
    val knownPeers = ConcurrentHashMap<String, JSONObject>()
    val reportedNodes = ConcurrentHashMap<String, JSONObject>()
    val reportedLinks = ConcurrentHashMap<String, JSONObject>()
    private val messageSenders = ConcurrentHashMap<String, (String) -> Boolean>()
    private val binarySenders = ConcurrentHashMap<String, (ByteArray) -> Boolean>()
    private val peerNetworks = ConcurrentHashMap<String, Network>()

    fun setPeerNetwork(peerId: String, network: Network?) {
        if (network == null) peerNetworks.remove(peerId) else peerNetworks[peerId] = network
    }

    fun networkForPeer(peerId: String): Network? = peerNetworks[peerId]
    private val seenMeshActivityEvents = ConcurrentHashMap<String, Long>()
    private val seenRadioLinkEvents = ConcurrentHashMap<String, Long>()
    private val reportedRadioLinks = ConcurrentHashMap<String, JSONObject>()
    private val seenDeviceNameEvents = ConcurrentHashMap<String, Long>()

    fun publishMeshActivity(activity: JSONObject) {
        val eventId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        seenMeshActivityEvents[eventId] = now
        if (seenMeshActivityEvents.size > 512) {
            seenMeshActivityEvents.entries.removeIf { now - it.value > 120_000L }
        }
        val event = JSONObject(activity.toString())
            .put("type", "mesh_activity")
            .put("eventId", eventId)
            .put("originId", localDeviceId)
            .put("sentAt", now)
        val payload = event.toString()
        messageSenders.values.forEach { sender -> runCatching { sender(payload) } }
    }

    private fun sendMeshActivitySnapshot(peerId: String) {
        val sender = messageSenders[peerId] ?: return
        FileTransferManager.meshTransferActivities().forEach { activity ->
            val now = System.currentTimeMillis()
            val event = JSONObject()
                .put("type", "mesh_activity")
                .put("eventId", UUID.randomUUID().toString())
                .put("originId", activity.fromPeerId)
                .put("sentAt", now)
                .put("snapshot", true)
                .put("activity", "file_start")
                .put("fromPeerId", activity.fromPeerId)
                .put("toPeerId", activity.toPeerId)
                .put("transferId", activity.transferId)
                .put("fileName", activity.fileName)
            seenMeshActivityEvents[event.optString("eventId")] = now
            runCatching { sender(event.toString()) }
        }
    }

    fun relayMeshActivity(fromPeerId: String, event: JSONObject) {
        val eventId = event.optString("eventId")
        if (eventId.isBlank() || eventId.length > 80) return
        val now = System.currentTimeMillis()
        seenMeshActivityEvents.entries.removeIf { now - it.value > 120_000L }
        if (seenMeshActivityEvents.putIfAbsent(eventId, now) != null) return
        FileTransferManager.handleMeshActivity(event)
        if (event.optBoolean("snapshot")) return
        val payload = event.toString()
        messageSenders.forEach { (peerId, sender) ->
            if (peerId != fromPeerId) runCatching { sender(payload) }
        }
    }

    fun registerMessageSender(peerId: String, sender: (String) -> Boolean) {
        messageSenders[peerId] = sender
        sendMeshActivitySnapshot(peerId)
    }

    fun registerBinarySender(peerId: String, sender: (ByteArray) -> Boolean) {
        binarySenders[peerId] = sender
    }

    fun unregisterMessageSender(
        peerId: String,
        expectedMessageSender: ((String) -> Boolean)? = null,
        expectedBinarySender: ((ByteArray) -> Boolean)? = null
    ) {
        if (expectedMessageSender == null && expectedBinarySender == null) {
            messageSenders.remove(peerId)
            binarySenders.remove(peerId)
            return
        }
        expectedMessageSender?.let { messageSenders.remove(peerId, it) }
        expectedBinarySender?.let { binarySenders.remove(peerId, it) }
    }

    fun isRadioCapable(peerId: String): Boolean =
        peers[peerId]?.optBoolean("radioCapable") == true

    fun supportsHighQualityRadio(peerId: String): Boolean =
        peers[peerId]?.optBoolean("radioHighQuality") == true

    fun radioCapablePeerIds(): Set<String> =
        peers.entries.filter { it.value.optBoolean("radioCapable") }.map { it.key }.toSet()

    fun sendRadioAudio(peerId: String, payload: ByteArray): Boolean =
        binarySenders[peerId]?.invoke(payload) ?: false

    fun broadcastRadioAudio(payload: ByteArray) {
        binarySenders.values.forEach { sender -> runCatching { sender(payload) } }
    }

    fun broadcastRadioAudioExcept(excludedPeerId: String, payload: ByteArray) {
        binarySenders.forEach { (peerId, sender) ->
            if (peerId != excludedPeerId) runCatching { sender(payload) }
        }
    }

    fun publishRadioLinkState(a: String, b: String, active: Boolean, mode: String) {
        if (a.isBlank() || b.isBlank() || a == b) return
        val now = System.currentTimeMillis()
        val event = JSONObject()
            .put("type", "radio_link_state")
            .put("eventId", UUID.randomUUID().toString())
            .put("a", a)
            .put("b", b)
            .put("active", active)
            .put("mode", mode)
            .put("updatedAt", now)
        seenRadioLinkEvents.entries.removeIf { now - it.value > 30_000L }
        seenRadioLinkEvents[event.optString("eventId")] = now
        applyRadioLinkState(event)
        val payload = event.toString()
        messageSenders.values.forEach { sender -> runCatching { sender(payload) } }
    }

    fun relayRadioLinkState(fromPeerId: String, event: JSONObject) {
        val eventId = event.optString("eventId")
        if (eventId.isBlank() || eventId.length > 80) return
        val now = System.currentTimeMillis()
        seenRadioLinkEvents.entries.removeIf { now - it.value > 30_000L }
        if (seenRadioLinkEvents.putIfAbsent(eventId, now) != null) return
        applyRadioLinkState(event)
        val payload = event.toString()
        messageSenders.forEach { (peerId, sender) ->
            if (peerId != fromPeerId) runCatching { sender(payload) }
        }
    }

    fun publishDeviceName(deviceId: String, name: String) {
        if (deviceId.isBlank() || deviceId != localDeviceId || name.isBlank()) return
        val now = System.currentTimeMillis()
        val event = JSONObject()
            .put("type", "device_name")
            .put("eventId", UUID.randomUUID().toString())
            .put("deviceId", deviceId)
            .put("name", name)
            .put("updatedAt", now)
        seenDeviceNameEvents[event.optString("eventId")] = now
        val payload = event.toString()
        messageSenders.values.forEach { sender -> runCatching { sender(payload) } }
    }

    fun relayDeviceName(fromPeerId: String, event: JSONObject) {
        val eventId = event.optString("eventId")
        val deviceId = event.optString("deviceId")
        val name = event.optString("name").trim()
        if (eventId.isBlank() || eventId.length > 80 ||
            deviceId.isBlank() || deviceId == localDeviceId || deviceId.length > 64 ||
            name.isBlank() || name.length > 40
        ) return

        val now = System.currentTimeMillis()
        seenDeviceNameEvents.entries.removeIf { now - it.value > 120_000L }
        if (seenDeviceNameEvents.putIfAbsent(eventId, now) != null) return

        val updatedAt = event.optLong("updatedAt", now).coerceAtLeast(0L)
        val records = listOfNotNull(peers[deviceId], knownPeers[deviceId], reportedNodes[deviceId])
        if (records.maxOfOrNull { it.optLong("nameUpdatedAt", 0L) }?.let { it > updatedAt } == true) return

        val known = knownPeers[deviceId] ?: JSONObject().also { knownPeers[deviceId] = it }
        val reported = reportedNodes[deviceId] ?: JSONObject().also { reportedNodes[deviceId] = it }
        listOfNotNull(peers[deviceId], known, reported).distinct().forEach { record ->
            record.put("id", deviceId)
            record.put("name", name)
            record.put("nameUpdatedAt", updatedAt)
            record.put("updatedAt", maxOf(record.optLong("updatedAt", 0L), updatedAt))
        }

        val payload = event.toString()
        messageSenders.forEach { (peerId, sender) ->
            if (peerId != fromPeerId) runCatching { sender(payload) }
        }
    }

    private fun applyRadioLinkState(event: JSONObject) {
        val a = event.optString("a")
        val b = event.optString("b")
        if (a.isBlank() || b.isBlank() || a == b || a.length > 64 || b.length > 64) return
        val key = linkKey(a, b)
        val updatedAt = event.optLong("updatedAt", System.currentTimeMillis())
        val previous = reportedRadioLinks[key]
        if (previous != null && previous.optLong("updatedAt") > updatedAt) return
        val now = System.currentTimeMillis()
        reportedRadioLinks.entries.removeIf { now - it.value.optLong("updatedAt") > 120_000L }
        reportedRadioLinks[key] = JSONObject(event.toString())
            .put("active", event.optBoolean("active"))
            .put("updatedAt", updatedAt)
    }

    fun sendPeerMessage(peerId: String, message: String): Boolean =
        messageSenders[peerId]?.invoke(message) ?: false

    fun connectionInfo(peerId: String): PeerConnectionInfo? {
        val peer = peers[peerId] ?: return null
        if (!peer.optBoolean("connected")) return null
        return PeerConnectionInfo(
            id = peerId,
            name = peer.optString("name").ifBlank { "SciNET device" },
            ipAddress = peer.optString("host"),
            latencyMs = peer.optLong("latencyMs", -1L)
        )
    }

    fun clearLiveConnections() {
        // Notify active radio sessions before removing their transport senders.
        peers.keys.toList().forEach(RadioManager::onPeerDisconnected)
        peers.clear()
        messageSenders.clear()
        binarySenders.clear()
        peerNetworks.clear()
        val now = System.currentTimeMillis()
        knownPeers.values.forEach { peer ->
            peer.put("connected", false)
            peer.put("updatedAt", now)
        }
    }

    private fun linkKey(a: String, b: String): String = listOf(a, b).sorted().joinToString("|")

    fun mergeTopology(topology: JSONObject?) {
        if (topology == null) return
        val now = System.currentTimeMillis()
        val nodes = topology.optJSONArray("nodes") ?: org.json.JSONArray()
        for (index in 0 until nodes.length()) {
            val node = nodes.optJSONObject(index) ?: continue
            val id = node.optString("id")
            if (id.isBlank() || id == localDeviceId || id.length > 64) continue
            val incoming = JSONObject(node.toString())
            if (!incoming.has("updatedAt")) incoming.put("updatedAt", now)
            val old = reportedNodes[id]
            if (old == null || incoming.optLong("updatedAt") >= old.optLong("updatedAt")) {
                reportedNodes[id] = incoming
            }
        }

        val links = topology.optJSONArray("links") ?: org.json.JSONArray()
        for (index in 0 until links.length()) {
            val link = links.optJSONObject(index) ?: continue
            val a = link.optString("a")
            val b = link.optString("b")
            if (a.isBlank() || b.isBlank() || a == b || a.length > 64 || b.length > 64) continue
            val incoming = JSONObject(link.toString())
            if (!incoming.has("updatedAt")) incoming.put("updatedAt", now)
            val key = linkKey(a, b)
            val old = reportedLinks[key]
            if (old == null || incoming.optLong("updatedAt") >= old.optLong("updatedAt")) {
                reportedLinks[key] = incoming
            }
        }

        val radioLinks = topology.optJSONArray("radioLinks") ?: org.json.JSONArray()
        for (index in 0 until radioLinks.length()) {
            radioLinks.optJSONObject(index)?.let(::applyRadioLinkState)
        }
    }

    fun topology(): JSONObject {
        val now = System.currentTimeMillis()
        val nodes = LinkedHashMap<String, JSONObject>()
        if (localDeviceId.isNotBlank()) {
            nodes[localDeviceId] = JSONObject()
                .put("id", localDeviceId)
                .put("name", localDeviceName)
                .put("platform", "android")
                .put("connected", true)
                .put("self", true)
                .put("updatedAt", now)
        }

        reportedNodes.entries.removeIf { now - it.value.optLong("updatedAt", now) > 300_000L }
        reportedLinks.entries.removeIf { now - it.value.optLong("updatedAt", now) > 120_000L }
        if (reportedNodes.size > 512) {
            reportedNodes.entries
                .sortedBy { it.value.optLong("updatedAt", 0L) }
                .take(reportedNodes.size - 512)
                .forEach { reportedNodes.remove(it.key, it.value) }
        }
        if (reportedLinks.size > 1024) {
            reportedLinks.entries
                .sortedBy { it.value.optLong("updatedAt", 0L) }
                .take(reportedLinks.size - 1024)
                .forEach { reportedLinks.remove(it.key, it.value) }
        }

        for ((id, node) in reportedNodes) nodes[id] = JSONObject(node.toString())
        for ((id, node) in knownPeers) {
            val current = peers[id]
            nodes[id] = JSONObject()
                .put("id", id)
                .put("name", current?.optString("name")?.ifBlank { node.optString("name") } ?: node.optString("name", "SciNET device"))
                .put("platform", current?.optString("platform")?.ifBlank { node.optString("platform") } ?: node.optString("platform", "unknown"))
                .put("connected", current?.optBoolean("connected") == true)
                .put("self", false)
                .put("updatedAt", current?.optLong("lastSeen")?.takeIf { it > 0L } ?: node.optLong("updatedAt", now))
        }
        for ((id, node) in peers) {
            if (!nodes.containsKey(id)) nodes[id] = JSONObject(node.toString()).put("self", false)
        }

        val links = LinkedHashMap<String, JSONObject>()
        val allPeerIds = (knownPeers.keys + peers.keys).toSet()
        for (id in allPeerIds) {
            if (id.isBlank() || id == localDeviceId) continue
            val peer = peers[id]
            val known = knownPeers[id]
            val connected = peer?.optBoolean("connected") == true
            val updatedAt = peer?.optLong("lastSeen")?.takeIf { it > 0L }
                ?: known?.optLong("updatedAt")?.takeIf { it > 0L }
                ?: now
            links[linkKey(localDeviceId, id)] = JSONObject()
                .put("a", localDeviceId)
                .put("b", id)
                .put("connected", connected)
                .put("updatedAt", updatedAt)
        }

        for ((key, remote) in reportedLinks) {
            if (links.containsKey(key)) continue
            val updatedAt = remote.optLong("updatedAt")
            val fresh = updatedAt > 0L && now - updatedAt <= 20000L
            links[key] = JSONObject(remote.toString()).put("connected", remote.optBoolean("connected") && fresh)
        }

        for (link in links.values) {
            for (id in listOf(link.optString("a"), link.optString("b"))) {
                if (!nodes.containsKey(id) && id.isNotBlank() && id != localDeviceId) {
                    val known = reportedNodes[id]
                    nodes[id] = JSONObject()
                        .put("id", id)
                        .put("name", known?.optString("name", "SciNET device") ?: "SciNET device")
                        .put("platform", known?.optString("platform", "unknown") ?: "unknown")
                        .put("connected", false)
                        .put("self", false)
                        .put("updatedAt", known?.optLong("updatedAt") ?: 0L)
                }
            }
        }

        for ((id, node) in nodes) {
            if (id == localDeviceId) continue
            node.put("connected", links.values.any {
                (it.optString("a") == id || it.optString("b") == id) && it.optBoolean("connected")
            })
        }

        val activeRadioLinks = reportedRadioLinks.values.filter {
            it.optBoolean("active") && now - it.optLong("updatedAt") <= 8_000L
        }
        return JSONObject()
            .put("selfId", localDeviceId)
            .put("nodes", org.json.JSONArray(nodes.values.toList()))
            .put("links", org.json.JSONArray(links.values.toList()))
            .put("radioLinks", org.json.JSONArray(activeRadioLinks))
            .put("updatedAt", now)
    }
}

/** Keeps this Android device available as a peer server while dialing discovered peers. */
class PeerNetworkService : Service() {
    private data class PeerEndpoint(
        val id: String,
        val name: String,
        val platform: String,
        val host: String,
        val port: Int,
        val serviceName: String?,
        val resolvedAt: Long,
        val transport: String = "lan",
        val pairingSession: String? = null,
        val network: Network? = null,
        val localAddress: Inet4Address? = null
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val endpoints = ConcurrentHashMap<String, PeerEndpoint>()
    private val serviceResolutionQueue = ConcurrentLinkedQueue<NsdServiceInfo>()
    private val discoveryListeners = ConcurrentHashMap<String, NsdManager.DiscoveryListener>()
    private val queuedServiceNames = ConcurrentHashMap.newKeySet<String>()
    private val knownServiceInfos = ConcurrentHashMap<String, NsdServiceInfo>()
    private val serviceGenerations = ConcurrentHashMap<String, Long>()
    private val discoveryEventSequence = AtomicLong()
    private val resolutionAttempts = ConcurrentHashMap<String, Int>()
    private val resolutionGeneration = AtomicLong(0L)
    private val resolvingService = AtomicBoolean(false)
    private val nsdRecoveryScheduled = AtomicBoolean(false)
    private val nsdReregisterRequested = AtomicBoolean(false)
    private val connectionJobs = ConcurrentHashMap<String, kotlinx.coroutines.Job>()
    private val sockets = ConcurrentHashMap<String, WebSocket>()
    private val inboundSessionClosers = ConcurrentHashMap<String, suspend () -> Unit>()
    private val sessionRegistry = PeerSessionRegistry()
    private val connectionFeedbackRunning = AtomicBoolean(false)
    private var discoveryRefreshJob: kotlinx.coroutines.Job? = null
    private var peerReconciliationJob: kotlinx.coroutines.Job? = null
    private var serverRetryJob: kotlinx.coroutines.Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val observedLanNetworks = ConcurrentHashMap<Network, String>()

    private lateinit var nsdManager: NsdManager
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var subnetDiscoveryJob: kotlinx.coroutines.Job? = null
    private val subnetDiscoveryRunning = AtomicBoolean(false)
    private val initialSubnetScanCompleted = CompletableDeferred<Unit>()
    private var secondaryNsdStartupJob: kotlinx.coroutines.Job? = null
    private var httpServer: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var radioMicrophoneActive = false
    private lateinit var deviceId: String
    private lateinit var deviceName: String
    private val httpClient = OkHttpClient.Builder()
        // Peer traffic is always addressed directly to private LAN IPs. Never send
        // these WebSocket or QR probes through a system HTTP proxy.
        .proxy(Proxy.NO_PROXY)
        .pingInterval(20, TimeUnit.SECONDS)
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
    private var qrPairingController: QrPairingController? = null
    private val activePairingSessions = ConcurrentHashMap<String, Long>()

    override fun onCreate() {
        super.onCreate()
        NetworkLogStore.initialize(applicationContext)
        RadioManager.initialize(applicationContext)
        val preferences = getSharedPreferences("scinet-peer", Context.MODE_PRIVATE)
        deviceId = preferences.getString("device_id", null)
            ?: UUID.randomUUID().toString().replace("-", "").also {
                preferences.edit().putString("device_id", it).apply()
            }
        deviceName = preferences.getString("device_name", null)
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: Build.MODEL?.takeIf { it.isNotBlank() }
            ?: "Android device"

        PeerNetworkState.localDeviceId = deviceId
        PeerNetworkState.localDeviceName = deviceName
        NetworkLogStore.i("Peer service created: name=$deviceName, deviceId=$deviceId, Android=${Build.VERSION.SDK_INT}, port=$PEER_PORT, protocol=$PEER_PROTOCOL_VERSION")
        nsdManager = getSystemService(NsdManager::class.java)
        createNotificationChannel()
        acquireMulticastLock()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        NetworkLogStore.i("Peer service start command: action=${intent?.action ?: "default"}, startId=$startId")
        if (intent?.action == ACTION_STOP_PEER_SERVICE) {
            NetworkLogStore.i("Peer service stop requested from the notification.")
            stopForeground(Service.STOP_FOREGROUND_REMOVE)
            runCatching {
                getSystemService(ActivityManager::class.java)?.appTasks?.forEach { task ->
                    task.finishAndRemoveTask()
                }
            }
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_RENAME_LOCAL_DEVICE) {
            renameLocalDevice(intent.getStringExtra(EXTRA_LOCAL_DEVICE_NAME))
        }
        when (intent?.action) {
            ACTION_RADIO_MICROPHONE_ACTIVE -> radioMicrophoneActive = true
            ACTION_RADIO_MICROPHONE_STOPPED -> radioMicrophoneActive = false
        }
        val notificationText = if (radioMicrophoneActive) {
            "Radio voice session active • local mesh connected"
        } else {
            "Starting local node and discovering peers"
        }
        val notification = buildNotification(notificationText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val serviceTypes = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                if (radioMicrophoneActive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    0
                }
            startForeground(PEER_NOTIFICATION_ID, notification, serviceTypes)
        } else {
            startForeground(PEER_NOTIFICATION_ID, notification)
        }
        if (httpServer == null) startPeerServer()
        startNetworkMonitor()
        startPeerReconciliation()
        startPrimarySubnetDiscovery()
        startConnectionFeedbackMonitor()

        when (intent?.action) {
            ACTION_PAIRING_SHOW_QR -> qrPairingController().showQr(deviceId)
            ACTION_PAIRING_SCAN_QR -> qrPairingController().handleScannedCode(
                intent.getStringExtra(EXTRA_PAIRING_CODE).orEmpty()
            )
        }
        return START_STICKY
    }

    private fun qrPairingController(): QrPairingController {
        qrPairingController?.let { return it }
        return QrPairingController(
            applicationContext,
            onInviteCreated = { sessionId ->
                val now = System.currentTimeMillis()
                activePairingSessions.entries.removeIf { it.value <= now }
                activePairingSessions[sessionId] = now + 10 * 60 * 1000L
            },
            onConnect = ::connectToQrPeer
        ).also { qrPairingController = it }
    }

    private fun connectToQrPeer(
        code: PairingCode,
        hostAddress: String,
        network: Network?,
        onResult: (Boolean, String) -> Unit
    ) {
        scope.launch {
            NetworkLogStore.i("Probing QR peer at $hostAddress:${code.port}: expectedId=${code.deviceId}, session=${code.sessionId}, network=$network")
            val probeClient = network?.let {
                httpClient.newBuilder().socketFactory(it.socketFactory).build()
            } ?: httpClient
            val info = runCatching {
                val request = Request.Builder()
                    .url("http://$hostAddress:${code.port}/api/peer/info")
                    .get()
                    .build()
                probeClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        NetworkLogStore.e("QR peer-info request to $hostAddress:${code.port} returned HTTP ${response.code}")
                        null
                    } else {
                        response.body?.string()?.let(::JSONObject)
                    }
                }
            }.onFailure {
                NetworkLogStore.e("QR peer-info request to $hostAddress:${code.port} failed: ${it.message}", it)
            }.getOrNull()

            if (info == null) NetworkLogStore.w("QR peer-info probe failed at $hostAddress:${code.port}; no valid HTTP response received")
            val peerId = info?.optString("deviceId").orEmpty()
            val peerName = info?.optString("deviceName")?.ifBlank { "SciNET device" }
                ?: "SciNET device"
            val peerPort = info?.optInt("port", code.port) ?: -1
            if (info == null || peerId != code.deviceId || peerId == deviceId ||
                info.optInt("protocolVersion", -1) != PEER_PROTOCOL_VERSION ||
                peerPort !in 1..65535
            ) {
                NetworkLogStore.e("QR peer identity/protocol validation failed at $hostAddress: expected=${code.deviceId}, actual=$peerId, protocol=${info?.optInt("protocolVersion", -1)}, port=$peerPort")
                onResult(false, "No matching SciNET device answered at $hostAddress.")
                return@launch
            }

            if (PeerNetworkState.peers[peerId]?.optBoolean("connected") == true) {
                NetworkLogStore.i("QR peer $peerId is already connected; reusing the active connection")
                onResult(true, peerName)
                return@launch
            }

            val endpoint = PeerEndpoint(
                id = peerId,
                name = peerName.take(80),
                platform = info.optString("platform", "android").ifBlank { "android" }.take(24),
                host = hostAddress,
                port = peerPort,
                serviceName = null,
                resolvedAt = System.currentTimeMillis(),
                transport = "qr",
                pairingSession = code.sessionId,
                network = network
            )
            endpoints[peerId] = endpoint

            // Pairing is an explicit request. Replace only a pending dial; the
            // connected-LAN check above deliberately protects an active session.
            connectionJobs.remove(peerId)?.cancel()
            sockets.remove(peerId)?.cancel()
            sessionRegistry.invalidate(peerId)
            startPeerConnection(endpoint)

            val connected = withTimeoutOrNull(15.seconds) {
                while (PeerNetworkState.peers[peerId]?.optBoolean("connected") != true) {
                    delay(120L)
                }
                true
            } == true

            if (connected) {
                NetworkLogStore.i("QR WebSocket handshake completed for $peerName ($peerId)")
                onResult(true, peerName)
            } else {
                NetworkLogStore.e("QR WebSocket handshake timed out for $peerName ($peerId) at $hostAddress")
                if (endpoints[peerId] === endpoint) endpoints.remove(peerId, endpoint)
                connectionJobs.remove(peerId)?.cancel()
                sockets.remove(peerId)?.cancel()
                sessionRegistry.invalidate(peerId)
                onResult(false, "SciNET was found, but the peer connection did not finish.")
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startPeerReconciliation() {
        if (peerReconciliationJob?.isActive == true) return
        peerReconciliationJob = scope.launch {
            while (isActive) {
                val now = System.currentTimeMillis()
                for (endpoint in endpoints.values.toList()) {
                    val connected = PeerNetworkState.peers[endpoint.id]?.optBoolean("connected") == true
                    val endpointTtl = if (endpoint.serviceName == null) {
                        PEER_FALLBACK_ENDPOINT_TTL_MS
                    } else {
                        PEER_ENDPOINT_TTL_MS
                    }
                    if (!connected && now - endpoint.resolvedAt > endpointTtl) {
                        endpoints.remove(endpoint.id, endpoint)
                        sessionRegistry.forget(endpoint.id)
                        connectionJobs[endpoint.id]?.cancel()
                        continue
                    }
                    if (!connected) startPeerConnection(endpoint)
                }

                // Refresh addresses while the service is still advertised. This
                // keeps the endpoint lease useful after DHCP address changes.
                for ((serviceName, service) in knownServiceInfos) {
                    val endpoint = endpoints.values.firstOrNull { it.serviceName == serviceName }
                        ?: continue
                    if (now - endpoint.resolvedAt >= 45_000L &&
                        queuedServiceNames.add(serviceName)
                    ) {
                        serviceResolutionQueue.add(service)
                    }
                }
                resolveNextService()
                delay(4000L)
            }
        }
    }

    private fun startConnectionFeedbackMonitor() {
        if (!connectionFeedbackRunning.compareAndSet(false, true)) return
        scope.launch {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 65)
            val previous = mutableSetOf<String>()
            var initialized = false
            try {
                while (isActive) {
                    val current = PeerNetworkState.peers.keys.toSet()
                    if (!initialized) {
                        previous.addAll(current)
                        initialized = true
                    } else {
                        val connected = current - previous
                        val disconnected = previous - current
                        if (connected.isNotEmpty()) {
                            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 90)
                            delay(130)
                            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 90)
                        }
                        if (disconnected.isNotEmpty()) {
                            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 110)
                        }
                        previous.clear()
                        previous.addAll(current)
                    }
                    delay(350)
                }
            } finally {
                tone.release()
                connectionFeedbackRunning.set(false)
            }
        }
    }

    private fun startPeerServer() {
        try {
            NetworkLogStore.i("Starting peer server on 0.0.0.0:$PEER_PORT")
            httpServer = embeddedServer(CIO, host = "0.0.0.0", port = PEER_PORT) {
                install(WebSockets) {
                    pingPeriod = 20.seconds
                    timeout = 35.seconds
                    maxFrameSize = 64L * 1024L
                }
                routing {

                    get("/apk/{token}/SciNET.apk") {
                        val remoteHost = call.request.local.remoteHost
                        val token = call.parameters["token"].orEmpty()
                        val apk = ApkBootstrap.fileForToken(token)
                        if (!isPrivateLanAddress(remoteHost) || apk == null || !apk.isFile || !apk.canRead()) {
                            call.respondText(
                                "This SciNET APK link is invalid or has expired.",
                                ContentType.Text.Plain,
                                HttpStatusCode.Forbidden
                            )
                            return@get
                        }
                        call.response.header(HttpHeaders.ContentDisposition, "attachment; filename=SciNET.apk")
                        call.respondFile(apk)
                    }
                    get("/health") {
                        call.respondText(
                            JSONObject()
                                .put("service", "SciNET")
                                .put("status", "online")
                                .put("deviceId", deviceId)
                                .put("protocolVersion", PEER_PROTOCOL_VERSION)
                                .toString(),
                            ContentType.Application.Json
                        )
                    }
                    get("/api/peer/info") {
                        call.respondText(
                            JSONObject()
                                .put("deviceId", deviceId)
                                .put("deviceName", deviceName)
                                .put("platform", "android")
                                .put("protocolVersion", PEER_PROTOCOL_VERSION)
                                .put("port", PEER_PORT)
                                .put("peers", org.json.JSONArray(PeerNetworkState.peers.values.toList()))
                                .toString(),
                            ContentType.Application.Json
                        )
                    }
                    get("/api/peer/topology") {
                        call.respondText(PeerNetworkState.topology().toString(), ContentType.Application.Json)
                    }
                    get("/drop/{token}") {
                        val token = call.parameters["token"].orEmpty()
                        val session = SciNETDropManager.resolve(token, call.request.local.remoteHost)
                        if (session == null) {
                            call.respondText("This SciNET Drop link is invalid or has expired.", ContentType.Text.Plain, HttpStatusCode.NotFound)
                        } else {
                            call.response.header(HttpHeaders.CacheControl, "no-store")
                            if (session.files.size == 1) {
                                call.respondRedirect("/drop/$token/0")
                            } else {
                                call.respondText(SciNETDropManager.downloadPage(session), ContentType.Text.Html)
                            }
                        }
                    }
                    get("/drop/{token}/{index}") {
                        val token = call.parameters["token"].orEmpty()
                        val index = call.parameters["index"]?.toIntOrNull()
                        val session = SciNETDropManager.resolve(token, call.request.local.remoteHost)
                        val file = index?.let { session?.files?.getOrNull(it) }
                        if (session == null || file == null) {
                            call.respondText("This SciNET Drop link is invalid or has expired.", ContentType.Text.Plain, HttpStatusCode.NotFound)
                            return@get
                        }

                        call.response.header(HttpHeaders.CacheControl, "no-store")
                        val range = SciNETDropManager.parseRange(
                            call.request.headers[HttpHeaders.Range],
                            file.size
                        )
                        if (range == null) {
                            call.response.header(HttpHeaders.ContentRange, "bytes */${file.size}")
                            call.respondText("", ContentType.Text.Plain, HttpStatusCode.RequestedRangeNotSatisfiable)
                            return@get
                        }

                        call.response.header(HttpHeaders.AcceptRanges, "bytes")
                        call.response.header(HttpHeaders.ContentDisposition, SciNETDropManager.contentDisposition(file.fileName))
                        call.response.header(HttpHeaders.ContentLength, range.length.toString())
                        if (range.partial) {
                            call.response.header(
                                HttpHeaders.ContentRange,
                                "bytes ${range.start}-${range.end}/${file.size}"
                            )
                        }
                        val contentType = runCatching { ContentType.parse(file.mimeType) }
                            .getOrDefault(ContentType.Application.OctetStream)
                        call.respondOutputStream(
                            contentType = contentType,
                            status = if (range.partial) HttpStatusCode.PartialContent else HttpStatusCode.OK
                        ) {
                            SciNETDropManager.writeRange(token, file.index, range, this)
                        }
                    }
                    get("/api/transfers/{transferId}/chunk") {
                        val remoteHost = call.request.local.remoteHost
                        val senderId = call.request.headers["X-SciNET-From"].orEmpty()
                        val transferId = call.parameters["transferId"].orEmpty()
                        val peer = PeerNetworkState.peers[senderId]
                        if (!isPrivateLanAddress(remoteHost) || peer?.optBoolean("connected") != true ||
                            (peer.optString("host").isNotBlank() && peer.optString("host") != remoteHost)
                        ) {
                            call.respondText(
                                JSONObject().put("error", "Only a directly connected LAN peer can download").toString(),
                                ContentType.Application.Json,
                                HttpStatusCode.Forbidden
                            )
                            return@get
                        }

                        val offset = call.request.queryParameters["offset"]?.toLongOrNull() ?: -1L
                        val length = call.request.queryParameters["length"]?.toIntOrNull() ?: -1
                        if (transferId.isBlank() || offset < 0L || length !in 1..(2 * 1024 * 1024)) {
                            call.respondText(
                                JSONObject().put("error", "Invalid chunk request").toString(),
                                ContentType.Application.Json,
                                HttpStatusCode.BadRequest
                            )
                            return@get
                        }

                        val bytes = FileTransferManager.readOutgoingChunk(
                            this@PeerNetworkService, senderId, transferId, offset, length
                        )
                        if (bytes == null) {
                            call.respondText(
                                JSONObject().put("error", "Transfer is not available").toString(),
                                ContentType.Application.Json,
                                HttpStatusCode.Conflict
                            )
                        } else {
                            call.respondBytes(bytes, ContentType.Application.OctetStream)
                        }
                    }
                    webSocket("/ws/peer") {
                        val remoteAddress = call.request.local.remoteHost
                        if (!isPrivateLanAddress(remoteAddress)) {
                            NetworkLogStore.w("Rejected inbound peer socket from non-private address $remoteAddress")
                            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "SciNET peers must use a private local network"))
                            return@webSocket
                        }

                        val firstFrame = withTimeoutOrNull(8.seconds) { incoming.receive() }
                        if (firstFrame == null) NetworkLogStore.w("Inbound WebSocket from $remoteAddress timed out waiting for peer hello")
                        val helloText = (firstFrame as? Frame.Text)?.readText()
                        val hello = runCatching { JSONObject(helloText ?: "") }.getOrNull()
                        val remoteId = hello?.optString("deviceId").orEmpty()
                        val remoteName = hello?.optString("deviceName").orEmpty()
                        val remotePlatform = hello?.optString("platform").orEmpty()
                        val version = hello?.optInt("protocolVersion", -1) ?: -1
                        val remoteTransport = hello?.optString("transport", "lan").orEmpty()
                        val pairingSession = hello?.optString("pairingSession").orEmpty()
                        val now = System.currentTimeMillis()
                        activePairingSessions.entries.removeIf { it.value <= now }
                        val qrPairingAccepted = remoteTransport == "qr" &&
                            pairingSession.isNotBlank() &&
                            activePairingSessions[pairingSession]?.let { it > now } == true
                        NetworkLogStore.i("Inbound peer hello from $remoteAddress: id=$remoteId, name=$remoteName, platform=$remotePlatform, version=$version, transport=$remoteTransport, qrAuthorized=$qrPairingAccepted")

                        if (hello?.optString("type") != "hello" ||
                            remoteId.isBlank() || remoteId.length > 64 ||
                            remoteId == deviceId ||
                            version != PEER_PROTOCOL_VERSION ||
                            (remoteTransport == "qr" && !qrPairingAccepted)
                        ) {
                            NetworkLogStore.w("Rejected inbound hello from $remoteAddress: type=${hello?.optString("type")}, id=$remoteId, version=$version, transport=$remoteTransport, qrAuthorized=$qrPairingAccepted")
                            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Invalid SciNET peer hello"))
                            return@webSocket
                        }

                        val advertisedPort = hello.optInt("port", PEER_PORT)
                        if (advertisedPort !in 1..65535) {
                            NetworkLogStore.w("Rejected inbound peer $remoteId with invalid advertised port $advertisedPort")
                            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Invalid peer port"))
                            return@webSocket
                        }

                        val currentSession = sessionRegistry.current(remoteId)
                        val localOutboundInProgress =
                            currentSession?.state == PeerSessionRegistry.State.CONNECTING &&
                                currentSession.direction == PeerSessionRegistry.Direction.OUTBOUND

                        if (!qrPairingAccepted && localOutboundInProgress &&
                            PeerSessionRegistry.prefersOutboundOnSimultaneousDial(deviceId, remoteId)
                        ) {
                            // Both devices began dialing before either handshake completed.
                            // Keep one consistent socket direction for this collision only.
                            NetworkLogStore.i("Rejected simultaneous inbound socket from $remoteId; retaining this device's active outbound attempt (local=$deviceId)")
                            close(CloseReason(CloseReason.Codes.NORMAL, "Simultaneous dial resolved in favor of local outbound"))
                            return@webSocket
                        }

                        if (PeerNetworkState.peers[remoteId]?.optBoolean("connected") == true) {
                            NetworkLogStore.d("Ignored duplicate inbound socket from already-connected peer $remoteId ($remoteAddress)")
                            close(CloseReason(CloseReason.Codes.NORMAL, "Peer is already connected"))
                            return@webSocket
                        }

                        // The peer's inbound attempt wins unless both sides are
                        // already dialing. In that collision, the peer-ID tie-breaker
                        // above ensures both devices retain the same physical socket.
                        // Cancel any local attempt before taking ownership of the inbound session.
                        connectionJobs[remoteId]?.cancel()
                        sockets.remove(remoteId)?.cancel()
                        val session = sessionRegistry.takeOver(remoteId, PeerSessionRegistry.Direction.INBOUND)
                        if (session == null) {
                            NetworkLogStore.w("Inbound session for $remoteId rejected: another session owns the peer slot")
                            close(CloseReason(CloseReason.Codes.NORMAL, "Peer session already owned"))
                            return@webSocket
                        }

                        var peerRecord: JSONObject? = null
                        var closeSession: (suspend () -> Unit)? = null
                        var textSender: ((String) -> Boolean)? = null
                        var binarySender: ((ByteArray) -> Boolean)? = null
                        var remoteSupportsRadio = false
                        var outgoingText: Channel<String>? = null
                        var outgoingAudio: Channel<ByteArray>? = null
                        var writerJob: kotlinx.coroutines.Job? = null
                        var heartbeatJob: kotlinx.coroutines.Job? = null

                        try {
                            val remoteCapabilities = hello.optJSONArray("capabilities") ?: org.json.JSONArray()
                            val remoteSupportsHighQualityRadio = (0 until remoteCapabilities.length()).any {
                                remoteCapabilities.optString(it) == RADIO_CAPABILITY_HIGH_QUALITY
                            }
                            remoteSupportsRadio = remoteSupportsHighQualityRadio ||
                                (0 until remoteCapabilities.length()).any {
                                    remoteCapabilities.optString(it) == RADIO_CAPABILITY_LEGACY
                                }
                            val record = JSONObject()
                                .put("id", remoteId)
                                .put("radioCapable", remoteSupportsRadio)
                                .put("radioHighQuality", remoteSupportsHighQualityRadio)
                                .put("name", remoteName.ifBlank { "SciNET device" }.take(80))
                                .put("platform", remotePlatform.ifBlank { "unknown" }.take(24))
                                .put("host", remoteAddress)
                                .put("port", advertisedPort)
                                .put("transport", remoteTransport)
                                .put("connected", true)
                                .put("lastSeen", System.currentTimeMillis())
                                .put("latencyMs", -1L)
                            peerRecord = record

                            if (!sessionRegistry.markConnected(session)) {
                                NetworkLogStore.w("Inbound peer $remoteId handshake completed but session ownership changed before activation")
                                close(CloseReason(CloseReason.Codes.NORMAL, "Peer session ownership changed"))
                                return@webSocket
                            }

                            val closeCurrentSession: suspend () -> Unit = {
                                close(CloseReason(CloseReason.Codes.GOING_AWAY, "Local network changed"))
                            }
                            closeSession = closeCurrentSession
                            inboundSessionClosers[remoteId] = closeCurrentSession

                            PeerNetworkState.peers[remoteId] = record
                            NetworkLogStore.i("Inbound peer connected: $remoteName ($remoteId) at $remoteAddress:$advertisedPort; transport=$remoteTransport, radio=$remoteSupportsRadio, highQualityRadio=$remoteSupportsHighQualityRadio")
                            if (qrPairingAccepted) {
                                val pairingState = PairingStatus.state.value
                                PairingStatus.update(
                                    pairingState.copy(
                                        message = "Connected to $remoteName. This QR can still add another device."
                                    )
                                )
                            }
                            PeerNetworkState.knownPeers[remoteId] =
                                JSONObject(record.toString()).put("updatedAt", System.currentTimeMillis())
                            PeerNetworkState.mergeTopology(hello.optJSONObject("topology"))

                            // Control messages stay ordered and bounded. Audio uses
                            // a non-dropping queue; WebSocket/TCP preserves frame order.
                            val textChannel = Channel<String>(capacity = 256)
                            outgoingText = textChannel
                            val audioChannel = Channel<ByteArray>(Channel.UNLIMITED)
                            outgoingAudio = audioChannel

                            val sendText: (String) -> Boolean = { payload ->
                                textChannel.trySend(payload).isSuccess
                            }
                            textSender = sendText
                            PeerNetworkState.registerMessageSender(remoteId, sendText)

                            val sendAudio: (ByteArray) -> Boolean = { payload ->
                                audioChannel.trySend(payload.copyOf()).isSuccess
                            }
                            binarySender = sendAudio
                            if (remoteSupportsRadio) {
                                PeerNetworkState.registerBinarySender(remoteId, sendAudio)
                            }

                            val lastPeerActivityAt = AtomicLong(System.currentTimeMillis())
                            outgoing.send(
                                Frame.Text(
                                    JSONObject()
                                        .put("type", "welcome")
                                        .put("protocolVersion", PEER_PROTOCOL_VERSION)
                                        .put("deviceId", deviceId)
                                        .put("deviceName", deviceName)
                                        .put("platform", "android")
                                        .put("capabilities", org.json.JSONArray(listOf("mesh-v2", "topology-v1", "file-transfer-v1", "text-v1", RADIO_CAPABILITY_LEGACY, RADIO_CAPABILITY_HIGH_QUALITY)))
                                        .put("topology", PeerNetworkState.topology())
                                        .toString()
                                )
                            )

                            writerJob = scope.launch {
                                while (isActive) {
                                    val text = textChannel.tryReceive().getOrNull()
                                    if (text != null) {
                                        outgoing.send(Frame.Text(text))
                                        continue
                                    }
                                    val audio = audioChannel.tryReceive().getOrNull()
                                    if (audio != null) {
                                        outgoing.send(Frame.Binary(true, audio))
                                        continue
                                    }
                                    select<Unit> {
                                        textChannel.onReceive { outgoing.send(Frame.Text(it)) }
                                        audioChannel.onReceive { outgoing.send(Frame.Binary(true, it)) }
                                    }
                                }
                            }

                            heartbeatJob = scope.launch {
                                while (isActive) {
                                    delay(5.seconds)
                                    val now = System.currentTimeMillis()
                                    if (now - lastPeerActivityAt.get() > PEER_HEARTBEAT_TIMEOUT_MS) {
                                        NetworkLogStore.w("Inbound peer $remoteId heartbeat timed out after ${now - lastPeerActivityAt.get()}ms")
                                        this@webSocket.close(
                                            CloseReason(CloseReason.Codes.GOING_AWAY, "Peer heartbeat timed out")
                                        )
                                        break
                                    }
                                    val sent = textChannel.trySend(
                                        JSONObject()
                                            .put("type", "heartbeat")
                                            .put("deviceId", deviceId)
                                            .put("sentAt", now)
                                            .toString()
                                    ).isSuccess
                                    if (!sent) {
                                        NetworkLogStore.e("Inbound peer $remoteId send queue is full; closing session")
                                        this@webSocket.close(
                                            CloseReason(CloseReason.Codes.INTERNAL_ERROR, "Peer send queue is full")
                                        )
                                        break
                                    }
                                }
                            }

                            for (frame in incoming) {
                                if (!sessionRegistry.isCurrent(session)) {
                                    close(
                                        CloseReason(CloseReason.Codes.GOING_AWAY, "Peer session is no longer active")
                                    )
                                    break
                                }
                                if (frame is Frame.Binary) {
                                    lastPeerActivityAt.set(System.currentTimeMillis())
                                    RadioManager.handleIncomingAudio(remoteId, frame.readBytes())
                                    continue
                                }
                                if (frame !is Frame.Text) continue
                                val message = runCatching { JSONObject(frame.readText()) }.getOrNull() ?: continue
                                lastPeerActivityAt.set(System.currentTimeMillis())
                                PeerNetworkState.mergeTopology(message.optJSONObject("topology"))
                                when (message.optString("type")) {
                                    "mesh_activity" -> PeerNetworkState.relayMeshActivity(remoteId, message)
                                    "radio_link_state" -> PeerNetworkState.relayRadioLinkState(remoteId, message)
                                    "device_name" -> PeerNetworkState.relayDeviceName(remoteId, message)
                                    "radio_control" -> RadioManager.handleControl(remoteId, message)
                                    else -> FileTransferManager.handleSignal(applicationContext, remoteId, message)
                                }
                                if (message.optString("type") == "heartbeat") {
                                    val now = System.currentTimeMillis()
                                    record.put("lastSeen", now)
                                    PeerNetworkState.knownPeers[remoteId]?.put("updatedAt", now)
                                    textChannel.trySend(
                                        JSONObject()
                                            .put("type", "heartbeat_ack")
                                            .put("deviceId", deviceId)
                                            .put("sentAt", message.optLong("sentAt"))
                                            .put("topology", PeerNetworkState.topology())
                                            .toString()
                                    )
                                } else if (message.optString("type") == "heartbeat_ack") {
                                    val now = System.currentTimeMillis()
                                    record.put("lastSeen", now)
                                    val sentAt = message.optLong("sentAt", 0L)
                                    if (sentAt > 0L) {
                                        val latency = (now - sentAt).coerceAtLeast(0L)
                                        record.put("latencyMs", latency)
                                        PeerNetworkState.knownPeers[remoteId]
                                            ?.put("latencyMs", latency)
                                            ?.put("updatedAt", now)
                                    }
                                }
                            }
                        } finally {
                            heartbeatJob?.cancel()
                            writerJob?.cancel()
                            outgoingText?.close()
                            outgoingAudio?.close()
                            closeSession?.let { inboundSessionClosers.remove(remoteId, it) }
                            sessionRegistry.release(session)

                            val record = peerRecord
                            val removed = record?.let { PeerNetworkState.peers.remove(remoteId, it) } ?: false
                            if (textSender != null || (remoteSupportsRadio && binarySender != null)) {
                                PeerNetworkState.unregisterMessageSender(
                                    remoteId,
                                    textSender,
                                    binarySender.takeIf { remoteSupportsRadio }
                                )
                            }
                            if (removed) {
                                NetworkLogStore.w("Inbound peer disconnected: $remoteId at $remoteAddress; active transport=$remoteTransport")
                                RadioManager.onPeerDisconnected(remoteId)
                                PeerNetworkState.knownPeers[remoteId]
                                    ?.put("connected", false)
                                    ?.put("updatedAt", System.currentTimeMillis())
                            }
                        }
                    }
                }
            }.start(wait = false)

            NetworkLogStore.i("Peer server started on port $PEER_PORT; primary subnet discovery is running")
            startSecondaryNsdAfterInitialSubnetScan()
            updateNotification("Peer server active • discovering nearby SciNET nodes")
        } catch (error: Exception) {
            NetworkLogStore.e("Peer server failed to start: ${error.message}", error)
            httpServer = null
            updateNotification("Peer server could not start: " + (error.message ?: "port unavailable"))
            if (serverRetryJob?.isActive != true) {
                serverRetryJob = scope.launch {
                    NetworkLogStore.w("Retrying peer server startup in 5 seconds")
                    delay(5000L)
                    serverRetryJob = null
                    if (isActive && httpServer == null) startPeerServer()
                }
            }
        }
    }

    private fun renameLocalDevice(requestedName: String?) {
        val name = requestedName?.trim()
            ?.takeIf { it.isNotBlank() && it.length <= 40 && it.none { char -> char.code < 0x20 || char.code in 0x7f..0x9f } }
            ?: return
        if (name == deviceName) return

        deviceName = name
        getSharedPreferences("scinet-peer", Context.MODE_PRIVATE)
            .edit()
            .putString("device_name", name)
            .apply()
        PeerNetworkState.localDeviceName = name
        PeerNetworkState.publishDeviceName(deviceId, name)
        NetworkLogStore.i("Local device renamed to $name")
        scheduleNsdRecovery(reRegister = true)
    }

    private fun startSecondaryNsdAfterInitialSubnetScan() {
        if (secondaryNsdStartupJob?.isActive == true) return
        secondaryNsdStartupJob = scope.launch {
            initialSubnetScanCompleted.await()
            if (!isActive) return@launch

            NetworkLogStore.i("Starting secondary mDNS registration and discovery after the initial subnet scan")
            runCatching { startNsd() }
                .onFailure { NetworkLogStore.e("Could not start secondary mDNS discovery", it) }
            startDiscoveryRefreshWatchdog()
        }
    }

    private fun startNsd() {
        if (registrationListener == null) startNsdRegistration()
        startServiceDiscovery()
    }

    private fun createPeerServiceInfo(): NsdServiceInfo =
        NsdServiceInfo().apply {
            serviceName = "SciNET-" + deviceId.take(8)
            serviceType = PEER_SERVICE_TYPE
            port = PEER_PORT
            setAttribute("id", deviceId)
            setAttribute("name", deviceName.take(60))
            setAttribute("platform", "android")
            setAttribute("protocol", PEER_PROTOCOL_VERSION.toString())
            setAttribute("ws", "/ws/peer")
        }

    private fun startNsdRegistration() {
        val serviceInfo = createPeerServiceInfo()
        lateinit var listener: NsdManager.RegistrationListener
        listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(service: NsdServiceInfo) {
                NetworkLogStore.i("mDNS service registered: ${service.serviceName}, type=${service.serviceType}, port=${service.port}, deviceId=$deviceId")
            }

            override fun onRegistrationFailed(service: NsdServiceInfo, errorCode: Int) {
                NetworkLogStore.e("mDNS service registration failed: $errorCode")
                if (registrationListener !== this) return
                registrationListener = null
                scheduleNsdRecovery(reRegister = true)
            }

            override fun onServiceUnregistered(service: NsdServiceInfo) {
                NetworkLogStore.w("mDNS service unregistered: ${service.serviceName}")
            }

            override fun onUnregistrationFailed(service: NsdServiceInfo, errorCode: Int) {
                NetworkLogStore.w("mDNS service unregistration failed: $errorCode")
                if (registrationListener !== this) return
                registrationListener = null
                scheduleNsdRecovery(reRegister = true)
            }
        }

        registrationListener = listener
        try {
            nsdManager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (error: Exception) {
            NetworkLogStore.e("Could not register mDNS peer service: ${error.message}", error)
            if (registrationListener === listener) registrationListener = null
            scheduleNsdRecovery(reRegister = true)
        }
    }

    private fun supportsNetworkScopedNsd(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.TIRAMISU) >= 3

    private fun supportsLiveNsdResolution(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.TIRAMISU) >= 7

    private fun localDiscoveryNetworks(): List<Network> {
        if (!supportsNetworkScopedNsd()) return emptyList()
        val connectivity = getSystemService(ConnectivityManager::class.java)
        return runCatching {
            connectivity.allNetworks.filter { network ->
                val capabilities = connectivity.getNetworkCapabilities(network) ?: return@filter false
                val isLan = capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ||
                    capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)
                isLan && connectivity.getLinkProperties(network)?.linkAddresses?.any { link ->
                    val address = link.address as? Inet4Address
                    address?.isSiteLocalAddress == true && !address.isLoopbackAddress
                } == true
            }
        }.getOrDefault(emptyList())
    }

    private fun startServiceDiscovery() {
        if (discoveryListeners.isNotEmpty()) return

        val networks = localDiscoveryNetworks()
        if (supportsNetworkScopedNsd() && networks.isNotEmpty()) {
            networks.forEach(::startServiceDiscoveryOnNetwork)
        } else {
            // Compatibility fallback for older Android releases and hotspot-owner
            // interfaces that Android does not expose as a ConnectivityManager Network.
            startServiceDiscoveryOnNetwork(null)
        }
    }

    private fun startServiceDiscoveryOnNetwork(network: Network?) {
        val key = network?.networkHandle?.toString() ?: "all"
        if (discoveryListeners.containsKey(key)) return

        lateinit var listener: NsdManager.DiscoveryListener
        listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {
                NetworkLogStore.i("mDNS discovery started on $key")
            }

            override fun onDiscoveryStopped(serviceType: String) {
                if (discoveryListeners.remove(key, this)) {
                    NetworkLogStore.w("mDNS discovery stopped on $key")
                    scheduleNsdRecovery()
                }
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                discoveryListeners.remove(key, this)
                NetworkLogStore.e("mDNS discovery start failed on $key: $errorCode")
                scheduleNsdRecovery()
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                discoveryListeners.remove(key, this)
                NetworkLogStore.w("mDNS discovery stop failed on $key: $errorCode")
                scheduleNsdRecovery()
            }

            override fun onServiceFound(service: NsdServiceInfo) {
                if (discoveryListeners[key] !== this) return
                if (service.serviceName == "SciNET-" + deviceId.take(8)) return
                if (!service.serviceName.startsWith("SciNET-")) return
                NetworkLogStore.d("mDNS found ${service.serviceName} on $key")
                knownServiceInfos[service.serviceName] = service
                if (queuedServiceNames.add(service.serviceName)) {
                    serviceGenerations[service.serviceName] = discoveryEventSequence.incrementAndGet()
                    serviceResolutionQueue.add(service)
                    resolveNextService()
                }
            }

            override fun onServiceLost(service: NsdServiceInfo) {
                if (discoveryListeners[key] !== this) return
                NetworkLogStore.w("mDNS advertisement lost: ${service.serviceName} on $key")
                serviceResolutionQueue.removeIf { it.serviceName == service.serviceName }
                queuedServiceNames.remove(service.serviceName)
                resolutionAttempts.remove(service.serviceName)

                val lostGeneration = discoveryEventSequence.incrementAndGet()
                serviceGenerations[service.serviceName] = lostGeneration
                val lostEndpoint = endpoints.values.firstOrNull {
                    it.serviceName == service.serviceName
                } ?: run {
                    knownServiceInfos.remove(service.serviceName)
                    return
                }
                val resolvedAt = lostEndpoint.resolvedAt
                scope.launch {
                    delay(PEER_ENDPOINT_LOSS_GRACE_MS)
                    if (serviceGenerations[service.serviceName] != lostGeneration) return@launch
                    knownServiceInfos.remove(service.serviceName)
                    val current = endpoints[lostEndpoint.id]
                    if (current?.serviceName == service.serviceName && current.resolvedAt == resolvedAt) {
                        endpoints.remove(lostEndpoint.id, current)
                        if (PeerNetworkState.peers[lostEndpoint.id]?.optBoolean("connected") != true) {
                            connectionJobs[lostEndpoint.id]?.cancel()
                            sessionRegistry.forget(lostEndpoint.id)
                        }
                    }
                }
            }
        }

        discoveryListeners[key] = listener
        try {
            if (supportsNetworkScopedNsd() && network != null) {
                nsdManager.discoverServices(
                    PEER_SERVICE_TYPE,
                    NsdManager.PROTOCOL_DNS_SD,
                    network,
                    Executor { command -> scope.launch { command.run() } },
                    listener
                )
            } else {
                nsdManager.discoverServices(
                    PEER_SERVICE_TYPE,
                    NsdManager.PROTOCOL_DNS_SD,
                    listener
                )
            }
        } catch (error: Exception) {
            discoveryListeners.remove(key, listener)
            NetworkLogStore.e("Could not start mDNS discovery on $key: ${error.message}", error)
            scheduleNsdRecovery()
        }
    }

    private fun stopServiceDiscovery() {
        val listeners = discoveryListeners.entries.toList()
        discoveryListeners.clear()
        listeners.forEach { (_, listener) ->
            runCatching { nsdManager.stopServiceDiscovery(listener) }
        }
    }

    private suspend fun restartServiceDiscovery() {
        stopServiceDiscovery()
        // NSD stop is asynchronous; give Android's discovery daemon time to
        // release the previous listener before registering a fresh one.
        delay(500L)
        startServiceDiscovery()
    }

    private fun stopNsdRegistration() {
        val listener = registrationListener ?: return
        registrationListener = null
        runCatching { nsdManager.unregisterService(listener) }
    }

    private fun scheduleNsdRecovery(reRegister: Boolean = false) {
        if (reRegister) nsdReregisterRequested.set(true)
        NetworkLogStore.w("Scheduling NSD recovery: reRegister=$reRegister")
        if (!scope.isActive || !nsdRecoveryScheduled.compareAndSet(false, true)) return

        scope.launch {
            initialSubnetScanCompleted.await()
            delay(1800L)
            val shouldReregister = nsdReregisterRequested.getAndSet(false)
            NetworkLogStore.i("Running NSD recovery: fullReRegistration=$shouldReregister")
            if (shouldReregister) {
                stopServiceDiscovery()
                stopNsdRegistration()
                resolutionGeneration.incrementAndGet()
                serviceResolutionQueue.clear()
                queuedServiceNames.clear()
                resolutionAttempts.clear()
                knownServiceInfos.clear()
                serviceGenerations.clear()
                resolvingService.set(false)
                delay(700L)
            } else {
                restartServiceDiscovery()
            }

            nsdRecoveryScheduled.set(false)
            if (shouldReregister) startNsd()

            // Preserve a full re-registration request that arrived while the
            // previous recovery was already running.
            if (nsdReregisterRequested.get()) scheduleNsdRecovery(reRegister = true)
        }
    }

    private fun startDiscoveryRefreshWatchdog() {
        if (discoveryRefreshJob?.isActive == true) return
        discoveryRefreshJob = scope.launch {
            while (isActive) {
                delay(NSD_DISCOVERY_REFRESH_MS)
                // Periodically renew the browse operation in case the platform's
                // mDNS discovery callback silently stops delivering results.
                restartServiceDiscovery()
            }
        }
    }

    private fun closePeerConnectionsForNetworkChange() {
        NetworkLogStore.w("Closing peer connections for LAN change: endpoints=${endpoints.size}, sockets=${sockets.size}, connected=${PeerNetworkState.peers.size}")
        resolutionGeneration.incrementAndGet()
        serviceResolutionQueue.clear()
        queuedServiceNames.clear()
        resolutionAttempts.clear()
        resolvingService.set(false)
        endpoints.clear()
        knownServiceInfos.clear()
        serviceGenerations.clear()
        sessionRegistry.invalidateAll()
        PeerNetworkState.clearLiveConnections()
        connectionJobs.values.forEach { it.cancel() }
        connectionJobs.clear()
        sockets.values.forEach { it.cancel() }
        sockets.clear()
        inboundSessionClosers.values.toList().forEach { closeSession ->
            scope.launch {
                try {
                    closeSession()
                } catch (_: Exception) {
                    // The socket may already be closing.
                }
            }
        }
    }

    private fun startNetworkMonitor() {
        if (networkCallback != null) return

        val manager = getSystemService(ConnectivityManager::class.java)

        fun isLanNetwork(network: Network): Boolean {
            val capabilities = manager.getNetworkCapabilities(network) ?: return false
            return capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ||
                capabilities.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)
        }

        fun addressesFor(network: Network): String =
            manager.getLinkProperties(network)
                ?.linkAddresses
                ?.joinToString("|") { it.toString() }
                .orEmpty()

        // Seed the map before registering so the initial callbacks do not look
        // like network changes and tear down an otherwise healthy connection.
        manager.allNetworks.filter(::isLanNetwork).forEach { network ->
            observedLanNetworks[network] = addressesFor(network)
        }

        val request = NetworkRequest.Builder()
            // Do not require INTERNET: local-only Wi-Fi/hotspot networks are valid.
            .clearCapabilities()
            .addTransportType(android.net.NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)
            .build()

        fun refreshAfterLanChange(reason: String) {
            NetworkLogStore.i("LAN network changed: $reason")
            if (httpServer != null) {
                closePeerConnectionsForNetworkChange()
                scheduleNsdRecovery(reRegister = true)
            }
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val previous = observedLanNetworks.put(network, addressesFor(network))
                NetworkLogStore.i("LAN network available: $network")
                if (previous == null) refreshAfterLanChange("available $network")
            }

            override fun onLost(network: Network) {
                val previous = observedLanNetworks.remove(network)
                NetworkLogStore.w("LAN network lost: $network")
                if (previous != null) refreshAfterLanChange("lost $network")
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                val nextAddresses = linkProperties.linkAddresses.joinToString("|") { it.toString() }
                val previous = observedLanNetworks.put(network, nextAddresses)
                if (previous != null && previous != nextAddresses) {
                    refreshAfterLanChange("address changed on $network")
                }
            }
        }

        runCatching {
            manager.registerNetworkCallback(request, callback)
            networkCallback = callback
        }.onFailure { error ->
            NetworkLogStore.e("Could not monitor Wi-Fi/Ethernet networks: ${error.message}", error)
        }
    }

    private fun retryServiceResolution(
        service: NsdServiceInfo,
        generation: Long,
        serviceGeneration: Long
    ) {
        if (generation != resolutionGeneration.get() ||
            serviceGenerations[service.serviceName] != serviceGeneration
        ) return
        val attempts = resolutionAttempts.merge(service.serviceName, 1) { previous, oneMore ->
            previous + oneMore
        } ?: 1
        NetworkLogStore.w("mDNS resolution retry $attempts for ${service.serviceName}")

        if (attempts > 2) {
            NetworkLogStore.e("mDNS resolution exhausted retries for ${service.serviceName}; scheduling discovery recovery")
            resolutionAttempts.remove(service.serviceName)
            scheduleNsdRecovery()
            return
        }

        scope.launch {
            delay(1200L * attempts)
            if (!isActive || generation != resolutionGeneration.get() ||
                serviceGenerations[service.serviceName] != serviceGeneration
            ) return@launch
            if (queuedServiceNames.add(service.serviceName)) {
                serviceResolutionQueue.add(service)
                resolveNextService()
            }
        }
    }

    private fun rememberDiscoveredPeer(
        id: String,
        name: String,
        platform: String,
        host: String,
        port: Int,
        serviceName: String?,
        network: Network?,
        source: String,
        localAddress: Inet4Address? = null
    ) {
        if (id.isBlank() || id == deviceId || host.isBlank() || port !in 1..65535) {
            NetworkLogStore.w("Ignored invalid discovered endpoint: id=$id, host=$host, port=$port, source=$source")
            return
        }

        val existing = endpoints[id]
        if (existing?.transport == "qr" && connectionJobs[id]?.isActive == true) return

        val now = System.currentTimeMillis()
        val matchingSubnet = if (network == null) {
            LocalNetworkScanner.subnetForPeer(
                getSystemService(ConnectivityManager::class.java), host
            )
        } else null
        val endpoint = PeerEndpoint(
            id = id,
            name = name.ifBlank { "SciNET device" }.take(80),
            platform = platform.ifBlank { "unknown" }.take(24),
            host = host,
            port = port,
            serviceName = serviceName,
            resolvedAt = now,
            network = network ?: matchingSubnet?.network,
            localAddress = localAddress ?: matchingSubnet?.localAddress
        )
        endpoints[id] = endpoint
        sessionRegistry.markDiscovered(id)
        PeerNetworkState.knownPeers[id] = JSONObject()
            .put("id", id)
            .put("name", endpoint.name)
            .put("platform", endpoint.platform)
            .put("host", host)
            .put("port", port)
            .put("connected", PeerNetworkState.peers[id]?.optBoolean("connected") == true)
            .put("updatedAt", now)

        NetworkLogStore.i("Discovered ${endpoint.name} ($id) at $host:$port via $source; network=${endpoint.network ?: "interface-bound=${endpoint.localAddress}"}; service=${endpoint.serviceName}")
        startPeerConnection(endpoint)
    }

    /**
     * Bounded private-subnet probes are the primary discovery path. mDNS is started
     * separately after the first complete scan as a secondary discovery path.
     */
    private fun startPrimarySubnetDiscovery() {
        if (subnetDiscoveryJob?.isActive == true) return
        NetworkLogStore.i("Starting primary subnet discovery immediately")
        subnetDiscoveryJob = scope.launch {
            while (isActive) {
                scanLocalSubnets()
                delay(10_000L)
            }
        }
    }

    private suspend fun scanLocalSubnets() {
        if (!subnetDiscoveryRunning.compareAndSet(false, true)) return
        try {
            val connectivity = getSystemService(ConnectivityManager::class.java)
            val subnets = LocalNetworkScanner.discoverSubnets(connectivity)
            if (subnets.isEmpty()) {
                NetworkLogStore.d("Primary subnet scan skipped: no bounded private Wi-Fi/Ethernet subnet found")
                return
            }

            NetworkLogStore.d("Primary subnet discovery scanning ${subnets.size} private subnet(s)")
            for (subnet in subnets) {
                val client = httpClient.newBuilder()
                    .connectTimeout(700, TimeUnit.MILLISECONDS)
                    .readTimeout(700, TimeUnit.MILLISECONDS)
                    .callTimeout(1500, TimeUnit.MILLISECONDS)
                    .apply {
                        if (subnet.network != null) {
                            socketFactory(subnet.network.socketFactory)
                        } else {
                            socketFactory(LocalAddressSocketFactory(subnet.localAddress))
                        }
                    }
                    .build()
                val limiter = Semaphore(32)
                val hosts = subnet.peerAddresses().toList()
                val foundPeers = java.util.concurrent.atomic.AtomicInteger(0)
                NetworkLogStore.i("Primary subnet scan: interface=${subnet.source}, local=${subnet.localAddress.hostAddress}/${subnet.prefixLength}, candidates=${hosts.size}, network=${subnet.network ?: "interface-bound"}")
                coroutineScope {
                    hosts.map { address ->
                        async {
                            limiter.withPermit {
                                val host = address.hostAddress ?: return@withPermit
                                val request = Request.Builder()
                                    .url("http://$host:$PEER_PORT/api/peer/info")
                                    .get()
                                    .build()
                                val info = runCatching {
                                    client.newCall(request).execute().use { response ->
                                        if (!response.isSuccessful) null
                                        else response.body?.string()?.let(::JSONObject)
                                    }
                                }.getOrNull() ?: return@withPermit

                                val peerId = info.optString("deviceId")
                                val port = info.optInt("port", PEER_PORT)
                                if (peerId.isBlank() || peerId == deviceId ||
                                    info.optInt("protocolVersion", -1) != PEER_PROTOCOL_VERSION ||
                                    port !in 1..65535
                                ) {
                                    NetworkLogStore.w("Rejected peer-info response at $host: id=$peerId, protocol=${info.optInt("protocolVersion", -1)}, port=$port")
                                    return@withPermit
                                }
                                foundPeers.incrementAndGet()

                                rememberDiscoveredPeer(
                                    id = peerId,
                                    name = info.optString("deviceName"),
                                    platform = info.optString("platform", "android"),
                                    host = host,
                                    port = port,
                                    serviceName = null,
                                    network = subnet.network,
                                    source = "subnet scan",
                                    localAddress = subnet.localAddress
                                )
                            }
                        }
                    }.awaitAll()
                }
                NetworkLogStore.i("Primary subnet scan complete for ${subnet.localAddress.hostAddress}/${subnet.prefixLength}: ${hosts.size} addresses checked, ${foundPeers.get()} SciNET peer(s) found")
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            NetworkLogStore.e("Primary subnet scan failed: ${error.message}", error)
        } finally {
            subnetDiscoveryRunning.set(false)
            if (!initialSubnetScanCompleted.isCompleted) {
                NetworkLogStore.i("Initial primary subnet scan finished; secondary mDNS may now start")
                initialSubnetScanCompleted.complete(Unit)
            }
        }
    }

    private fun resolveNextService() {
        if (!resolvingService.compareAndSet(false, true)) return
        val service = serviceResolutionQueue.poll()
        if (service == null) {
            resolvingService.set(false)
            return
        }

        val generation = resolutionGeneration.get()
        val serviceGeneration = serviceGenerations[service.serviceName]
        if (serviceGeneration == null) {
            queuedServiceNames.remove(service.serviceName)
            resolvingService.set(false)
            scope.launch { resolveNextService() }
            return
        }

        NetworkLogStore.d("Resolving mDNS service ${service.serviceName}, generation=$serviceGeneration")
        val finished = AtomicBoolean(false)
        val legacyStarted = AtomicBoolean(false)
        var modernListener: NsdManager.ServiceInfoCallback? = null
        lateinit var timeoutJob: kotlinx.coroutines.Job

        fun finishResolution(retry: Boolean) {
            if (!finished.compareAndSet(false, true)) return
            timeoutJob.cancel()

            modernListener?.let { listener ->
                modernListener = null
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    runCatching { nsdManager.unregisterServiceInfoCallback(listener) }
                }
            }

            if (generation != resolutionGeneration.get()) return
            if (serviceGenerations[service.serviceName] == serviceGeneration) {
                queuedServiceNames.remove(service.serviceName)
            }
            resolvingService.set(false)
            if (retry && serviceGenerations[service.serviceName] == serviceGeneration) {
                retryServiceResolution(service, generation, serviceGeneration)
            }
            resolveNextService()
        }

        fun handleResolvedInfo(info: NsdServiceInfo) {
            if (finished.get() || generation != resolutionGeneration.get()) return
            if (serviceGenerations[service.serviceName] != serviceGeneration) {
                finishResolution(retry = false)
                return
            }

            var retry = false
            try {
                val id = info.attributes["id"]?.toString(Charsets.UTF_8).orEmpty()
                val version = info.attributes["protocol"]?.toString(Charsets.UTF_8)?.toIntOrNull()
                if (id.isBlank() || id == deviceId || version != PEER_PROTOCOL_VERSION ||
                    info.port !in 1..65535
                ) {
                    resolutionAttempts.remove(service.serviceName)
                    return
                }

                // Prefer the complete address list. Some OEM NSD implementations still
                // populate only the legacy host field, so retain it as a fallback.
                val addresses = buildList {
                    if (supportsLiveNsdResolution()) {
                        addAll(info.hostAddresses)
                    }
                    info.host?.let(::add)
                }.distinct()
                val host = addresses
                    .filterIsInstance<Inet4Address>()
                    .firstOrNull { it.isSiteLocalAddress && !it.isLoopbackAddress }
                    ?.hostAddress
                    .orEmpty()
                if (host.isBlank()) {
                    NetworkLogStore.w("mDNS resolved ${service.serviceName} without a private IPv4 address")
                    retry = true
                    return
                }

                val peerNetwork = if (supportsNetworkScopedNsd()) {
                    info.network
                } else {
                    null
                }
                rememberDiscoveredPeer(
                    id = id,
                    name = info.attributes["name"]?.toString(Charsets.UTF_8).orEmpty()
                        .ifBlank { info.serviceName },
                    platform = info.attributes["platform"]?.toString(Charsets.UTF_8).orEmpty()
                        .ifBlank { "unknown" },
                    host = host,
                    port = info.port,
                    serviceName = service.serviceName,
                    network = peerNetwork,
                    source = "mDNS",
                    localAddress = if (peerNetwork == null) {
                        LocalNetworkScanner.localAddressForPeer(
                            getSystemService(ConnectivityManager::class.java), host
                        )
                    } else null
                )
                resolutionAttempts.remove(service.serviceName)
            } finally {
                finishResolution(retry = retry)
            }
        }

        val legacyListener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                NetworkLogStore.w("Legacy mDNS resolution failed for ${service.serviceName}: $errorCode")
                finishResolution(retry = true)
            }

            override fun onServiceResolved(info: NsdServiceInfo) {
                handleResolvedInfo(info)
            }
        }

        fun startLegacyResolution() {
            if (finished.get() || !legacyStarted.compareAndSet(false, true)) return
            try {
                nsdManager.resolveService(service, legacyListener)
            } catch (error: Exception) {
                NetworkLogStore.w("Could not start legacy mDNS resolution for ${service.serviceName}: ${error.message}", error)
                finishResolution(retry = true)
            }
        }

        timeoutJob = scope.launch {
            delay(NSD_RESOLUTION_TIMEOUT_MS)
            finishResolution(retry = true)
        }

        try {
            if (supportsLiveNsdResolution()) {
                val listener = object : NsdManager.ServiceInfoCallback {
                    override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                        handleResolvedInfo(serviceInfo)
                    }

                    override fun onServiceLost() {
                        NetworkLogStore.w("mDNS service was lost while resolving ${service.serviceName}")
                        finishResolution(retry = true)
                    }

                    override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                        NetworkLogStore.w("Service-info callback failed for ${service.serviceName}: $errorCode; using compatibility resolver")
                        modernListener = null
                        startLegacyResolution()
                    }

                    override fun onServiceInfoCallbackUnregistered() {
                        if (!finished.get() && !legacyStarted.get()) finishResolution(retry = true)
                    }
                }
                modernListener = listener
                nsdManager.registerServiceInfoCallback(
                    service,
                    Executor { command -> scope.launch { command.run() } },
                    listener
                )
            } else {
                startLegacyResolution()
            }
        } catch (error: Exception) {
            NetworkLogStore.w("Could not register live service info for ${service.serviceName}: ${error.message}; using compatibility resolver", error)
            val listener = modernListener
            modernListener = null
            if (listener != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                runCatching { nsdManager.unregisterServiceInfoCallback(listener) }
            }
            startLegacyResolution()
        }
    }

    @Synchronized
    private fun startPeerConnection(peer: PeerEndpoint) {
        // A LAN peer initiates as soon as this device discovers it. The
        // deterministic peer-ID rule is used only if both devices start dialing
        // before either inbound handshake can establish the connection.
        // QR pairing continues to initiate from the device scanning the code.
        if (PeerNetworkState.peers[peer.id]?.optBoolean("connected") == true) {
            NetworkLogStore.d("Not dialing ${peer.id}: peer is already connected")
            return
        }
        if (connectionJobs[peer.id]?.isActive == true) {
            NetworkLogStore.d("Not dialing ${peer.id}: an outbound connection job is already active")
            return
        }
        val session = if (peer.transport == "qr") {
            sessionRegistry.takeOver(peer.id, PeerSessionRegistry.Direction.OUTBOUND)
        } else {
            sessionRegistry.claim(peer.id, PeerSessionRegistry.Direction.OUTBOUND)
        } ?: run {
            NetworkLogStore.d("Not dialing ${peer.id}: session registry denied a new outbound session")
            return
        }
        NetworkLogStore.i("Starting ${peer.transport} outbound connection to ${peer.name} (${peer.id}) at ${peer.host}:${peer.port}; local=$deviceId, network=${peer.network ?: "interface-bound=${peer.localAddress}"}, service=${peer.serviceName}")

        lateinit var connectionJob: kotlinx.coroutines.Job
        connectionJob = scope.launch(start = CoroutineStart.LAZY) {
            try {
                var firstDial = true
                while (isActive) {
                // The first QR dial must keep its invitation token and requested
                // network even if mDNS resolves the same device at the same time.
                val currentPeer = if (firstDial && peer.transport == "qr") {
                    peer
                } else {
                    endpoints[peer.id] ?: break
                }
                firstDial = false
                val opened = CompletableDeferred<Boolean>()
                val closed = CompletableDeferred<Unit>()
                val audioQueue = Channel<ByteArray>(Channel.UNLIMITED)
                var audioWriterJob: kotlinx.coroutines.Job? = null
                var connectionRecord: JSONObject? = null
                var registeredMessageSender: ((String) -> Boolean)? = null
                var registeredBinarySender: ((ByteArray) -> Boolean)? = null
                val lastHeartbeatAckAt = AtomicLong(System.currentTimeMillis())

                fun clearConnectionState() {
                    audioQueue.close()
                    audioWriterJob?.cancel()
                    PeerNetworkState.unregisterMessageSender(
                        peer.id, registeredMessageSender, registeredBinarySender
                    )
                    val record = connectionRecord
                    val removed = record?.let { PeerNetworkState.peers.remove(peer.id, it) } ?: false
                    if (removed) {
                        PeerNetworkState.setPeerNetwork(peer.id, null)
                        RadioManager.onPeerDisconnected(peer.id)
                        PeerNetworkState.knownPeers[peer.id]
                            ?.put("connected", false)
                            ?.put("updatedAt", System.currentTimeMillis())
                    }
                }

                val request = Request.Builder()
                    .url("ws://" + currentPeer.host + ":" + currentPeer.port + "/ws/peer")
                    .header("User-Agent", "SciNET Android Mesh/1")
                    .build()

                val transportClient = when {
                    currentPeer.network != null -> httpClient.newBuilder()
                        .socketFactory(currentPeer.network.socketFactory)
                        .build()
                    currentPeer.localAddress != null -> httpClient.newBuilder()
                        .socketFactory(LocalAddressSocketFactory(currentPeer.localAddress))
                        .build()
                    else -> httpClient
                }
                val socket = transportClient.newWebSocket(request, object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        NetworkLogStore.i("WebSocket opened to ${peer.id} at ${currentPeer.host}:${currentPeer.port}; HTTP=${response.code}; sending peer hello")
                        if (!sessionRegistry.isCurrent(session)) {
                            NetworkLogStore.w("WebSocket to ${peer.id} opened after its session token became stale; cancelling")
                            opened.complete(false)
                            webSocket.cancel()
                            return
                        }
                        webSocket.send(
                            JSONObject()
                                .put("type", "hello")
                                .put("protocolVersion", PEER_PROTOCOL_VERSION)
                                .put("deviceId", deviceId)
                                .put("deviceName", deviceName)
                                .put("platform", "android")
                                .put("port", PEER_PORT)
                                .put("transport", currentPeer.transport)
                                .put("pairingSession", currentPeer.pairingSession)
                                .put("capabilities", org.json.JSONArray(listOf("mesh-v2", "topology-v1", "file-transfer-v1", "text-v1", RADIO_CAPABILITY_LEGACY, RADIO_CAPABILITY_HIGH_QUALITY)))
                                .put("topology", PeerNetworkState.topology())
                                .toString()
                        )
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        if (!sessionRegistry.isCurrent(session)) {
                            opened.complete(false)
                            webSocket.cancel()
                            return
                        }
                        val message = runCatching { JSONObject(text) }.getOrNull() ?: return
                        val messageType = message.optString("type")
                        if (!opened.isCompleted &&
                            (messageType != "welcome" ||
                                message.optString("deviceId") != peer.id ||
                                message.optInt("protocolVersion", -1) != PEER_PROTOCOL_VERSION)
                        ) {
                            NetworkLogStore.e("Invalid first response from ${peer.id}: type=$messageType, responseId=${message.optString("deviceId")}, responseProtocol=${message.optInt("protocolVersion", -1)}")
                            opened.complete(false)
                            webSocket.close(1008, "Expected matching peer welcome")
                            return
                        }
                        if (opened.isCompleted && messageType == "welcome") {
                            webSocket.close(1008, "Duplicate peer welcome")
                            return
                        }
                        PeerNetworkState.mergeTopology(message.optJSONObject("topology"))
                        when (message.optString("type")) {
                            "mesh_activity" -> PeerNetworkState.relayMeshActivity(peer.id, message)
                            "radio_link_state" -> PeerNetworkState.relayRadioLinkState(peer.id, message)
                            "device_name" -> PeerNetworkState.relayDeviceName(peer.id, message)
                            "radio_control" -> RadioManager.handleControl(peer.id, message)
                            else -> FileTransferManager.handleSignal(applicationContext, peer.id, message)
                        }
                        when (message.optString("type")) {
                            "welcome" -> {
                                if (message.optString("deviceId") != peer.id ||
                                    message.optInt("protocolVersion", -1) != PEER_PROTOCOL_VERSION
                                ) {
                                    NetworkLogStore.e("Peer welcome identity/protocol mismatch for expected=${peer.id}, actual=${message.optString("deviceId")}, protocol=${message.optInt("protocolVersion", -1)}")
                                    webSocket.close(1008, "Peer identity or protocol mismatch")
                                    return
                                }
                                val peerCapabilities = message.optJSONArray("capabilities") ?: org.json.JSONArray()
                                val peerSupportsHighQualityRadio = (0 until peerCapabilities.length()).any {
                                    peerCapabilities.optString(it) == RADIO_CAPABILITY_HIGH_QUALITY
                                }
                                val peerSupportsRadio = peerSupportsHighQualityRadio ||
                                    (0 until peerCapabilities.length()).any {
                                        peerCapabilities.optString(it) == RADIO_CAPABILITY_LEGACY
                                    }
                                val record = JSONObject()
                                    .put("id", peer.id)
                                    .put("radioCapable", peerSupportsRadio)
                                    .put("radioHighQuality", peerSupportsHighQualityRadio)
                                    .put("name", message.optString("deviceName", currentPeer.name))
                                    .put("platform", message.optString("platform", currentPeer.platform))
                                    .put("host", currentPeer.host)
                                    .put("port", currentPeer.port)
                                    .put("connected", true)
                                    .put("lastSeen", System.currentTimeMillis())
                                    .put("latencyMs", -1L)
                                connectionRecord = record
                                lastHeartbeatAckAt.set(System.currentTimeMillis())
                                if (!sessionRegistry.markConnected(session)) {
                                    NetworkLogStore.w("Outbound handshake to ${peer.id} completed but session ownership changed; cancelling")
                                    webSocket.cancel()
                                    opened.complete(false)
                                    return
                                }
                                PeerNetworkState.peers[peer.id] = record
                                NetworkLogStore.i("Outbound peer connected: ${message.optString("deviceName", currentPeer.name)} (${peer.id}) at ${currentPeer.host}:${currentPeer.port}; transport=${currentPeer.transport}, radio=$peerSupportsRadio, highQualityRadio=$peerSupportsHighQualityRadio")
                                PeerNetworkState.setPeerNetwork(peer.id, currentPeer.network)
                                PeerNetworkState.knownPeers[peer.id] =
                                    JSONObject(record.toString()).put("updatedAt", System.currentTimeMillis())
                                PeerNetworkState.mergeTopology(message.optJSONObject("topology"))

                                val messageSender: (String) -> Boolean = { payload ->
                                    webSocket.send(payload)
                                }
                                registeredMessageSender = messageSender
                                PeerNetworkState.registerMessageSender(peer.id, messageSender)
                                if (peerSupportsRadio) {
                                    val binarySender: (ByteArray) -> Boolean = { payload ->
                                        audioQueue.trySend(payload.copyOf()).isSuccess
                                    }
                                    registeredBinarySender = binarySender
                                    PeerNetworkState.registerBinarySender(peer.id, binarySender)
                                    audioWriterJob = scope.launch {
                                        for (audioFrame in audioQueue) {
                                            if (!webSocket.send(ByteString.of(*audioFrame))) {
                                                webSocket.cancel()
                                                break
                                            }
                                        }
                                    }
                                }
                                opened.complete(true)
                            }
                            "heartbeat" -> webSocket.send(
                                JSONObject()
                                    .put("type", "heartbeat_ack")
                                    .put("deviceId", deviceId)
                                    .put("sentAt", message.optLong("sentAt"))
                                    .put("topology", PeerNetworkState.topology())
                                    .toString()
                            )
                            "heartbeat_ack" -> {
                                val now = System.currentTimeMillis()
                                lastHeartbeatAckAt.set(now)
                                val sentAt = message.optLong("sentAt", 0L)
                                val peerRecord = PeerNetworkState.peers[peer.id]
                                peerRecord?.put("lastSeen", now)
                                if (sentAt > 0L) {
                                    val latency = (now - sentAt).coerceAtLeast(0L)
                                    peerRecord?.put("latencyMs", latency)
                                    PeerNetworkState.knownPeers[peer.id]?.put("latencyMs", latency)
                                }
                                PeerNetworkState.knownPeers[peer.id]?.put("updatedAt", now)
                            }
                        }
                    }

                    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                        if (!sessionRegistry.isCurrent(session) || !opened.isCompleted) {
                            opened.complete(false)
                            webSocket.cancel()
                            return
                        }
                        RadioManager.handleIncomingAudio(peer.id, bytes.toByteArray())
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        NetworkLogStore.w("WebSocket closed by peer ${peer.id} at ${currentPeer.host}: code=$code, reason=$reason")
                        opened.complete(false)
                        closed.complete(Unit)
                        clearConnectionState()
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        NetworkLogStore.e("WebSocket to ${peer.id} at ${currentPeer.host} failed: ${t.message}; HTTP=${response?.code}", t)
                        opened.complete(false)
                        closed.complete(Unit)
                        clearConnectionState()
                    }
                })
                sockets[peer.id] = socket

                try {
                    val connected = withTimeoutOrNull(8.seconds) { opened.await() } ?: false
                    if (!connected) {
                        NetworkLogStore.w("Outbound handshake to ${peer.id} at ${currentPeer.host}:${currentPeer.port} did not complete within 8 seconds")
                        socket.cancel()
                    } else {
                        while (isActive && !closed.isCompleted &&
                            (endpoints.containsKey(peer.id) ||
                                PeerNetworkState.peers[peer.id]?.optBoolean("connected") == true)
                        ) {
                            delay(5.seconds)
                            if (System.currentTimeMillis() - lastHeartbeatAckAt.get() > PEER_HEARTBEAT_TIMEOUT_MS) {
                                NetworkLogStore.w("Outbound peer ${peer.id} heartbeat timed out; last acknowledgement was ${System.currentTimeMillis() - lastHeartbeatAckAt.get()}ms ago")
                                socket.cancel()
                                break
                            }
                            if (!socket.send(
                                    JSONObject()
                                        .put("type", "heartbeat")
                                        .put("sentAt", System.currentTimeMillis())
                                        .put("topology", PeerNetworkState.topology())
                                        .toString()
                                )
                            ) {
                                NetworkLogStore.e("Could not send heartbeat to peer ${peer.id}; closing socket")
                                break
                            }
                        }
                    }
                } finally {
                    // A cancelled handshake must not leave a socket, sender, or
                    // queued audio frame attached to the next connection attempt.
                    sockets.remove(peer.id, socket)
                    socket.cancel()
                    clearConnectionState()
                }
                val retryDelay = sessionRegistry.markBackoff(session)
                if (retryDelay > 0L && isActive && endpoints.containsKey(peer.id)) {
                    NetworkLogStore.w("Connection attempt to ${peer.id} failed; retrying in ${retryDelay}ms")
                    delay(retryDelay)
                } else {
                    break
                }
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                NetworkLogStore.e("Connection job for ${peer.id} failed: ${error.message}", error)
                val retryDelay = sessionRegistry.markBackoff(session)
                if (retryDelay > 0L && isActive && endpoints.containsKey(peer.id)) {
                    NetworkLogStore.w("Connection job for ${peer.id} will retry in ${retryDelay}ms")
                    delay(retryDelay)
                }
            } finally {
                // Also runs when network changes cancel a dial while it is waiting
                // for a handshake, preventing dead jobs from occupying the peer slot.
                sessionRegistry.release(session)
                connectionJobs.remove(peer.id, connectionJob)
                if (isActive) {
                    endpoints[peer.id]?.let { latest -> startPeerConnection(latest) }
                }
            }
        }
        connectionJobs[peer.id] = connectionJob
        connectionJob.start()
    }

    private fun isPrivateLanAddress(host: String): Boolean {
        val address = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return false
        return address.isSiteLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress
    }

    private fun acquireMulticastLock() {
        runCatching {
            multicastLock = getSystemService(WifiManager::class.java)
                .createMulticastLock("SciNETMeshDiscovery")
                .apply {
                    setReferenceCounted(false)
                    acquire()
                }
        }.onSuccess {
            NetworkLogStore.i("Wi-Fi multicast lock acquired for mDNS discovery")
        }.onFailure {
            NetworkLogStore.w("Could not acquire Wi-Fi multicast lock: ${it.message}", it)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                PEER_CHANNEL_ID,
                "SciNET mesh network",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps this SciNET node discoverable on the local network."
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(message: String): Notification {
        val stopIntent = Intent(this, PeerNetworkService::class.java)
            .setAction(ACTION_STOP_PEER_SERVICE)
        val stopPendingIntent = PendingIntent.getService(
            this,
            PEER_NOTIFICATION_ID,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return Notification.Builder(this, PEER_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle("SciNET mesh node")
            .setContentText(message)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Stop",
                stopPendingIntent
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java)
            .notify(PEER_NOTIFICATION_ID, buildNotification(message))
    }

    override fun onDestroy() {
        subnetDiscoveryJob?.cancel()
        discoveryRefreshJob?.cancel()
        peerReconciliationJob?.cancel()
        serverRetryJob?.cancel()
        networkCallback?.let { callback ->
            runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(callback) }
        }
        networkCallback = null
        observedLanNetworks.clear()
        stopServiceDiscovery()
        stopNsdRegistration()
        resolutionGeneration.incrementAndGet()
        serviceResolutionQueue.clear()
        queuedServiceNames.clear()
        resolutionAttempts.clear()
        knownServiceInfos.clear()
        serviceGenerations.clear()
        resolvingService.set(false)
        qrPairingController?.stop()
        qrPairingController = null
        activePairingSessions.clear()
        RadioManager.onNetworkServiceDestroyed()
        sessionRegistry.invalidateAll()
        PeerNetworkState.clearLiveConnections()
        endpoints.clear()
        sockets.values.forEach { it.close(1001, "SciNET node stopped") }
        sockets.clear()
        connectionJobs.values.forEach { it.cancel() }
        runCatching { httpServer?.stop(250, 1000) }
        inboundSessionClosers.clear()
        multicastLock?.let { lock -> if (lock.isHeld) lock.release() }
        scope.cancel()
        httpClient.dispatcher.executorService.shutdown()
        super.onDestroy()
    }
}
