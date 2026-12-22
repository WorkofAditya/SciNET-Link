package com.workofaditya.scinet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class PeerSessionRegistryTest {
    @Test
    fun lowerDeviceIdWinsOnlyAsTheSimultaneousDialTieBreaker() {
        assertTrue(PeerSessionRegistry.prefersOutboundOnSimultaneousDial("a-device", "b-device"))
        assertFalse(PeerSessionRegistry.prefersOutboundOnSimultaneousDial("b-device", "a-device"))
        assertFalse(PeerSessionRegistry.prefersOutboundOnSimultaneousDial("same", "same"))
        assertFalse(PeerSessionRegistry.prefersOutboundOnSimultaneousDial("", "remote"))
    }

    @Test
    fun repeatedDiscoveryDoesNotReplaceTheFirstDiscoveryRecord() {
        val registry = PeerSessionRegistry()
        assertTrue(registry.markDiscovered("peer-1"))
        val firstDiscovery = registry.current("peer-1")

        assertFalse(registry.markDiscovered("peer-1"))
        assertEquals(firstDiscovery, registry.current("peer-1"))
    }

    @Test
    fun discoveryIsTrackedWithoutOverwritingAnActiveSession() {
        val registry = PeerSessionRegistry()
        assertTrue(registry.markDiscovered("peer-1"))
        assertEquals(PeerSessionRegistry.State.DISCOVERED, registry.current("peer-1")?.state)

        val attempt = registry.claim("peer-1", PeerSessionRegistry.Direction.OUTBOUND)!!
        assertFalse(registry.markDiscovered("peer-1"))
        assertEquals(PeerSessionRegistry.State.CONNECTING, registry.current("peer-1")?.state)
        assertTrue(registry.release(attempt))
        assertTrue(registry.markDiscovered("peer-1"))
        assertTrue(registry.forget("peer-1"))
    }

    @Test
    fun connectedTransitionIsIdempotentForTheCurrentOwner() {
        val registry = PeerSessionRegistry()
        val session = registry.claim("peer-1", PeerSessionRegistry.Direction.OUTBOUND)!!
        assertTrue(registry.markConnected(session))
        assertTrue(registry.markConnected(session))
    }

    @Test
    fun onlyOneConcurrentAttemptCanOwnAPeer() {
        val registry = PeerSessionRegistry()
        val executor = Executors.newFixedThreadPool(12)
        try {
            val attempts = (1..48).map {
                Callable { registry.claim("peer-1", PeerSessionRegistry.Direction.OUTBOUND) }
            }
            val winners = executor.invokeAll(attempts).mapNotNull { it.get() }
            assertEquals(1, winners.size)
            assertEquals(winners.single().token, registry.current("peer-1")?.token)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun takeoverMakesOldCallbacksHarmless() {
        val registry = PeerSessionRegistry()
        val outbound = registry.claim("peer-1", PeerSessionRegistry.Direction.OUTBOUND)
        assertNotNull(outbound)

        val inbound = registry.takeOver("peer-1", PeerSessionRegistry.Direction.INBOUND)
        assertNotNull(inbound)
        assertFalse(registry.isCurrent(outbound!!))
        assertFalse(registry.markConnected(outbound))
        assertFalse(registry.release(outbound))
        assertTrue(registry.isCurrent(inbound!!))
    }

    @Test
    fun invalidatedSessionCannotChangeOrReleaseANewSession() {
        val registry = PeerSessionRegistry()
        val stale = registry.claim("peer-1", PeerSessionRegistry.Direction.OUTBOUND)!!
        assertEquals(stale, registry.invalidate("peer-1"))

        val current = registry.claim("peer-1", PeerSessionRegistry.Direction.OUTBOUND)!!
        assertFalse(registry.markConnected(stale))
        assertEquals(0L, registry.markBackoff(stale))
        assertFalse(registry.release(stale))
        assertTrue(registry.isCurrent(current))
    }

    @Test
    fun secondInboundHandshakeCannotReplaceTheFirstOne() {
        val registry = PeerSessionRegistry()
        val first = registry.takeOver("peer-1", PeerSessionRegistry.Direction.INBOUND)!!
        assertNull(registry.takeOver("peer-1", PeerSessionRegistry.Direction.INBOUND))
        assertTrue(registry.isCurrent(first))
    }

    @Test
    fun connectedSessionCannotBeTakenOver() {
        val registry = PeerSessionRegistry()
        val session = registry.claim("peer-1", PeerSessionRegistry.Direction.OUTBOUND)!!
        assertTrue(registry.markConnected(session))
        assertNull(registry.takeOver("peer-1", PeerSessionRegistry.Direction.INBOUND))
        assertEquals(PeerSessionRegistry.State.CONNECTED, registry.current("peer-1")?.state)
    }

    @Test
    fun staleSessionCannotReleaseReplacement() {
        val registry = PeerSessionRegistry()
        val first = registry.claim("peer-1", PeerSessionRegistry.Direction.OUTBOUND)!!
        val replacement = registry.takeOver("peer-1", PeerSessionRegistry.Direction.INBOUND)!!
        assertFalse(registry.release(first))
        assertTrue(registry.release(replacement))
        assertNull(registry.current("peer-1"))
    }

    @Test
    fun failedAttemptsUseIncreasingBoundedBackoff() {
        val registry = PeerSessionRegistry()
        val session = registry.claim("peer-1", PeerSessionRegistry.Direction.OUTBOUND)!!
        val firstDelay = registry.markBackoff(session)
        assertNotNull(registry.current("peer-1"))
        assertEquals(PeerSessionRegistry.State.BACKOFF, registry.current("peer-1")?.state)
        assertNull(registry.claim("peer-1", PeerSessionRegistry.Direction.OUTBOUND))

        val secondDelay = registry.markBackoff(session)
        assertTrue(secondDelay > firstDelay)
        assertTrue(secondDelay <= 30_000L)
        assertTrue(registry.current("peer-1")!!.retryAt > registry.current("peer-1")!!.changedAt)
    }
}
