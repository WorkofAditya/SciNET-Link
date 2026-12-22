package com.workofaditya.scinet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class LocalNetworkScannerTest {
    @Test
    fun scansPrivateSlash24AndExcludesTheLocalAddress() {
        val subnet = LocalIpv4Subnet(
            localAddress = InetAddress.getByName("192.168.1.20") as java.net.Inet4Address,
            prefixLength = 24,
            network = null,
            source = "test"
        )

        val hosts = subnet.peerAddresses().map { it.hostAddress }.toList()

        assertEquals(253, hosts.size)
        assertTrue("192.168.1.20" !in hosts)
        assertTrue("192.168.1.1" in hosts)
        assertTrue("192.168.1.254" in hosts)
    }

    @Test
    fun recognizesOnlyPeersOnTheLocalSubnet() {
        val subnet = LocalIpv4Subnet(
            localAddress = InetAddress.getByName("192.168.1.20") as java.net.Inet4Address,
            prefixLength = 24,
            network = null,
            source = "test"
        )

        assertTrue(subnet.contains(InetAddress.getByName("192.168.1.88") as java.net.Inet4Address))
        assertTrue(!subnet.contains(InetAddress.getByName("192.168.2.88") as java.net.Inet4Address))
    }

    @Test
    fun skipsSubnetsLargerThanTheBoundedScanLimit() {
        val subnet = LocalIpv4Subnet(
            localAddress = InetAddress.getByName("10.0.0.12") as java.net.Inet4Address,
            prefixLength = 16,
            network = null,
            source = "test"
        )

        assertTrue(subnet.peerAddresses().none())
    }

    @Test
    fun doesNotScanPointToPointSubnets() {
        val subnet = LocalIpv4Subnet(
            localAddress = InetAddress.getByName("192.168.1.1") as java.net.Inet4Address,
            prefixLength = 31,
            network = null,
            source = "test"
        )

        assertTrue(subnet.peerAddresses().none())
    }
}
