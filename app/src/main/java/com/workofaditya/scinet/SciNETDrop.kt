package com.workofaditya.scinet

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom

internal data class SciNETDropFile(
    val index: Int,
    val transferId: String,
    val uri: Uri,
    val fileName: String,
    val size: Long,
    val mimeType: String
)

internal data class SciNETDropSession(
    val token: String,
    val url: String,
    val files: List<SciNETDropFile>,
    val expiresAt: Long
)

internal data class SciNETDropRange(
    val start: Long,
    val end: Long,
    val partial: Boolean
) {
    val length: Long get() = if (end < start) 0L else end - start + 1L
}

/**
 * Owns the short-lived browser download session served by PeerNetworkService.
 * File bytes are streamed from the selected content URI and never buffered in memory.
 */
internal object SciNETDropManager {
    private const val PORT = 8765
    private const val SESSION_TTL_MS = 30L * 60L * 1000L
    private const val MAX_FILE_SIZE = 50L * 1024L * 1024L * 1024L
    private const val MAX_FILES_PER_SESSION = 20
    private const val BUFFER_SIZE = 64 * 1024
    private val random = SecureRandom()

    @Volatile
    private var activeSession: SciNETDropSession? = null

    @Volatile
    private var appContext: Context? = null

    @Synchronized
    fun start(context: Context, uris: List<Uri>): SciNETDropSession? {
        val uniqueUris = uris.distinct()
        if (uniqueUris.isEmpty() || uniqueUris.size > MAX_FILES_PER_SESSION) return null

        val applicationContext = context.applicationContext
        val host = localAddress(applicationContext) ?: return null
        val files = uniqueUris.mapIndexed { index, uri ->
            describeFile(applicationContext, uri, index) ?: return null
        }

        stopCurrent()
        val token = newToken()
        val session = SciNETDropSession(
            token = token,
            url = "http://$host:$PORT/drop/$token",
            files = files,
            expiresAt = System.currentTimeMillis() + SESSION_TTL_MS
        )

        appContext = applicationContext
        activeSession = session
        files.forEach { file ->
            FileTransferManager.registerDrop(
                transferId = file.transferId,
                fileName = file.fileName,
                totalBytes = file.size,
                mimeType = file.mimeType,
                sourceUri = file.uri
            )
        }
        return session
    }

    @Synchronized
    fun currentSession(): SciNETDropSession? {
        val session = activeSession ?: return null
        if (System.currentTimeMillis() >= session.expiresAt) {
            stopCurrent()
            return null
        }
        return session
    }

    fun resolve(token: String, remoteHost: String): SciNETDropSession? {
        if (!isPrivateLanAddress(remoteHost)) return null
        return currentSession()?.takeIf { it.token == token }
    }

    fun parseRange(header: String?, totalBytes: Long): SciNETDropRange? {
        if (totalBytes < 0L) return null
        if (header.isNullOrBlank()) {
            return SciNETDropRange(0L, totalBytes - 1L, partial = false)
        }
        if (totalBytes == 0L) return null

        val match = Regex("bytes=(\\d*)-(\\d*)", RegexOption.IGNORE_CASE)
            .matchEntire(header.trim()) ?: return null
        val first = match.groupValues[1]
        val last = match.groupValues[2]
        if (first.isBlank() && last.isBlank()) return null

        val start: Long
        val end: Long
        if (first.isBlank()) {
            val suffixLength = last.toLongOrNull()?.takeIf { it > 0L } ?: return null
            start = (totalBytes - suffixLength).coerceAtLeast(0L)
            end = totalBytes - 1L
        } else {
            start = first.toLongOrNull() ?: return null
            if (start >= totalBytes) return null
            end = if (last.isBlank()) {
                totalBytes - 1L
            } else {
                last.toLongOrNull()?.takeIf { it >= start }?.coerceAtMost(totalBytes - 1L)
                    ?: return null
            }
        }
        if (end < start) return null
        return SciNETDropRange(start, end, partial = true)
    }

    fun downloadPage(session: SciNETDropSession): String {
        val links = session.files.joinToString("\n") { file ->
            """<li><a href="/drop/${session.token}/${file.index}">${escapeHtml(file.fileName)}</a><span>${formatSize(file.size)}</span></li>"""
        }
        return """<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>SciNET Drop</title>
<style>
:root{color-scheme:dark;font:16px system-ui,sans-serif;background:#080b10;color:#f0f4f8}
body{margin:0;min-height:100vh;display:grid;place-items:center;padding:24px;box-sizing:border-box}
main{width:min(100%,440px);background:#111720;border:1px solid #27313d;border-radius:18px;padding:20px;box-sizing:border-box}
h1{font-size:20px;margin:0 0 16px}
ul{list-style:none;padding:0;margin:0;display:grid;gap:10px}
li{display:flex;align-items:center;justify-content:space-between;gap:12px}
a{color:#83c9b0;text-decoration:none;overflow-wrap:anywhere}
span{color:#b1beca;white-space:nowrap;font-size:13px}
</style>
</head>
<body><main><h1>SciNET Drop</h1><ul>$links</ul></main></body>
</html>"""
    }

    fun contentDisposition(fileName: String): String {
        val asciiName = fileName.map { char ->
            if (char.code in 0x20..0x7e && char != '"' && char != '\\') char else '_'
        }.joinToString("")
        val encodedName = URLEncoder.encode(fileName, StandardCharsets.UTF_8.name())
            .replace("+", "%20")
        return "attachment; filename=\"$asciiName\"; filename*=UTF-8''$encodedName"
    }

    fun writeRange(
        token: String,
        index: Int,
        range: SciNETDropRange,
        output: OutputStream
    ): Boolean {
        val session = currentSession()?.takeIf { it.token == token } ?: return false
        val file = session.files.getOrNull(index) ?: return false
        val context = appContext ?: return false
        FileTransferManager.startDrop(file.transferId)
        if (range.length == 0L) {
            FileTransferManager.updateDropProgress(file.transferId, 0L, completed = true)
            return true
        }

        val descriptor = context.contentResolver.openFileDescriptor(file.uri, "r")
            ?: run {
                FileTransferManager.pauseDrop(file.transferId)
                return false
            }
        var position = range.start
        var remaining = range.length
        try {
            ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
                val buffer = ByteArray(BUFFER_SIZE)
                val positioned = runCatching {
                    input.channel.position(range.start)
                }.isSuccess
                if (!positioned) {
                    var skipped = 0L
                    while (skipped < range.start) {
                        val count = input.read(
                            buffer,
                            0,
                            minOf(buffer.size.toLong(), range.start - skipped).toInt()
                        )
                        if (count <= 0) break
                        skipped += count
                    }
                    if (skipped < range.start) {
                        FileTransferManager.pauseDrop(file.transferId)
                        return false
                    }
                }
                while (remaining > 0L) {
                    if (currentSession()?.token != token) return false
                    val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                    if (count <= 0) break
                    output.write(buffer, 0, count)
                    position += count
                    remaining -= count
                    FileTransferManager.updateDropProgress(
                        file.transferId,
                        position,
                        completed = position >= file.size
                    )
                }
                output.flush()
            }
        } catch (error: Exception) {
            FileTransferManager.pauseDrop(file.transferId)
            throw error
        }
        if (remaining > 0L) FileTransferManager.pauseDrop(file.transferId)
        return remaining == 0L
    }

    @Synchronized
    fun end(token: String) {
        val session = activeSession?.takeIf { it.token == token } ?: return
        activeSession = null
        appContext = null
        session.files.forEach { FileTransferManager.removeDrop(it.transferId) }
    }

    @Synchronized
    fun endForTransfer(transferId: String) {
        val session = activeSession ?: return
        if (session.files.any { it.transferId == transferId }) {
            end(session.token)
        }
    }

    fun broadcast(context: Context, token: String): Int {
        val session = currentSession()?.takeIf { it.token == token } ?: return 0
        return session.files.sumOf { file ->
            FileTransferManager.beginOutgoingToAll(context, file.uri)
        }
    }

    private fun stopCurrent() {
        val session = activeSession ?: return
        activeSession = null
        appContext = null
        session.files.forEach { FileTransferManager.removeDrop(it.transferId) }
    }

    private fun describeFile(context: Context, uri: Uri, index: Int): SciNETDropFile? {
        val resolver = context.contentResolver
        var name = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "file" } ?: "file"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameColumn >= 0) name = cursor.getString(nameColumn)?.ifBlank { name } ?: name
                    if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) size = cursor.getLong(sizeColumn)
                }
            }
        if (size < 0L) {
            runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { size = it.length } }
        }
        if (size !in 0L..MAX_FILE_SIZE) return null

        val safeName = name
            .replace(Regex("[/\\\\\\r\\n\\u0000-\\u001f]"), "_")
            .trim()
            .take(180)
            .ifBlank { "file" }
        val extension = safeName.substringAfterLast('.', "").lowercase()
        val mimeType = resolver.getType(uri)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
            ?: "application/octet-stream"
        return SciNETDropFile(
            index = index,
            transferId = "drop-${newToken()}",
            uri = uri,
            fileName = safeName,
            size = size,
            mimeType = mimeType
        )
    }

    private fun localAddress(context: Context): String? {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val networks = (listOfNotNull(connectivity.activeNetwork) + connectivity.allNetworks).distinct()
        return networks.firstNotNullOfOrNull { network: Network ->
            val capabilities = connectivity.getNetworkCapabilities(network) ?: return@firstNotNullOfOrNull null
            if (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            ) return@firstNotNullOfOrNull null

            connectivity.getLinkProperties(network)?.linkAddresses
                ?.mapNotNull { it.address as? Inet4Address }
                ?.firstOrNull { it.isSiteLocalAddress && !it.isLoopbackAddress }
                ?.hostAddress
        }
    }

    private fun isPrivateLanAddress(host: String): Boolean {
        val address = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return false
        return address is Inet4Address && address.isSiteLocalAddress && !address.isLoopbackAddress
    }

    private fun newToken(): String {
        val bytes = ByteArray(24).also(random::nextBytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun escapeHtml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    private fun formatSize(bytes: Long): String = when {
        bytes >= 1024L * 1024L * 1024L -> "%.1f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
        bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> "%.0f KB".format(bytes / 1024.0)
        else -> "$bytes B"
    }
}
