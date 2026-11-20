package com.workofaditya.scinet

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Owns the lifecycle of a single peer connection.
 *
 * The token returned by claim() belongs to that attempt. A later attempt can
 * replace it, and callbacks from the old attempt can only release their own token.
 */
internal class PeerSessionRegistry {
    enum class State { DISCOVERED, CONNECTING, CONNECTED, BACKOFF }

    data class Session(
        val peerId: String,
        val token: Long,
        val state: State,
        val changedAt: Long
    )

    private val sessions = ConcurrentHashMap<String, Session>()
    private val tokens = AtomicLong()

    fun claim(peerId: String, state: State = State.CONNECTING): Session? {
        if (peerId.isBlank()) return null
        val next = Session(peerId, tokens.incrementAndGet(), state, System.currentTimeMillis())
        while (true) {
            val current = sessions[peerId]
            if (current?.state == State.CONNECTED) return null
            if (current?.state == State.CONNECTING) return null
            if (current == null) {
                if (sessions.putIfAbsent(peerId, next) == null) return next
            } else if (sessions.replace(peerId, current, next)) {
                return next
            }
        }
    }

    /**
     * Take over a pending outbound attempt when deterministic arbitration chooses
     * the inbound socket. The old attempt's token can no longer change this entry.
     */
    fun takeOver(peerId: String, state: State = State.CONNECTING): Session? {
        if (peerId.isBlank()) return null
        val next = Session(peerId, tokens.incrementAndGet(), state, System.currentTimeMillis())
        while (true) {
            val current = sessions[peerId]
            if (current == null) {
                if (sessions.putIfAbsent(peerId, next) == null) return next
                continue
            }
            if (current.state == State.CONNECTED) return null
            if (sessions.replace(peerId, current, next)) return next
        }
    }

    fun markConnected(session: Session): Boolean {
        val connected = session.copy(state = State.CONNECTED, changedAt = System.currentTimeMillis())
        return sessions.replace(session.peerId, session, connected)
    }

    fun markBackoff(session: Session): Boolean {
        val backoff = session.copy(state = State.BACKOFF, changedAt = System.currentTimeMillis())
        return sessions.replace(session.peerId, session, backoff)
    }

    fun release(session: Session): Boolean = sessions.remove(session.peerId, session)

    fun current(peerId: String): Session? = sessions[peerId]

    fun connected(peerId: String): Boolean = sessions[peerId]?.state == State.CONNECTED

    fun snapshot(): Map<String, Session> = sessions.toMap()
}
