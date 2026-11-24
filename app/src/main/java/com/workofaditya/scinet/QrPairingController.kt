package com.workofaditya.scinet

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.net.NetworkRequest
import java.net.Inet4Address

/**
 * Handles QR pairing over an existing LAN or Android's temporary local-only
 * hotspot. It deliberately does not use Wi-Fi Direct.
 */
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
    private val wifiManager = appContext.getSystemService(WifiManager::class.java)

    private var hotspotReservation: WifiManager.LocalOnlyHotspotReservation? = null
    private var hotspotJoinCallback: ConnectivityManager.NetworkCallback? = null
    private var joinedNetwork: Network? = null
    private var joinedSsid: String? = null
    private var joinedPassphrase: String? = null
    private var legacyJoinRunnable: Runnable? = null
    private var stopped = false

    fun showQr(deviceId: String) {
        stopped = false
        PairingStatus.update(
            PairingUiState(
                phase = PairingPhase.PREPARING,
                message = "Getting your connection ready…",
                isHost = true
            )
        )

        val sessionId = PairingCodeCodec.newSessionId()

        // A device that joined a SciNET temporary hotspot can invite another
        // phone onto the same network without starting a second hotspot.
        val existingNetwork = joinedNetwork
        val existingSsid = joinedSsid
        val existingPassphrase = joinedPassphrase
        if (existingNetwork != null && existingSsid != null && existingPassphrase != null) {
            val address = localAddress(existingNetwork)
            publishHotspotInvite(
                PairingCode(
                    sessionId = sessionId,
                    mode = PairingMode.JOIN_HOTSPOT,
                    deviceId = deviceId,
                    hostAddress = address,
                    ssid = existingSsid,
                    passphrase = existingPassphrase
                ),
                "Your temporary Wi-Fi network is ready. Scan this code on another device to connect."
            )
            return
        }

        val activeLanNetwork = lanNetwork()
        val activeLan = activeLanNetwork?.let(::localAddress)
        if (activeLan != null) {
            val code = PairingCode(
                sessionId = sessionId,
                mode = PairingMode.JOIN_LAN,
                deviceId = deviceId,
                hostAddress = activeLan
            )
            publishInvite(code, "Your connection code is ready. The other device should join this same Wi-Fi network before scanning.")
            return
        }

        val reservation = hotspotReservation
        if (reservation != null) {
            publishReservationInvite(sessionId, deviceId, reservation)
            return
        }

        val permission = nearbyPermission()
        if (permission != null && appContext.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            PairingStatus.update(
                PairingUiState(
                    phase = PairingPhase.PERMISSION_REQUIRED,
                    message = "Allow nearby Wi-Fi access so SciNET can prepare the connection.",
                    isHost = true,
                    permissionNeeded = permission
                )
            )
            return
        }

        startTemporaryHotspot(sessionId, deviceId)
    }

    fun handleScannedCode(raw: String) {
        stopped = false
        val code = PairingCodeCodec.decode(raw)
        if (code == null) {
            PairingStatus.update(PairingUiState(phase = PairingPhase.ERROR, message = "This is not a valid SciNET pairing QR."))
            return
        }

        when (code.mode) {
            PairingMode.JOIN_LAN -> {
                val host = code.hostAddress ?: return pairingError("The QR code has no device address.")
                PairingStatus.update(
                    PairingUiState(
                        phase = PairingPhase.CONNECTING,
                        message = "Connecting to the other SciNET device…"
                    )
                )
                connect(code, host, lanNetwork())
            }

            PairingMode.JOIN_HOTSPOT -> {
                val permission = nearbyPermission()
                if (permission != null && appContext.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                    PairingStatus.update(
                        PairingUiState(
                            phase = PairingPhase.PERMISSION_REQUIRED,
                            message = "Allow nearby Wi-Fi access so SciNET can join the shared network.",
                            permissionNeeded = permission
                        )
                    )
                    return
                }
                joinTemporaryHotspot(code)
            }
        }
    }

    private fun joinTemporaryHotspot(code: PairingCode) {
        val ssid = code.ssid ?: return pairingError("The hotspot QR has no network name.")
        val passphrase = code.passphrase ?: return pairingError("The hotspot QR has no password.")

        hotspotJoinCallback?.let { callback ->
            runCatching { connectivity.unregisterNetworkCallback(callback) }
        }
        hotspotJoinCallback = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val specifier = WifiNetworkSpecifier.Builder()
                .setSsid(ssid)
                .setWpa2Passphrase(passphrase)
                .build()
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .setNetworkSpecifier(specifier)
                .build()

            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    joinedNetwork = network
                    joinedSsid = ssid
                    joinedPassphrase = passphrase
                    val host = code.hostAddress ?: gatewayAddress(network)
                    if (host == null) {
                        pairingError("Android joined the hotspot but did not provide its gateway address.")
                        return
                    }
                    PairingStatus.update(
                        PairingUiState(
                            phase = PairingPhase.CONNECTING,
                            message = "Wi-Fi connected. Finishing your SciNET connection…"
                        )
                    )
                    connect(code, host, network)
                }

                override fun onUnavailable() {
                    pairingError("Android could not join the temporary hotspot.")
                }

                override fun onLost(network: Network) {
                    if (joinedNetwork == network) joinedNetwork = null
                    if (hotspotJoinCallback === this) hotspotJoinCallback = null
                }
            }
            hotspotJoinCallback = callback
            runCatching {
                // Android owns the approval prompt for an app-requested Wi-Fi network.
                connectivity.requestNetwork(request, callback, 30_000)
            }.onFailure {
                hotspotJoinCallback = null
                pairingError("Could not request the temporary hotspot: " + (it.message ?: "network error"))
            }
            return
        }

        joinLegacyHotspot(code, ssid, passphrase)
    }

    @Suppress("DEPRECATION")
    private fun joinLegacyHotspot(code: PairingCode, ssid: String, passphrase: String) {
        // WifiManager.addNetwork/enableNetwork are disabled for modern-targeting
        // apps, even when running on old Android releases. Let Android's own
        // Wi-Fi screen handle network selection on Android 8 and 9.
        PairingStatus.update(
            PairingUiState(
                phase = PairingPhase.CONNECTING,
                message = "Join $ssid in Wi-Fi Settings. SciNET will connect as soon as the phone joins it.",
                manualNetworkSsid = ssid,
                manualNetworkPassphrase = passphrase
            )
        )

        legacyJoinRunnable?.let(handler::removeCallbacks)
        val runnable = object : Runnable {
            private var attempts = 0

            override fun run() {
                if (stopped) return
                val info = runCatching { wifiManager.connectionInfo }.getOrNull()
                val connectedSsid = info?.ssid?.trim('"')
                val hasAddress = info != null && info.ipAddress != 0
                val matchesNetwork = connectedSsid == ssid ||
                    connectedSsid.isNullOrBlank() || connectedSsid == "<unknown ssid>"

                if (hasAddress && matchesNetwork) {
                    legacyJoinRunnable = null
                    joinedSsid = ssid
                    joinedPassphrase = passphrase
                    val host = code.hostAddress ?: gatewayAddressFromDhcp()
                    if (host == null) {
                        pairingError("The phone joined the hotspot but Android did not provide its gateway address.")
                        return
                    }
                    val network = currentWifiNetwork()
                    joinedNetwork = network
                    PairingStatus.update(
                        PairingUiState(
                            phase = PairingPhase.CONNECTING,
                            message = "Wi-Fi connected. Finishing your SciNET connection…"
                        )
                    )
                    connect(code, host, network)
                } else if (++attempts >= 180) {
                    legacyJoinRunnable = null
                    pairingError("The phone has not joined $ssid. Connect to it in Wi-Fi Settings, then scan the QR again.")
                } else {
                    handler.postDelayed(this, 1_000L)
                }
            }
        }
        legacyJoinRunnable = runnable
        handler.postDelayed(runnable, 1_000L)
    }

    private fun currentWifiNetwork(): Network? =
        connectivity.allNetworks.firstOrNull { network ->
            val capabilities = connectivity.getNetworkCapabilities(network) ?: return@firstOrNull false
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                connectivity.getLinkProperties(network)?.linkAddresses
                    ?.any { it.address is Inet4Address } == true
        }

    private fun startTemporaryHotspot(sessionId: String, deviceId: String) {
        PairingStatus.update(
            PairingUiState(
                phase = PairingPhase.PREPARING,
                message = "Starting a temporary local Wi-Fi network…",
                isHost = true
            )
        )

        try {
            wifiManager.startLocalOnlyHotspot(object : WifiManager.LocalOnlyHotspotCallback() {
                override fun onStarted(reservation: WifiManager.LocalOnlyHotspotReservation) {
                    if (stopped) {
                        runCatching { reservation.close() }
                        return
                    }
                    hotspotReservation?.let { runCatching { it.close() } }
                    hotspotReservation = reservation
                    publishReservationInvite(sessionId, deviceId, reservation)
                }

                override fun onStopped() {
                    hotspotReservation = null
                    if (!stopped) {
                        PairingStatus.update(
                            PairingUiState(
                                phase = PairingPhase.ERROR,
                                message = "Android stopped the temporary SciNET network."
                            )
                        )
                    }
                }

                override fun onFailed(reason: Int) {
                    hotspotReservation = null
                    val detail = when (reason) {
                        WifiManager.LocalOnlyHotspotCallback.ERROR_NO_CHANNEL -> "No Wi-Fi channel is available."
                        WifiManager.LocalOnlyHotspotCallback.ERROR_GENERIC -> "Android could not start the hotspot."
                        WifiManager.LocalOnlyHotspotCallback.ERROR_INCOMPATIBLE_MODE -> "The Wi-Fi hardware is already in an incompatible mode."
                        WifiManager.LocalOnlyHotspotCallback.ERROR_TETHERING_DISALLOWED -> "Android does not allow a temporary hotspot right now."
                        else -> "Android could not start the hotspot (code $reason)."
                    }
                    pairingError(detail)
                }
            }, handler)
        } catch (error: Exception) {
            pairingError("Could not start the temporary hotspot: " + (error.message ?: "system error"))
        }
    }

    @Suppress("DEPRECATION")
    private fun publishReservationInvite(
        sessionId: String,
        deviceId: String,
        reservation: WifiManager.LocalOnlyHotspotReservation
    ) {
        val modern = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { reservation.softApConfiguration }.getOrNull()
        } else null
        val legacy = runCatching { reservation.wifiConfiguration }.getOrNull()
        val ssid = modern?.ssid?.takeIf { it.isNotBlank() }
            ?: legacy?.SSID?.trim('"')?.takeIf { it.isNotBlank() }
        val passphrase = modern?.passphrase?.takeIf { it.isNotBlank() }
            ?: legacy?.preSharedKey?.trim('"')?.takeIf { it.isNotBlank() }

        if (ssid == null || passphrase == null) {
            pairingError("Android started the hotspot but did not provide shareable credentials.")
            return
        }

        publishHotspotInvite(
            PairingCode(
                sessionId = sessionId,
                mode = PairingMode.JOIN_HOTSPOT,
                deviceId = deviceId,
                ssid = ssid,
                passphrase = passphrase
            ),
            "Your temporary Wi-Fi network is ready. Scan this code on another device to connect."
        )
    }

    private fun publishHotspotInvite(code: PairingCode, message: String) {
        publishInvite(code, message)
    }

    private fun publishInvite(code: PairingCode, message: String) {
        val payload = runCatching { PairingCodeCodec.encode(code) }.getOrElse {
            pairingError("Could not create the SciNET QR code.")
            return
        }
        onInviteCreated(code.sessionId)
        PairingStatus.update(
            PairingUiState(
                phase = PairingPhase.READY,
                message = message,
                qrPayload = payload,
                isHost = true
            )
        )
    }

    private fun connect(code: PairingCode, host: String, network: Network?) {
        onConnect(code, host, network) { success, peerName ->
            handler.post {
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

    private fun lanNetwork(): Network? {
        val candidates = buildList {
            connectivity.activeNetwork?.let(::add)
            addAll(connectivity.allNetworks)
        }.distinct()
        return candidates.firstOrNull { network ->
            val capabilities = connectivity.getNetworkCapabilities(network) ?: return@firstOrNull false
            (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) &&
                localAddress(network) != null
        }
    }

    private fun localAddress(network: Network): String? =
        connectivity.getLinkProperties(network)?.linkAddresses
            ?.mapNotNull { it.address as? Inet4Address }
            ?.firstOrNull { it.isSiteLocalAddress && !it.isLoopbackAddress }
            ?.hostAddress

    private fun gatewayAddress(network: Network): String? {
        val gateway = connectivity.getLinkProperties(network)?.routes
            ?.firstOrNull { it.isDefaultRoute }
            ?.gateway as? Inet4Address ?: return null
        return gateway.hostAddress
    }

    @Suppress("DEPRECATION")
    private fun gatewayAddressFromDhcp(): String? {
        val gateway = wifiManager.dhcpInfo?.gateway ?: return null
        if (gateway == 0) return null
        return listOf(
            gateway and 0xff,
            gateway shr 8 and 0xff,
            gateway shr 16 and 0xff,
            gateway shr 24 and 0xff
        ).joinToString(".")
    }


    private fun nearbyPermission(): String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }

    private fun pairingError(message: String) {
        PairingStatus.update(
            PairingUiState(
                phase = PairingPhase.ERROR,
                message = message.ifBlank { "Could not complete QR pairing." }
            )
        )
    }

    fun stop() {
        stopped = true
        legacyJoinRunnable?.let(handler::removeCallbacks)
        legacyJoinRunnable = null
        hotspotJoinCallback?.let { callback ->
            runCatching { connectivity.unregisterNetworkCallback(callback) }
        }
        hotspotJoinCallback = null
        joinedNetwork = null
        hotspotReservation?.let { runCatching { it.close() } }
        hotspotReservation = null
    }
}
