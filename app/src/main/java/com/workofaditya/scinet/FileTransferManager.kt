package com.workofaditya.scinet

import android.content.ContentValues
import android.app.PendingIntent
import android.content.Intent
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

internal data class TransferUiItem(
    val id: String,
    val peerId: String,
    val peerName: String,
    val fileName: String,
    val totalBytes: Long,
    val transferredBytes: Long,
    val direction: String,
    val status: String,
    val openUri: Uri?,
    val mimeType: String,
    val isChatMessage: Boolean,
    val messageKind: String,
    val isDrop: Boolean = false,
    val isFolderPreparation: Boolean = false
)

internal data class MessagePulse(
    val fromPeerId: String,
    val toPeerId: String,
    val createdAt: Long
)

internal data class MeshTransferActivity(
    val transferId: String,
    val fromPeerId: String,
    val toPeerId: String,
    val fileName: String,
    val updatedAt: Long
)

internal data class ChunkWriteResult(
    val accepted: Boolean,
    val nextOffset: Long,
    val complete: Boolean,
    val error: String? = null
)

private class TransferRecord(
    val id: String,
    val peerId: String,
    val peerName: String,
    val fileName: String,
    @Volatile var totalBytes: Long,
    val direction: String,
    val mimeType: String,
    val sourceUri: Uri? = null,
    @Volatile var savedUri: Uri? = null,
    @Volatile var completedAt: Long = 0L,
    @Volatile var transferredBytes: Long = 0L,
    @Volatile var status: String,
    val isChatMessage: Boolean = false,
    val messageKind: String = "file",
    val isDrop: Boolean = false,
    val isFolderPreparation: Boolean = false
) {
    fun snapshot() = TransferUiItem(
        id, peerId, peerName, fileName, totalBytes,
        transferredBytes.coerceIn(0L, totalBytes),
        direction, status,
        if (isDrop) null else if (direction == "outgoing") sourceUri else savedUri,
        mimeType,
        isChatMessage,
        messageKind,
        isDrop,
        isFolderPreparation
    )
}

/**
 * File payloads use raw HTTP binary chunks. WebSockets carry only small transfer-control
 * messages, so file contents are never Base64-encoded or mixed into mesh heartbeats.
 */
internal object FileTransferManager {
    private const val CHUNK_SIZE = 1024 * 1024
    private const val MAX_CHUNK_SIZE = 2 * 1024 * 1024
    private const val MAX_FILE_SIZE = 50L * 1024L * 1024L * 1024L
    private const val TRANSFER_DIRECTORY = "scinet-transfers"

    private val records = ConcurrentHashMap<String, TransferRecord>()
    private val pulses = CopyOnWriteArrayList<MessagePulse>()
    private val meshTransfers = ConcurrentHashMap<String, MeshTransferActivity>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(0, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun items(): List<TransferUiItem> {
        val now = System.currentTimeMillis()
        records.entries.removeIf { entry ->
            val record = entry.value
            record.status == "completed" &&
                !record.isDrop &&
                record.completedAt > 0L &&
                now - record.completedAt >= 3_000L
        }
        return records.values
            .map { synchronized(it) { it.snapshot() } }
            .sortedWith(compareBy<TransferUiItem> { if (it.isFolderPreparation) 1 else 0 }.thenBy { it.id })
    }

    fun registerDrop(
        transferId: String,
        fileName: String,
        totalBytes: Long,
        mimeType: String,
        sourceUri: Uri
    ) {
        records[transferId] = TransferRecord(
            id = transferId,
            peerId = "browser",
            peerName = "Browser download",
            fileName = fileName,
            totalBytes = totalBytes,
            direction = "outgoing",
            mimeType = mimeType,
            sourceUri = sourceUri,
            status = "offering",
            isDrop = true
        )
    }

    fun startDrop(transferId: String) {
        val record = records[transferId] ?: return
        if (record.isDrop && record.status == "offering") {
            record.status = "transferring"
        }
    }

    fun pauseDrop(transferId: String) {
        val record = records[transferId] ?: return
        if (!record.isDrop) return
        synchronized(record) {
            if (record.status == "transferring") record.status = "offering"
        }
    }

    fun updateDropProgress(transferId: String, position: Long, completed: Boolean) {
        val record = records[transferId] ?: return
        if (!record.isDrop) return
        synchronized(record) {
            if (record.status in setOf("cancelled", "failed")) return
            record.transferredBytes = maxOf(
                record.transferredBytes,
                position.coerceIn(0L, record.totalBytes)
            )
            if (completed && record.transferredBytes >= record.totalBytes) {
                record.status = "completed"
                record.completedAt = System.currentTimeMillis()
            }
        }
    }

    fun removeDrop(transferId: String) {
        records[transferId]?.takeIf { it.isDrop }?.let { records.remove(transferId, it) }
    }

    fun beginFolderPreparation(peerId: String, peerName: String, folderName: String): String {
        val id = "archive-" + UUID.randomUUID().toString().replace("-", "")
        records[id] = TransferRecord(
            id = id,
            peerId = peerId,
            peerName = peerName,
            fileName = safeFileName("$folderName.zip"),
            totalBytes = 0L,
            direction = "outgoing",
            mimeType = "application/zip",
            status = "scanning",
            isFolderPreparation = true
        )
        return id
    }

    fun updateFolderPreparation(transferId: String, processedBytes: Long, totalBytes: Long) {
        val record = records[transferId] ?: return
        if (!record.isFolderPreparation) return
        synchronized(record) {
            if (record.status !in setOf("scanning", "preparing")) return
            val safeProcessed = processedBytes.coerceAtLeast(0L)
            record.totalBytes = maxOf(totalBytes.coerceAtLeast(0L), safeProcessed)
            record.transferredBytes = safeProcessed
            record.status = "preparing"
        }
    }

    fun finishFolderPreparation(transferId: String) {
        val record = records[transferId] ?: return
        if (record.isFolderPreparation) records.remove(transferId, record)
    }

    fun messagePulses(): List<MessagePulse> {
        val now = System.currentTimeMillis()
        pulses.removeIf { now - it.createdAt > 900L }
        return pulses.toList()
    }

    private fun addMessagePulse(fromPeerId: String, toPeerId: String) {
        pulses.add(MessagePulse(fromPeerId, toPeerId, System.currentTimeMillis()))
        while (pulses.size > 64) pulses.removeAt(0)
    }

    fun meshTransferActivities(): List<MeshTransferActivity> {
        val now = System.currentTimeMillis()
        meshTransfers.entries.removeIf { now - it.value.updatedAt > 300_000L }
        return meshTransfers.values.toList()
    }

    fun handleMeshActivity(message: JSONObject) {
        val from = message.optString("fromPeerId")
        val to = message.optString("toPeerId")
        if (from.isBlank() || to.isBlank() || from == to) return
        when (message.optString("activity")) {
            "message" -> addMessagePulse(from, to)
            "file_start" -> {
                val id = message.optString("transferId")
                if (id.isNotBlank()) {
                    meshTransfers[id] = MeshTransferActivity(
                        id, from, to, safeFileName(message.optString("fileName", "file")),
                        System.currentTimeMillis()
                    )
                }
            }
            "file_stop" -> meshTransfers.remove(message.optString("transferId"))
        }
    }

    private fun publishMeshActivity(
        activity: String, fromPeerId: String, toPeerId: String,
        transferId: String = "", fileName: String = ""
    ) {
        val event = JSONObject().put("activity", activity).put("fromPeerId", fromPeerId)
            .put("toPeerId", toPeerId).put("transferId", transferId).put("fileName", fileName)
        handleMeshActivity(event)
        PeerNetworkState.publishMeshActivity(event)
    }

    private fun publishFileActivity(record: TransferRecord, active: Boolean) {
        val from = if (record.direction == "outgoing") PeerNetworkState.localDeviceId else record.peerId
        val to = if (record.direction == "outgoing") record.peerId else PeerNetworkState.localDeviceId
        publishMeshActivity(if (active) "file_start" else "file_stop", from, to, record.id, record.fileName)
    }

    fun cancelActiveTransfers(context: Context) {
        records.values.toList().forEach { record ->
            val status = synchronized(record) { record.status }
            when {
                record.isDrop -> SciNETDropManager.endForTransfer(record.id)
                record.direction == "incoming" && status == "offered" ->
                    declineIncoming(context, record.id)
                status in setOf("offering", "transferring", "paused", "verifying") ->
                    control(context, record.id, "cancel")
            }
        }
    }

    fun beginOutgoingToAll(
        context: Context,
        uri: Uri,
        asChatMessage: Boolean = false,
        messageKind: String = "file"
    ): Int {
        if (RadioManager.radioModeEnabled) return 0
        val connectedPeers = PeerNetworkState.peers.entries
            .filter { it.key.isNotBlank() && it.value.optBoolean("connected", true) }
            .map { it.key to it.value.optString("name").ifBlank { "SciNET device" } }
            .distinctBy { it.first }

        val sentCount = connectedPeers.count { (peerId, peerName) ->
            beginOutgoing(
                context = context,
                peerId = peerId,
                peerName = peerName,
                uri = uri,
                asChatMessage = asChatMessage,
                messageKind = messageKind,
                broadcast = asChatMessage
            )
        }

        if (asChatMessage && sentCount > 0) {
            var fileName = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "file" } ?: "file"
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0) fileName = cursor.getString(nameIndex)?.ifBlank { fileName } ?: fileName
                }
            }
            ChatStore.addAttachment(
                context = context,
                transferId = "broadcast-" + UUID.randomUUID().toString().replace("-", ""),
                peerId = ChatStore.BROADCAST_CONVERSATION_ID,
                peerName = "All connected devices",
                outgoing = true,
                kind = messageKind,
                fileName = safeFileName(fileName),
                uri = uri.toString(),
                status = "sent to $sentCount devices"
            )
        }

        return sentCount
    }

    fun beginOutgoing(
        context: Context,
        peerId: String,
        peerName: String,
        uri: Uri,
        asChatMessage: Boolean = false,
        messageKind: String = "file",
        broadcast: Boolean = false
    ): Boolean {
        if (RadioManager.radioModeEnabled) return false
        val resolver = context.contentResolver
        var fileName = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "file" } ?: "file"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIndex >= 0) fileName = cursor.getString(nameIndex)?.ifBlank { fileName } ?: fileName
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                }
            }
        if (size < 0L) {
            runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { size = it.length } }
        }
        if (size < 0L || size > MAX_FILE_SIZE) return false

        val safeName = safeFileName(fileName)
        val extension = safeName.substringAfterLast('.', "").lowercase()
        val mime = resolver.getType(uri)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
            ?: "application/octet-stream"
        val id = UUID.randomUUID().toString().replace("-", "")
        val record = TransferRecord(
            id = id,
            peerId = peerId,
            peerName = peerName,
            fileName = safeName,
            totalBytes = size,
            direction = "outgoing",
            mimeType = mime,
            sourceUri = uri,
            status = "offering",
            isChatMessage = asChatMessage,
            messageKind = when (messageKind) { "voice" -> "voice"; "folder" -> "folder"; else -> "file" }
        )
        records[id] = record
        if (record.isChatMessage) {
            ChatStore.addAttachment(
                context, id, peerId, peerName, outgoing = true,
                kind = record.messageKind, fileName = safeName,
                uri = uri.toString(), status = "offering"
            )
        }

        val offered = send(
            peerId,
            JSONObject()
                .put("type", "file_offer")
                .put("transferId", id)
                .put("fileName", safeName)
                .put("totalBytes", size)
                .put("mimeType", mime)
                .put("chatMessage", record.isChatMessage)
                .put("messageKind", record.messageKind)
                .put("broadcast", broadcast)
        )
        if (!offered) {
            record.status = "failed"
            if (record.isChatMessage) ChatStore.updateAttachment(context, id, "failed")
            return false
        }
        return true
    }

    fun acceptIncoming(context: Context, transferId: String) {
        val record = records[transferId] ?: return
        synchronized(record) {
            if (record.direction != "incoming" || record.status != "offered") return
            val part = partialFile(context, transferId)
            part.parentFile?.mkdirs()
            if (!part.exists()) part.createNewFile()
            record.transferredBytes = part.length().coerceAtMost(record.totalBytes)
            record.status = "transferring"
            if (record.isChatMessage) ChatStore.updateAttachment(context, transferId, "transferring")
        }
        send(record.peerId, JSONObject().put("type", "file_accept").put("transferId", transferId))
        if (record.totalBytes == 0L) {
            finishIncoming(context, record)
        } else {
            scope.launch { download(context.applicationContext, record) }
        }
    }

    fun declineIncoming(context: Context, transferId: String) {
        val record = records[transferId] ?: return
        record.status = "rejected"
        if (record.isChatMessage) ChatStore.updateAttachment(context, transferId, "rejected")
        send(record.peerId, JSONObject().put("type", "file_reject").put("transferId", transferId))
    }

    fun control(context: Context, transferId: String, action: String) {
        val record = records[transferId] ?: return
        when (action) {
            "pause" -> if (record.status == "transferring") {
                record.status = "paused"
                if (record.isChatMessage) ChatStore.updateAttachment(context, transferId, "paused")
            }
            "resume" -> if (record.status == "paused") {
                record.status = "transferring"
                if (record.isChatMessage) ChatStore.updateAttachment(context, transferId, "transferring")
            }
            "cancel" -> {
                if (record.status in setOf("completed", "cancelled", "rejected", "failed")) {
                    records.remove(transferId)
                    return
                }
                record.status = "cancelled"
                if (record.isChatMessage) ChatStore.updateAttachment(context, transferId, "cancelled")
                if (record.direction == "incoming") partialFile(context, transferId).delete()
            }
            else -> return
        }
        if (action == "pause" || action == "cancel") publishFileActivity(record, active = false)
        if (action == "resume") publishFileActivity(record, active = true)
        send(
            record.peerId,
            JSONObject().put("type", "file_control")
                .put("transferId", transferId)
                .put("action", action)
        )
    }

    fun sendTextToAll(text: String): Int {
        val connectedPeerIds = PeerNetworkState.peers.keys.toList()
        return connectedPeerIds.count { peerId -> sendText(peerId, text, broadcast = true) }
    }

    fun sendChatTextToAll(context: Context, text: String): Int {
        if (RadioManager.radioModeEnabled) return 0
        val value = text.trim()
        if (value.isEmpty() || value.length > 16000) return 0

        val connectedPeers = PeerNetworkState.peers.entries
            .filter { it.key.isNotBlank() && it.value.optBoolean("connected", true) }
            .map { it.key }
            .distinct()
        if (connectedPeers.isEmpty()) return 0

        val messageId = UUID.randomUUID().toString()
        val createdAt = System.currentTimeMillis()
        val payload = JSONObject()
            .put("type", "text_message")
            .put("messageId", messageId)
            .put("text", value)
            .put("broadcast", true)
            .put("createdAt", createdAt)
            .toString()

        val sentPeers = connectedPeers.filter { peerId -> send(peerId, payload) }
        sentPeers.forEach { peerId ->
            publishMeshActivity("message", PeerNetworkState.localDeviceId, peerId)
        }
        if (sentPeers.isNotEmpty()) {
            ChatStore.addText(
                context = context,
                id = messageId,
                peerId = ChatStore.BROADCAST_CONVERSATION_ID,
                peerName = "All connected devices",
                outgoing = true,
                text = value,
                createdAt = createdAt
            )
        }
        return sentPeers.size
    }

    fun sendChatText(context: Context, peerId: String, peerName: String, text: String): Boolean {
        val value = text.trim()
        if (value.isEmpty() || value.length > 16000) return false
        val id = UUID.randomUUID().toString()
        val sent = send(
            peerId,
            JSONObject()
                .put("type", "text_message")
                .put("messageId", id)
                .put("text", value)
                .put("createdAt", System.currentTimeMillis())
        )
        if (sent) {
            ChatStore.addText(context, id, peerId, peerName, outgoing = true, text = value)
            publishMeshActivity("message", PeerNetworkState.localDeviceId, peerId)
        }
        return sent
    }

    fun sendText(peerId: String, text: String, broadcast: Boolean = false): Boolean {
        val message = text.trim()
        if (message.isEmpty() || message.length > 16000) return false
        val sent = send(
            peerId,
            JSONObject()
                .put("type", "text_message")
                .put("messageId", UUID.randomUUID().toString())
                .put("text", message)
                .put("broadcast", broadcast)
        )
        if (sent) {
            publishMeshActivity("message", PeerNetworkState.localDeviceId, peerId)
        }
        return sent
    }

    fun handleSignal(context: Context, peerId: String, message: JSONObject) {
        val type = message.optString("type")
        val transferId = message.optString("transferId")
        when (type) {
            "file_offer" -> {
                if (RadioManager.radioModeEnabled) {
                    send(peerId, JSONObject().put("type", "file_reject").put("transferId", transferId))
                    return
                }
                val id = transferId.takeIf { it.matches(Regex("[A-Za-z0-9-]{8,64}")) } ?: return
                val size = message.optLong("totalBytes", -1L)
                if (size < 0L || size > MAX_FILE_SIZE) {
                    send(peerId, JSONObject().put("type", "file_reject").put("transferId", id))
                    return
                }
                val peerName = PeerNetworkState.peers[peerId]?.optString("name")?.ifBlank { "SciNET device" }
                    ?: "SciNET device"
                val displayPeerName = if (message.optBoolean("broadcast")) {
                    "Broadcast · $peerName"
                } else {
                    peerName
                }
                records[id] = TransferRecord(
                    id = id,
                    peerId = peerId,
                    peerName = displayPeerName,
                    fileName = safeFileName(message.optString("fileName", "file")),
                    totalBytes = size,
                    direction = "incoming",
                    mimeType = message.optString("mimeType", "application/octet-stream"),
                    status = "offered",
                    isChatMessage = message.optBoolean("chatMessage"),
                    messageKind = when (message.optString("messageKind")) { "voice" -> "voice"; "folder" -> "folder"; else -> "file" }
                )
                if (message.optBoolean("chatMessage")) {
                    val messageKind = when (message.optString("messageKind")) {
                        "voice" -> "voice"
                        "folder" -> "folder"
                        else -> "file"
                    }
                    val fileName = safeFileName(message.optString("fileName", "file"))
                    ChatStore.addAttachment(
                        context = context,
                        transferId = id,
                        peerId = peerId,
                        peerName = displayPeerName,
                        outgoing = false,
                        kind = messageKind,
                        fileName = fileName,
                        uri = null,
                        status = "offered"
                    )
                    val notificationText = when (messageKind) {
                        "voice" -> "Sent you a voice message"
                        "folder" -> "Sent you a folder archive: $fileName"
                        else -> "Sent you a file: $fileName"
                    }
                    showIncomingMessageNotification(context, peerId, displayPeerName, notificationText)
                }
            }
            "file_accept" -> {
                val record = records[transferId] ?: return
                if (record.direction == "outgoing" && record.status == "offering") {
                    record.status = "transferring"
                    if (record.isChatMessage) ChatStore.updateAttachment(context, transferId, "transferring")
                    publishFileActivity(record, active = true)
                }
            }
            "file_reject" -> records[transferId]?.let {
                it.status = "rejected"
                if (it.isChatMessage) ChatStore.updateAttachment(context, transferId, "rejected")
                publishFileActivity(it, active = false)
            }
            "file_progress" -> {
                val record = records[transferId] ?: return
                val bytes = message.optLong("transferredBytes", record.transferredBytes)
                record.transferredBytes = bytes.coerceIn(0L, record.totalBytes)
                if (record.status == "transferring") publishFileActivity(record, active = true)
            }
            "file_control" -> {
                val record = records[transferId] ?: return
                when (message.optString("action")) {
                    "pause" -> if (record.status == "transferring") {
                        record.status = "paused"
                        if (record.isChatMessage) ChatStore.updateAttachment(context, transferId, "paused")
                        publishFileActivity(record, active = false)
                    }
                    "resume" -> if (record.status == "paused") {
                        record.status = "transferring"
                        if (record.isChatMessage) ChatStore.updateAttachment(context, transferId, "transferring")
                        publishFileActivity(record, active = true)
                    }
                    "cancel" -> {
                        record.status = "cancelled"
                        if (record.isChatMessage) ChatStore.updateAttachment(context, transferId, "cancelled")
                        publishFileActivity(record, active = false)
                        if (record.direction == "incoming") partialFile(context, transferId).delete()
                    }
                }
            }
            "file_complete" -> {
                records[transferId]?.let {
                    it.transferredBytes = it.totalBytes
                    it.status = "completed"
                    it.completedAt = System.currentTimeMillis()
                    if (it.isChatMessage) ChatStore.updateAttachment(context, transferId, "completed")
                    publishFileActivity(it, active = false)
                }
            }
            "file_error" -> records[transferId]?.let {
                it.status = "failed"
                if (it.isChatMessage) ChatStore.updateAttachment(context, transferId, "failed")
                publishFileActivity(it, active = false)
            }
            "text_message" -> {
                val text = message.optString("text").take(16000)
                if (text.isNotBlank()) {
                    val peerName = PeerNetworkState.peers[peerId]?.optString("name")?.ifBlank { "SciNET device" }
                        ?: "SciNET device"
                    val messageId = message.optString("messageId").ifBlank { UUID.randomUUID().toString() }
                    val isBroadcast = message.optBoolean("broadcast")
                    ChatStore.addText(
                        context = context,
                        id = messageId,
                        peerId = peerId,
                        peerName = if (isBroadcast) "Broadcast · $peerName" else peerName,
                        outgoing = false,
                        text = text,
                        createdAt = message.optLong("createdAt", System.currentTimeMillis())
                    )
                    if (!MainActivity.isAppVisible) {
                        val notificationSender = if (isBroadcast) "Broadcast · $peerName" else peerName
                        showIncomingMessageNotification(context, peerId, notificationSender, text)
                    }
                }
            }
        }
    }


    private fun showIncomingMessageNotification(context: Context, peerId: String, peerName: String, text: String) {
        if (MainActivity.isAppVisible) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        val channelId = "scinet-incoming-messages"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                android.app.NotificationChannel(
                    channelId,
                    "SciNET messages",
                    android.app.NotificationManager.IMPORTANCE_HIGH
                ).apply { description = "Messages received while SciNET is in the background." }
            )
        }
        val openConversation = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_CHAT_PEER_ID, peerId)
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            peerId.hashCode(),
            openConversation,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = android.app.Notification.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle("Message · $peerName")
            .setContentText(text.take(180))
            .setStyle(android.app.Notification.BigTextStyle().bigText(text.take(3000)))
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()
        manager.notify(peerId.hashCode(), notification)
    }

    fun writeIncomingChunk(
        context: Context,
        peerId: String,
        transferId: String,
        offset: Long,
        totalBytes: Long,
        bytes: ByteArray
    ): ChunkWriteResult {
        if (bytes.isEmpty() || bytes.size > MAX_CHUNK_SIZE) {
            return ChunkWriteResult(false, 0L, false, "Invalid chunk size")
        }
        val record = records[transferId] ?: return ChunkWriteResult(false, 0L, false, "Unknown transfer")
        var nextOffset = 0L
        var complete = false
        synchronized(record) {
            if (record.direction != "incoming" || record.peerId != peerId ||
                record.totalBytes != totalBytes || record.status !in setOf("transferring", "paused")
            ) {
                return ChunkWriteResult(false, record.transferredBytes, false, "Transfer is not active")
            }
            val part = partialFile(context, transferId)
            part.parentFile?.mkdirs()
            val currentLength = if (part.exists()) part.length() else 0L
            if (offset != currentLength || offset + bytes.size > totalBytes) {
                return ChunkWriteResult(false, currentLength, false, "Offset mismatch")
            }
            RandomAccessFile(part, "rw").use { file ->
                file.seek(offset)
                file.write(bytes)
            }
            nextOffset = part.length()
            record.transferredBytes = nextOffset
            complete = nextOffset == totalBytes
        }

        send(
            peerId,
            JSONObject().put("type", "file_progress")
                .put("transferId", transferId)
                .put("transferredBytes", nextOffset)
        )
        if (complete) finishIncoming(context, record)
        return ChunkWriteResult(true, nextOffset, complete)
    }

    fun dismissTransfer(context: Context, transferId: String) {
        control(context, transferId, "cancel")
    }

    fun readOutgoingChunk(
        context: Context,
        peerId: String,
        transferId: String,
        offset: Long,
        requestedLength: Int
    ): ByteArray? {
        val record = records[transferId] ?: return null
        if (record.direction != "outgoing" || record.peerId != peerId ||
            record.status !in setOf("transferring", "paused") ||
            offset < 0L || offset >= record.totalBytes ||
            requestedLength !in 1..MAX_CHUNK_SIZE
        ) return null
        val count = minOf(requestedLength.toLong(), record.totalBytes - offset).toInt()
        val uri = record.sourceUri ?: return null
        val descriptor = runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()
        if (descriptor != null) {
            try {
                ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
                    input.channel.position(offset)
                    val bytes = ByteArray(count)
                    return if (readChunk(input, bytes) == count) bytes else null
                }
            } catch (_: Exception) {
                // Some document providers expose a pipe rather than a seekable file descriptor.
            }
        }
        val input = context.contentResolver.openInputStream(uri) ?: return null
        return input.use { stream ->
            skipFully(stream, offset)
            val bytes = ByteArray(count)
            if (readChunk(stream, bytes) != count) null else bytes
        }
    }

    private suspend fun download(context: Context, record: TransferRecord) {
        try {
            val peer = PeerNetworkState.peers[record.peerId]
                ?: throw IllegalStateException("Peer disconnected")
            val host = peer.optString("host")
            val port = peer.optInt("port", 8765)
            if (host.isBlank() || port !in 1..65535) throw IllegalStateException("Peer endpoint unavailable")
            val peerNetworkClient = PeerNetworkState.networkForPeer(record.peerId)?.let { network ->
                httpClient.newBuilder().socketFactory(network.socketFactory).build()
            } ?: httpClient

            var offset = record.transferredBytes
            while (offset < record.totalBytes && scope.isActive) {
                while (record.status == "paused" && scope.isActive) delay(150)
                if (record.status == "cancelled") return
                if (record.status != "transferring") throw IllegalStateException("Transfer stopped")

                val length = minOf(CHUNK_SIZE.toLong(), record.totalBytes - offset).toInt()
                val url = "http://$host:$port/api/transfers/" + record.id +
                    "/chunk?offset=$offset&length=$length"
                val request = Request.Builder()
                    .url(url)
                    .header("X-SciNET-From", PeerNetworkState.localDeviceId)
                    .get()
                    .build()
                val response = withContext(Dispatchers.IO) { peerNetworkClient.newCall(request).execute() }
                val bytes = response.use {
                    if (!it.isSuccessful) {
                        throw IllegalStateException("Sender could not provide a file chunk (${it.code})")
                    }
                    it.body?.bytes() ?: throw IllegalStateException("Empty file chunk")
                }
                if (bytes.size != length) throw IllegalStateException("Received an incomplete file chunk")
                val result = writeIncomingChunk(
                    context, record.peerId, record.id, offset, record.totalBytes, bytes
                )
                if (!result.accepted) throw IllegalStateException(result.error ?: "Could not write received chunk")
                offset = result.nextOffset
            }
        } catch (error: Exception) {
            if (record.status !in setOf("cancelled", "completed")) {
                record.status = "failed"
                if (record.isChatMessage) ChatStore.updateAttachment(context, record.id, "failed")
                publishFileActivity(record, active = false)
                send(
                    record.peerId,
                    JSONObject().put("type", "file_error")
                        .put("transferId", record.id)
                        .put("message", error.message ?: "Transfer failed")
                )
            }
        }
    }

    private fun finishIncoming(context: Context, record: TransferRecord) {
        val part = partialFile(context, record.id)
        if (!part.exists() || part.length() != record.totalBytes) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, record.fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, record.mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/SciNET")
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Cannot create destination file")
                try {
                    context.contentResolver.openOutputStream(uri)?.use { output ->
                        part.inputStream().use { input -> input.copyTo(output) }
                    } ?: throw IllegalStateException("Cannot open destination file")
                    context.contentResolver.update(uri, ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }, null, null)
                    record.savedUri = uri
                } catch (error: Exception) {
                    context.contentResolver.delete(uri, null, null)
                    throw error
                }
            } else {
                val directory = File(
                    context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                    "SciNET"
                ).apply { mkdirs() }
                val destination = File(directory, record.fileName)
                part.copyTo(destination, overwrite = true)
                record.savedUri = androidx.core.content.FileProvider.getUriForFile(
                    context,
                    context.packageName + ".files",
                    destination
                )
            }
            part.delete()
            record.transferredBytes = record.totalBytes
            record.status = "completed"
            record.completedAt = System.currentTimeMillis()
            if (record.isChatMessage) {
                ChatStore.updateAttachment(context, record.id, "completed", record.savedUri?.toString())
            }
            publishFileActivity(record, active = false)
            send(record.peerId, JSONObject().put("type", "file_complete").put("transferId", record.id))
        } catch (error: Exception) {
            record.status = "failed"
            if (record.isChatMessage) ChatStore.updateAttachment(context, record.id, "failed")
            publishFileActivity(record, active = false)
            send(
                record.peerId,
                JSONObject().put("type", "file_error")
                    .put("transferId", record.id)
                    .put("message", error.message ?: "Could not save received file")
            )
        }
    }

    private fun partialFile(context: Context, transferId: String): File =
        File(File(context.filesDir, TRANSFER_DIRECTORY), "$transferId.part")

    private fun send(peerId: String, message: JSONObject): Boolean =
        PeerNetworkState.sendPeerMessage(peerId, message.toString())

    private fun safeFileName(value: String): String {
        val cleaned = value.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[\\u0000-\\u001F]"), "_")
            .trim()
            .take(180)
        return cleaned.ifBlank { "file" }
    }

    private fun skipFully(input: InputStream, count: Long) {
        var remaining = count
        val discard = ByteArray(64 * 1024)
        while (remaining > 0L) {
            val skipped = input.skip(remaining)
            if (skipped > 0L) {
                remaining -= skipped
            } else {
                val read = input.read(discard, 0, minOf(discard.size.toLong(), remaining).toInt())
                if (read < 0) throw IllegalStateException("Cannot seek within selected file")
                remaining -= read
            }
        }
    }

    private fun readChunk(input: InputStream, buffer: ByteArray): Int {
        var count = 0
        while (count < buffer.size) {
            val read = input.read(buffer, count, buffer.size - count)
            if (read < 0) break
            if (read == 0) break
            count += read
        }
        return count
    }
}
