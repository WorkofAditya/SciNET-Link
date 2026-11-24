package com.workofaditya.scinet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.content.Intent
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.net.Inet4Address
import java.net.InetAddress
import java.security.SecureRandom

internal const val ACTION_PAIRING_SHOW_QR = "com.workofaditya.scinet.PAIRING_SHOW_QR"
internal const val ACTION_PAIRING_SCAN_QR = "com.workofaditya.scinet.PAIRING_SCAN_QR"
internal const val EXTRA_PAIRING_CODE = "com.workofaditya.scinet.PAIRING_CODE"

internal enum class PairingMode {
    JOIN_LAN,
    JOIN_HOTSPOT
}

internal enum class PairingPhase {
    IDLE,
    PREPARING,
    PERMISSION_REQUIRED,
    READY,
    CONNECTING,
    CONNECTED,
    ERROR
}

internal data class PairingCode(
    val sessionId: String,
    val mode: PairingMode,
    val deviceId: String,
    val hostAddress: String? = null,
    val port: Int = 8765,
    val ssid: String? = null,
    val passphrase: String? = null
)

internal data class PairingUiState(
    val phase: PairingPhase = PairingPhase.IDLE,
    val message: String = "Ready to connect",
    val qrPayload: String? = null,
    val isHost: Boolean = false,
    val peerName: String? = null,
    val permissionNeeded: String? = null,
    val manualNetworkSsid: String? = null,
    val manualNetworkPassphrase: String? = null
)

internal object PairingStatus {
    private val mutableState = MutableStateFlow(PairingUiState())
    val state: StateFlow<PairingUiState> = mutableState

    fun update(state: PairingUiState) {
        mutableState.value = state
    }
}

internal fun requestPairingAction(
    context: Context,
    action: String,
    pairingCode: String? = null
) {
    val intent = Intent(context, PeerNetworkService::class.java).setAction(action)
    if (pairingCode != null) intent.putExtra(EXTRA_PAIRING_CODE, pairingCode)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
    } else {
        context.startService(intent)
    }
}

internal object PairingCodeCodec {
    private const val TYPE = "scinet-link-pair"
    private const val VERSION = 1
    private val sessionPattern = Regex("[a-f0-9]{32}")
    private val deviceIdPattern = Regex("[A-Za-z0-9._-]{1,64}")

    fun newSessionId(): String {
        val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun encode(code: PairingCode): String {
        require(sessionPattern.matches(code.sessionId))
        require(deviceIdPattern.matches(code.deviceId))
        require(code.port in 1..65535)

        val payload = JSONObject()
            .put("type", TYPE)
            .put("version", VERSION)
            .put("session", code.sessionId)
            .put("mode", code.mode.name)
            .put("deviceId", code.deviceId)
            .put("port", code.port)

        when (code.mode) {
            PairingMode.JOIN_LAN -> {
                require(isValidIpv4(code.hostAddress))
                require(code.ssid == null && code.passphrase == null)
                payload.put("host", code.hostAddress)
            }

            PairingMode.JOIN_HOTSPOT -> {
                require(!code.ssid.isNullOrBlank() && code.ssid.length <= 32)
                require(!code.passphrase.isNullOrBlank() && code.passphrase.length in 8..63)
                require(code.hostAddress == null || isValidIpv4(code.hostAddress))
                payload.put("ssid", code.ssid)
                payload.put("passphrase", code.passphrase)
                code.hostAddress?.let { payload.put("host", it) }
            }
        }
        return payload.toString()
    }

    fun decode(raw: String): PairingCode? {
        if (raw.length !in 1..1024) return null
        return runCatching {
            val payload = JSONObject(raw)
            if (payload.optString("type") != TYPE ||
                payload.optInt("version", -1) != VERSION
            ) return null

            val sessionId = payload.optString("session")
            val deviceId = payload.optString("deviceId")
            if (!sessionPattern.matches(sessionId) ||
                !deviceIdPattern.matches(deviceId)
            ) return null

            val mode = runCatching {
                PairingMode.valueOf(payload.optString("mode"))
            }.getOrNull() ?: return null

            val hostAddress = payload.optString("host").takeIf { it.isNotBlank() }
            val ssid = payload.optString("ssid").takeIf { it.isNotBlank() }
            val passphrase = payload.optString("passphrase").takeIf { it.isNotBlank() }
            val port = payload.optInt("port", -1)
            if (port !in 1..65535) return null

            when (mode) {
                PairingMode.JOIN_LAN -> {
                    if (!isValidIpv4(hostAddress) || ssid != null || passphrase != null) return null
                }

                PairingMode.JOIN_HOTSPOT -> {
                    if (ssid == null || ssid.length > 32 ||
                        passphrase == null || passphrase.length !in 8..63 ||
                        (hostAddress != null && !isValidIpv4(hostAddress))
                    ) return null
                }
            }

            PairingCode(
                sessionId = sessionId,
                mode = mode,
                deviceId = deviceId,
                hostAddress = hostAddress,
                port = port,
                ssid = ssid,
                passphrase = passphrase
            )
        }.getOrNull()
    }

    private fun isValidIpv4(value: String?): Boolean {
        if (value.isNullOrBlank()) return false
        val parts = value.split('.')
        if (parts.size != 4) return false
        for (part in parts) {
            val number = part.toIntOrNull() ?: return false
            if (number !in 0..255 || part.length > 3 ||
                (part.length > 1 && part.startsWith('0'))
            ) return false
        }
        return runCatching { InetAddress.getByName(value) }.getOrNull() is Inet4Address
    }

    fun createQrBitmap(contents: String, size: Int = 640): Bitmap {
        require(contents.isNotBlank())
        val matrix = MultiFormatWriter().encode(
            contents,
            BarcodeFormat.QR_CODE,
            size,
            size,
            mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 2
            )
        )
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            val rowOffset = y * size
            for (x in 0 until size) {
                pixels[rowOffset + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        return Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, size, 0, 0, size, size)
        }
    }
}
