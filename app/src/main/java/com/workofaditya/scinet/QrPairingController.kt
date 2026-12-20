package com.workofaditya.scinet

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Finds a local interface that another device can reach.
 * A personal hotspot is supported only when the user has already enabled it.
 */
internal object QrNetworkAvailability {
    fun hasLocalConnection(context: Context): Boolean {
        val connectivity = context.applicationContext
            .getSystemService(ConnectivityManager::class.java)
        return findLocalNetwork(connectivity) != null || hotspotAddress() != null
    }

    fun findLocalNetwork(connectivity: ConnectivityManager): Network? {
        val candidates = buildList {
            connectivity.activeNetwork?.let(::add)
            addAll(connectivity.allNetworks)
        }.distinct()

        return candidates.firstOrNull { network ->
            val capabilities = connectivity.getNetworkCapabilities(network)
                ?: return@firstOrNull false
            (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) &&
                localAddress(connectivity, network) != null
        }
    }

    fun localAddress(connectivity: ConnectivityManager, network: Network): String? =
        connectivity.getLinkProperties(network)?.linkAddresses
            ?.mapNotNull { it.address as? Inet4Address }
            ?.firstOrNull { it.isSiteLocalAddress && !it.isLoopbackAddress }
            ?.hostAddress

    fun hotspotAddress(): String? = runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces()
            ?: return@runCatching null
        var address: String? = null

        while (interfaces.hasMoreElements() && address == null) {
            val networkInterface = interfaces.nextElement()
            val name = networkInterface.name.lowercase()
            val isWifiInterface = name.startsWith("wlan") ||
                name.startsWith("swlan") ||
                name.startsWith("ap") ||
                name.startsWith("softap")

            if (!isWifiInterface || !networkInterface.isUp || networkInterface.isLoopback) {
                continue
            }

            val addresses = networkInterface.inetAddresses
            while (addresses.hasMoreElements() && address == null) {
                val candidate = addresses.nextElement() as? Inet4Address ?: continue
                if (candidate.isSiteLocalAddress && !candidate.isLoopbackAddress) {
                    address = candidate.hostAddress
                }
            }
        }

        address
    }.getOrNull()
}

/** Creates and scans QR invitations on the local network already in use. */
internal class QrPairingController(
    context: Context,
    private val onInviteCreated: (String) -> Unit,
    private val onConnect: (
        PairingCode,
        String,
        Network?,
        (Boolean, String) -> Unit
    ) -> Unit
) {
    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val connectivity = appContext.getSystemService(ConnectivityManager::class.java)
    private var stopped = false

    fun showQr(deviceId: String) {
        stopped = false
        PairingStatus.update(
            PairingUiState(
                phase = PairingPhase.PREPARING,
                message = "Preparing your QR code.",
                isHost = true
            )
        )

        val network = QrNetworkAvailability.findLocalNetwork(connectivity)
        val hostAddress = network?.let {
            QrNetworkAvailability.localAddress(connectivity, it)
        } ?: QrNetworkAvailability.hotspotAddress()
        NetworkLogStore.i("QR invite requested: deviceId=$deviceId, network=$network, host=$hostAddress")

        if (hostAddress == null) {
            NetworkLogStore.w("QR invite failed: no reachable local Wi-Fi/Ethernet or hotspot IPv4 address")
            pairingError("Turn on your personal hotspot to show a QR code.")
            return
        }

        publishInvite(
            PairingCode(
                sessionId = PairingCodeCodec.newSessionId(),
                mode = PairingMode.JOIN_LAN,
                deviceId = deviceId,
                hostAddress = hostAddress
            )
        )
    }

    fun handleScannedCode(raw: String) {
        stopped = false
        NetworkLogStore.i("QR scan received: payloadLength=${raw.length}")
        val code = PairingCodeCodec.decode(raw)
        if (code == null) {
            NetworkLogStore.w("QR scan rejected: pairing code could not be decoded")
            pairingError("This is not a valid SciNET pairing QR.")
            return
        }

        val network = QrNetworkAvailability.findLocalNetwork(connectivity)
        if (network == null && QrNetworkAvailability.hotspotAddress() == null) {
            NetworkLogStore.w("QR scan cannot connect: no local Wi-Fi/Ethernet network is available")
            pairingError("Connect to the same Wi-Fi network and scan the QR again.")
            return
        }

        val host = code.hostAddress
            ?: return pairingError("The QR code has no device address.")
        NetworkLogStore.i("QR pairing target: deviceId=${code.deviceId}, host=$host, port=${code.port}, network=$network, mode=${code.mode}")

        PairingStatus.update(
            PairingUiState(
                phase = PairingPhase.CONNECTING,
                message = "Connecting to the other SciNET device."
            )
        )
        connect(code, host, network)
    }

    private fun publishInvite(code: PairingCode) {
        val payload = runCatching { PairingCodeCodec.encode(code) }.getOrElse {
            pairingError("Could not create the SciNET QR code.")
            return
        }

        onInviteCreated(code.sessionId)
        PairingStatus.update(
            PairingUiState(
                phase = PairingPhase.READY,
                message = "Scan this code from a device on the same network.",
                qrPayload = payload,
                isHost = true
            )
        )
    }

    private fun connect(code: PairingCode, host: String, network: Network?) {
        onConnect(code, host, network) { success, peerName ->
            if (success) NetworkLogStore.i("QR pairing connected: $peerName at $host")
            else NetworkLogStore.e("QR pairing failed at $host: $peerName")
            handler.post {
                if (stopped) return@post
                if (success) {
                    PairingStatus.update(
                        PairingUiState(
                            phase = PairingPhase.CONNECTED,
                            message = "Connected to $peerName.",
                            peerName = peerName
                        )
                    )
                } else {
                    pairingError(peerName)
                }
            }
        }
    }

    private fun pairingError(message: String) {
        NetworkLogStore.w("QR pairing UI error: $message")
        PairingStatus.update(
            PairingUiState(
                phase = PairingPhase.ERROR,
                message = message.ifBlank { "Could not complete QR pairing." }
            )
        )
    }

    fun stop() {
        stopped = true
    }
}
