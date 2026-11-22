package com.workofaditya.scinet

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ThreadLocalRandom
import java.util.concurrent.atomic.AtomicLong

/**
 * The single owner of connection attempts for each peer.
 *
 * Every attempt gets a token. Once another attempt takes ownership, callbacks
 * carrying the old token can no longer change or release the peer's state.
 */
internal class PeerSessionRegistry {
    enum class State { DISCOVERED, CONNECTING, CONNECTED, BACKOFF }
    enum class Direction { INBOUND, OUTBOUND }

    data class Session(
        val peerId: String,
        val token: Long,
        val direction: Direction,
        val state: State,
        val changedAt: Long,
        val failures: Int = 0,
        val retryAt: Long = 0L
    )

    private val sessions = ConcurrentHashMap<String, Session>()
    private val tokens = AtomicLong()

    companion object {
        /**
         * The lower ID is the only side allowed to open a socket. This gives
         * both devices the same answer even when discovery arrives at different
         * times or both devices see each other simultaneously.
         */
        fun shouldInitiate(localId: String, remoteId: String): Boolean =
            localId.isNotBlank() && remoteId.isNotBlank() && localId < remoteId
    }

    fun claim(peerId: String, direction: Direction): Session? {
        if (peerId.isBlank()) return null

        while (true) {
            val now = System.currentTimeMillis()
            val current = sessions[peerId]
            if (current != null) {
                when (current.state) {
                    State.CONNECTING, State.CONNECTED -> return null
                    State.BACKOFF -> if (now < current.retryAt) return null
                    State.DISCOVERED -> Unit
                }
            }

            val next = Session(
                peerId = peerId,
                token = tokens.incrementAndGet(),
                direction = direction,
                state = State.CONNECTING,
                changedAt = now,
                failures = current?.failures ?: 0
            )

            if (current == null) {
                if (sessions.putIfAbsent(peerId, next) == null) return next
            } else if (sessions.replace(peerId, current, next)) {
                return next
            }
        }
    }

    fun markDiscovered(peerId: String): Boolean {
        if (peerId.isBlank()) return false
        while (true) {
            val current = sessions[peerId]
            if (current != null && current.state != State.DISCOVERED) return false
            val discovered = Session(
                peerId = peerId,
                token = current?.token ?: tokens.incrementAndGet(),
                direction = Direction.OUTBOUND,
                state = State.DISCOVERED,
                changedAt = System.currentTimeMillis(),
                failures = current?.failures ?: 0
            )
            if (current == null) {
                if (sessions.putIfAbsent(peerId, discovered) == null) return true
            } else if (sessions.replace(peerId, current, discovered)) {
                return true
            }
        }
    }

    fun forget(peerId: String): Boolean {
        var removed = false
        sessions.computeIfPresent(peerId) { _, current ->
            if (current.state == State.DISCOVERED || current.state == State.BACKOFF) {
                removed = true
                null
            } else {
                current
            }
        }
        return removed
    }

    /**
     * An inbound connection may replace an unfinished outbound attempt only
     * after the caller has applied the deterministic ID arbitration rule.
     */
    fun takeOver(peerId: String, direction: Direction): Session? {
        if (peerId.isBlank()) return null

        val next = Session(
            peerId = peerId,
            token = tokens.incrementAndGet(),
            direction = direction,
            state = State.CONNECTING,
            changedAt = System.currentTimeMillis()
        )

        while (true) {
            val current = sessions[peerId]
            if (current == null) {
                if (sessions.putIfAbsent(peerId, next) == null) return next
                continue
            }
            if (current.state == State.CONNECTED ||
                (current.state == State.CONNECTING && current.direction == Direction.INBOUND)
            ) return null
            if (sessions.replace(peerId, current, next)) return next
        }
    }

    fun markConnected(session: Session): Boolean {
        while (true) {
            val current = sessions[session.peerId] ?: return false
            if (current.token != session.token) return false
            if (current.state == State.CONNECTED) return true
            val connected = current.copy(
                state = State.CONNECTED,
                changedAt = System.currentTimeMillis(),
                failures = 0,
                retryAt = 0L
            )
            if (sessions.replace(session.peerId, current, connected)) return true
        }
    }

    /**
     * Records a failed attempt and returns its bounded retry delay.
     * Backoff grows from roughly one second to thirty seconds, with a small
     * jitter so a group of peers does not retry in lockstep.
     */
    fun markBackoff(session: Session): Long {
        while (true) {
            val current = sessions[session.peerId] ?: return 0L
            if (current.token != session.token) return 0L

            val failures = (current.failures + 1).coerceAtMost(10)
            val baseDelay = (1_000L shl (failures - 1).coerceAtMost(5)).coerceAtMost(30_000L)
            val jitter = ThreadLocalRandom.current().nextLong((baseDelay / 5L).coerceAtLeast(1L))
            val retryDelay = (baseDelay - baseDelay / 10L + jitter).coerceAtMost(30_000L)
            val now = System.currentTimeMillis()
            val backoff = current.copy(
                state = State.BACKOFF,
                changedAt = now,
                failures = failures,
                retryAt = now + retryDelay
            )
            if (sessions.replace(session.peerId, current, backoff)) return retryDelay
        }
    }

    fun isCurrent(session: Session): Boolean =
        sessions[session.peerId]?.token == session.token

    fun release(session: Session): Boolean {
        while (true) {
            val current = sessions[session.peerId] ?: return false
            if (current.token != session.token) return false
            if (sessions.remove(session.peerId, current)) return true
        }
    }

    fun invalidate(peerId: String): Session? = sessions.remove(peerId)

    fun invalidateAll() {
        sessions.clear()
    }

    fun current(peerId: String): Session? = sessions[peerId]

    fun connected(peerId: String): Boolean =
        sessions[peerId]?.state == State.CONNECTED

    fun snapshot(): Map<String, Session> = sessions.toMap()
}
