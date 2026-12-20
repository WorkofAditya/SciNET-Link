package com.workofaditya.scinet

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.InetAddress

/**
 * Describes one directly connected private IPv4 subnet that can be probed without DNS.
 * Large networks are deliberately excluded from host probing to keep discovery bounded.
 */
internal data class LocalIpv4Subnet(
    val localAddress: Inet4Address,
    val prefixLength: Int,
    val network: Network?,
    val source: String
) {
    fun contains(address: Inet4Address): Boolean {
        if (prefixLength !in MIN_SCAN_PREFIX..30) return false
        val hostBits = 32 - prefixLength
        val mask = (0xFFFF_FFFFuL shl hostBits).toLong() and 0xFFFF_FFFFL
        return (ipv4ToLong(address) and mask) == (ipv4ToLong(localAddress) and mask)
    }

    fun peerAddresses(): Sequence<Inet4Address> = sequence {
        if (prefixLength !in MIN_SCAN_PREFIX..30) return@sequence

        val local = ipv4ToLong(localAddress)
        val hostBits = 32 - prefixLength
        val mask = (0xFFFF_FFFFuL shl hostBits).toLong() and 0xFFFF_FFFFL
        val networkAddress = local and mask
        val broadcastAddress = networkAddress or (mask xor 0xFFFF_FFFFL)
        val hostCount = broadcastAddress - networkAddress - 1L
        if (hostCount !in 1L..MAX_SCAN_HOSTS.toLong()) return@sequence

        var candidate = networkAddress + 1L
        while (candidate < broadcastAddress) {
            if (candidate != local) yield(longToIpv4(candidate))
            candidate++
        }
    }

    companion object {
        const val MIN_SCAN_PREFIX = 22
        const val MAX_SCAN_HOSTS = 1022

        private fun ipv4ToLong(address: Inet4Address): Long =
            address.address.fold(0L) { result, byte ->
                (result shl 8) or (byte.toLong() and 0xFFL)
            }

        private fun longToIpv4(value: Long): Inet4Address =
            InetAddress.getByAddress(
                byteArrayOf(
                    (value ushr 24).toByte(),
                    (value ushr 16).toByte(),
                    (value ushr 8).toByte(),
                    value.toByte()
                )
            ) as Inet4Address
    }
}

/**
 * Finds Wi-Fi/Ethernet subnets plus local Wi-Fi hotspot interfaces.
 * No DNS names or external services are used by the fallback discovery scan.
 */
internal object LocalNetworkScanner {
    fun subnetForPeer(connectivity: ConnectivityManager, peerAddress: String): LocalIpv4Subnet? {
        val peer = runCatching { InetAddress.getByName(peerAddress) as? Inet4Address }.getOrNull()
            ?: return null
        return discoverSubnets(connectivity)
            .filter { it.contains(peer) }
            .sortedByDescending { it.network != null }
            .firstOrNull()
    }

    fun localAddressForPeer(connectivity: ConnectivityManager, peerAddress: String): Inet4Address? =
        subnetForPeer(connectivity, peerAddress)?.localAddress

    fun discoverSubnets(connectivity: ConnectivityManager): List<LocalIpv4Subnet> {
        val candidates = LinkedHashMap<String, LocalIpv4Subnet>()

        fun add(address: InetAddress?, prefixLength: Int, network: Network?, source: String) {
            val ipv4 = address as? Inet4Address ?: return
            if (!ipv4.isSiteLocalAddress || ipv4.isLoopbackAddress) return
            if (prefixLength !in LocalIpv4Subnet.MIN_SCAN_PREFIX..30) return

            val hostValue = ipv4.address.fold(0L) { result, byte ->
                (result shl 8) or (byte.toLong() and 0xFFL)
            }
            val hostBits = 32 - prefixLength
            val mask = (0xFFFF_FFFFuL shl hostBits).toLong() and 0xFFFF_FFFFL
            val subnetAddress = hostValue and mask
            val key = "$subnetAddress/$prefixLength"
            val subnet = LocalIpv4Subnet(ipv4, prefixLength, network, source)
            val existing = candidates[key]
            if (existing == null || (existing.network == null && network != null)) {
                candidates[key] = subnet
            }
        }

        runCatching {
            connectivity.allNetworks.forEach { network ->
                val capabilities = connectivity.getNetworkCapabilities(network) ?: return@forEach
                val isLan = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                if (!isLan) return@forEach

                connectivity.getLinkProperties(network)?.linkAddresses?.forEach { linkAddress ->
                    add(linkAddress.address, linkAddress.prefixLength, network, "network")
                }
            }
        }

        // A phone hosting its own hotspot may expose a SoftAP interface without
        // exposing that downstream interface as a ConnectivityManager Network.
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val networkInterface = interfaces.nextElement()
                val name = networkInterface.name.lowercase()
                val isWifiOrHotspot = name.startsWith("wlan") ||
                    name.startsWith("swlan") ||
                    name.startsWith("ap") ||
                    name.startsWith("softap")
                if (!isWifiOrHotspot || !networkInterface.isUp || networkInterface.isLoopback) {
                    continue
                }

                networkInterface.interfaceAddresses.forEach { interfaceAddress ->
                    add(
                        interfaceAddress.address,
                        interfaceAddress.networkPrefixLength.toInt(),
                        null,
                        networkInterface.name
                    )
                }
            }
        }

        return candidates.values.toList()
    }
}

/**
 * Binds unscoped local-network sockets to the interface address whose subnet
 * contains the peer. This is used for hotspot downstream interfaces that Android
 * exposes through NetworkInterface but not as a ConnectivityManager Network.
 */
internal class LocalAddressSocketFactory(
    private val localAddress: Inet4Address
) : javax.net.SocketFactory() {
    override fun createSocket(): java.net.Socket =
        java.net.Socket().apply {
            bind(java.net.InetSocketAddress(localAddress, 0))
        }

    override fun createSocket(host: String, port: Int): java.net.Socket =
        createSocket().apply { connect(java.net.InetSocketAddress(host, port)) }

    override fun createSocket(
        host: String,
        port: Int,
        localHost: InetAddress,
        localPort: Int
    ): java.net.Socket =
        java.net.Socket().apply {
            bind(java.net.InetSocketAddress(localHost, localPort))
            connect(java.net.InetSocketAddress(host, port))
        }

    override fun createSocket(address: InetAddress, port: Int): java.net.Socket =
        java.net.Socket().apply {
            bind(java.net.InetSocketAddress(localAddress, 0))
            connect(java.net.InetSocketAddress(address, port))
        }

    override fun createSocket(
        address: InetAddress,
        port: Int,
        localAddress: InetAddress,
        localPort: Int
    ): java.net.Socket =
        java.net.Socket().apply {
            bind(java.net.InetSocketAddress(localAddress, localPort))
            connect(java.net.InetSocketAddress(address, port))
        }
}
