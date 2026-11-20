package com.workofaditya.scinet

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Process
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

internal data class RadioUiState(
    val broadcasting: Boolean = false,
    val activePeerId: String? = null,
    val waitingPeerId: String? = null,
    val incomingRequestPeerId: String? = null,
    val receivingBroadcastFrom: String? = null
)

/**
 * Low-latency, local-network voice transport.
 *
 * Audio is sent as 16 kHz mono PCM in small WebSocket binary frames. Broadcast
 * frames carry a source and sequence number so they can be relayed through the
 * mesh without looping forever. One-to-one frames are never relayed.
 */
internal object RadioManager {
    private const val SAMPLE_RATE = 16_000
    private const val FRAME_BYTES = 640 // 20 ms of mono PCM16 at 16 kHz.
    private const val MAGIC = 0x534E5241 // "SNRA"
    private const val BROADCAST_TTL = 6
    private const val RECEIVE_TIMEOUT_MS = 1_600L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sequence = AtomicLong(0L)
    private val lastSequences = ConcurrentHashMap<String, Long>()
    private val stateFlow = MutableStateFlow(RadioUiState())
    private val playbackQueue = Channel<ByteArray>(
        capacity = 12,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    private var playbackJob: Job? = null
    val state: StateFlow<RadioUiState> = stateFlow

    @Volatile private var appContext: Context? = null
    @Volatile var radioModeEnabled: Boolean = false
        private set

    private val sessionLock = Any()
    private val playbackLock = Any()
    @Volatile private var activeTargetId: String? = null
    @Volatile private var activeStreamId: String = UUID.randomUUID().toString()
    private var captureJob: Job? = null
    private var linkRefreshJob: Job? = null
    private var receiveMonitorJob: Job? = null
    private var recorder: AudioRecord? = null
    private var player: AudioTrack? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var audioManager: AudioManager? = null
    private var previousAudioMode = AudioManager.MODE_NORMAL
    private var previousSpeakerphone = false
    private var audioRouteConfigured = false
    @Volatile private var lastBroadcastAt = 0L
    @Volatile private var lastBroadcastSource: String? = null

    private data class AudioPacket(
        val broadcast: Boolean,
        val ttl: Int,
        val sequence: Long,
        val sourceId: String,
        val targetId: String,
        val streamId: String,
        val pcm: ByteArray
    ) {
        fun encode(): ByteArray {
            val source = sourceId.toByteArray(Charsets.UTF_8)
            val target = targetId.toByteArray(Charsets.UTF_8)
            val stream = streamId.toByteArray(Charsets.UTF_8)
            if (source.isEmpty() || source.size > 64 || target.size > 64 || stream.isEmpty() || stream.size > 64) {
                return ByteArray(0)
            }
            return ByteBuffer.allocate(4 + 1 + 1 + 8 + 1 + source.size + 1 + target.size + 1 + stream.size + pcm.size)
                .order(ByteOrder.BIG_ENDIAN)
                .putInt(MAGIC)
                .put(if (broadcast) 1.toByte() else 0.toByte())
                .put(ttl.coerceIn(0, BROADCAST_TTL).toByte())
                .putLong(sequence)
                .put(source.size.toByte())
                .put(source)
                .put(target.size.toByte())
                .put(target)
                .put(stream.size.toByte())
                .put(stream)
                .put(pcm)
                .array()
        }
    }

    fun initialize(context: Context) {
        appContext = context.applicationContext
        if (playbackJob?.isActive != true) {
            playbackJob = scope.launch(Dispatchers.IO) {
                for (pcm in playbackQueue) {
                    if (isActive) playPcm(pcm)
                }
            }
        }
        if (receiveMonitorJob?.isActive == true) return
        receiveMonitorJob = scope.launch {
            while (isActive) {
                if (lastBroadcastAt > 0L && System.currentTimeMillis() - lastBroadcastAt > RECEIVE_TIMEOUT_MS) {
                    lastBroadcastAt = 0L
                    lastBroadcastSource = null
                    stateFlow.update { it.copy(receivingBroadcastFrom = null) }
                    if (activeTargetId == null) releasePlaybackOnly()
                }
                delay(250L)
            }
        }
    }

    fun setRadioMode(enabled: Boolean) {
        radioModeEnabled = enabled
        if (!enabled) {
            stateFlow.value.incomingRequestPeerId?.let(::rejectIncomingRequest)
            cancelPendingRequest()
            stopSession(notifyRemote = true)
            stateFlow.update { it.copy(waitingPeerId = null, incomingRequestPeerId = null) }
        }
    }

    fun toggleBroadcast(): Boolean {
        if (!radioModeEnabled) return false
        if (stateFlow.value.broadcasting) {
            stopSession(notifyRemote = false)
            return true
        }
        if (stateFlow.value.activePeerId != null || stateFlow.value.waitingPeerId != null || stateFlow.value.incomingRequestPeerId != null) return false
        // Broadcasting is a local microphone session, not a peer-count-dependent call.
        // Frames are sent to whoever is connected now and to peers that join later.
        return startAudioSession(targetPeerId = null)
    }

    fun requestConversation(peerId: String): Boolean {
        if (!radioModeEnabled || peerId.isBlank() || !PeerNetworkState.isRadioCapable(peerId)) return false
        if (activeTargetId != null || stateFlow.value.waitingPeerId != null || stateFlow.value.incomingRequestPeerId != null) return false
        if (!sendControl(peerId, "request")) return false
        stateFlow.update { it.copy(waitingPeerId = peerId, incomingRequestPeerId = null) }
        return true
    }

    fun acceptIncomingRequest(peerId: String): Boolean {
        if (stateFlow.value.incomingRequestPeerId != peerId) return false
        if (!startAudioSession(peerId)) {
            sendControl(peerId, "reject")
            stateFlow.update { it.copy(incomingRequestPeerId = null) }
            return false
        }
        stateFlow.update { it.copy(incomingRequestPeerId = null) }
        if (!sendControl(peerId, "accept")) {
            stopSession(notifyRemote = false)
            return false
        }
        return true
    }

    fun rejectIncomingRequest(peerId: String) {
        if (peerId.isNotBlank()) sendControl(peerId, "reject")
        stateFlow.update {
            if (it.incomingRequestPeerId == peerId) it.copy(incomingRequestPeerId = null) else it
        }
    }

    fun stopCurrentSession() {
        cancelPendingRequest()
        stateFlow.value.incomingRequestPeerId?.let(::rejectIncomingRequest)
        stopSession(notifyRemote = true)
    }

    private fun cancelPendingRequest() {
        val waitingPeerId = stateFlow.value.waitingPeerId ?: return
        sendControl(waitingPeerId, "cancel")
        stateFlow.update { it.copy(waitingPeerId = null) }
    }

    fun onPeerDisconnected(peerId: String) {
        if (stateFlow.value.broadcasting) {
            PeerNetworkState.publishRadioLinkState(
                PeerNetworkState.localDeviceId, peerId, false, "broadcast"
            )
        }
        if (activeTargetId == peerId ||
            stateFlow.value.waitingPeerId == peerId ||
            stateFlow.value.incomingRequestPeerId == peerId
        ) {
            stopSession(notifyRemote = false)
            stateFlow.update {
                it.copy(
                    waitingPeerId = if (it.waitingPeerId == peerId) null else it.waitingPeerId,
                    incomingRequestPeerId = if (it.incomingRequestPeerId == peerId) null else it.incomingRequestPeerId
                )
            }
        }
    }

    fun onNetworkServiceDestroyed() {
        synchronized(sessionLock) {
            activeTargetId = null
            releaseAudioResourcesLocked()
            linkRefreshJob?.cancel()
            linkRefreshJob = null
            stateFlow.value = RadioUiState()
        }
    }

    fun handleControl(peerId: String, message: JSONObject) {
        when (message.optString("action")) {
            "request" -> {
                val state = stateFlow.value
                if (!PeerNetworkState.isRadioCapable(peerId) || activeTargetId != null ||
                    state.broadcasting || state.activePeerId != null ||
                    state.waitingPeerId != null || state.incomingRequestPeerId != null
                ) {
                    sendControl(peerId, "reject")
                } else {
                    stateFlow.update { it.copy(incomingRequestPeerId = peerId) }
                }
            }
            "accept" -> {
                if (stateFlow.value.waitingPeerId == peerId) {
                    stateFlow.update { it.copy(waitingPeerId = null) }
                    if (!startAudioSession(peerId)) sendControl(peerId, "end")
                } else {
                    sendControl(peerId, "end")
                }
            }
            "reject" -> {
                stateFlow.update {
                    if (it.waitingPeerId == peerId) it.copy(waitingPeerId = null) else it
                }
            }
            "cancel" -> {
                stateFlow.update {
                    if (it.incomingRequestPeerId == peerId) it.copy(incomingRequestPeerId = null) else it
                }
            }
            "end" -> {
                if (activeTargetId == peerId) stopSession(notifyRemote = false)
            }
        }
    }

    private fun sendControl(peerId: String, action: String): Boolean =
        PeerNetworkState.sendPeerMessage(
            peerId,
            JSONObject()
                .put("type", "radio_control")
                .put("action", action)
                .put("sessionId", sessionId(peerId))
                .toString()
        )

    private fun sessionId(peerId: String): String =
        listOf(PeerNetworkState.localDeviceId, peerId).sorted().joinToString(":")

    private fun startAudioSession(targetPeerId: String?): Boolean {
        val context = appContext ?: return false
        synchronized(sessionLock) {
            releaseAudioResourcesLocked()

            val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioManager = manager
            previousAudioMode = manager.mode
            previousSpeakerphone = manager.isSpeakerphoneOn
            manager.mode = AudioManager.MODE_IN_COMMUNICATION
            manager.isSpeakerphoneOn = true
            audioRouteConfigured = true

            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build()
            val outputFormat = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            val recordBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(FRAME_BYTES * 4)
            val trackBuffer = AudioTrack.getMinBufferSize(
                SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(FRAME_BYTES * 8)

            val newRecorder = runCatching {
                AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(recordBuffer)
                    .build()
            }.getOrNull()
            if (newRecorder == null || newRecorder.state != AudioRecord.STATE_INITIALIZED) {
                newRecorder?.release()
                restoreAudioRouteLocked()
                return false
            }

            val newPlayer = createPlayer(outputFormat, trackBuffer)
            if (newPlayer == null) {
                newRecorder.release()
                restoreAudioRouteLocked()
                return false
            }

            recorder = newRecorder
            player = newPlayer
            echoCanceler = if (AcousticEchoCanceler.isAvailable()) {
                runCatching { AcousticEchoCanceler.create(newRecorder.audioSessionId)?.apply { enabled = true } }.getOrNull()
            } else null

            activeTargetId = targetPeerId
            activeStreamId = UUID.randomUUID().toString()
            lastBroadcastAt = 0L
            lastBroadcastSource = null
            stateFlow.value = if (targetPeerId == null) {
                RadioUiState(broadcasting = true)
            } else {
                RadioUiState(activePeerId = targetPeerId)
            }

            runCatching { newRecorder.startRecording() }.onFailure {
                releaseAudioResourcesLocked()
                activeTargetId = null
                stateFlow.value = RadioUiState()
                return false
            }

            captureJob = scope.launch(Dispatchers.IO) {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
                val buffer = ByteArray(FRAME_BYTES)
                try {
                    while (isActive && activeTargetId == targetPeerId) {
                        val count = newRecorder.read(buffer, 0, buffer.size, AudioRecord.READ_BLOCKING)
                        if (count > 0) {
                            sendAudioFrame(targetPeerId, buffer.copyOf(count))
                        } else if (count == AudioRecord.ERROR_DEAD_OBJECT || count == AudioRecord.ERROR_INVALID_OPERATION) {
                            break
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    stopSession(notifyRemote = true)
                }
            }
            startLinkRefresh(targetPeerId)
            runCatching { updateRadioMicrophoneForeground(context, true) }
        }
        return true
    }

    private fun sendAudioFrame(targetPeerId: String?, pcm: ByteArray) {
        val sourceId = PeerNetworkState.localDeviceId
        if (sourceId.isBlank() || pcm.isEmpty()) return
        val next = sequence.incrementAndGet()
        val packet = AudioPacket(
            broadcast = targetPeerId == null,
            ttl = if (targetPeerId == null) BROADCAST_TTL else 0,
            sequence = next,
            sourceId = sourceId,
            targetId = targetPeerId.orEmpty(),
            streamId = activeStreamId,
            pcm = pcm
        ).encode()
        if (packet.isEmpty()) return
        if (targetPeerId == null) {
            PeerNetworkState.broadcastRadioAudio(packet)
        } else {
            PeerNetworkState.sendRadioAudio(targetPeerId, packet)
        }
    }

    fun handleIncomingAudio(fromPeerId: String, bytes: ByteArray) {
        if (!PeerNetworkState.isRadioCapable(fromPeerId)) return
        val packet = decodePacket(bytes) ?: return
        if (!packet.broadcast && packet.sourceId != fromPeerId) return
        if (packet.sourceId == PeerNetworkState.localDeviceId) return
        val sequenceKey = "${packet.sourceId}:${packet.streamId}"
        val previous = lastSequences[sequenceKey]
        if (previous != null && packet.sequence <= previous) return
        lastSequences[sequenceKey] = packet.sequence
        if (lastSequences.size > 512) {
            lastSequences.keys.take(128).forEach { key ->
                if (key != sequenceKey) lastSequences.remove(key)
            }
        }

        if (packet.broadcast) {
            if (packet.ttl > 0) {
                val relay = packet.copy(ttl = packet.ttl - 1).encode()
                PeerNetworkState.broadcastRadioAudioExcept(fromPeerId, relay)
            }
            lastBroadcastAt = System.currentTimeMillis()
            lastBroadcastSource = packet.sourceId
            stateFlow.update { it.copy(receivingBroadcastFrom = packet.sourceId) }
            playbackQueue.trySend(packet.pcm)
        } else if (
            packet.targetId == PeerNetworkState.localDeviceId &&
            stateFlow.value.activePeerId == packet.sourceId
        ) {
            playbackQueue.trySend(packet.pcm)
        }
    }

    private fun decodePacket(bytes: ByteArray): AudioPacket? = runCatching {
        if (bytes.size < 16 || bytes.size > 4_096) return null
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        if (buffer.int != MAGIC) return null
        val broadcastFlag = buffer.get().toInt()
        if (broadcastFlag !in 0..1) return null
        val broadcast = broadcastFlag == 1
        val ttl = buffer.get().toInt() and 0xff
        if (ttl > BROADCAST_TTL || (!broadcast && ttl != 0)) return null
        val frameSequence = buffer.long
        if (frameSequence <= 0L) return null
        val sourceLength = buffer.get().toInt() and 0xff
        if (sourceLength !in 1..64 || buffer.remaining() < sourceLength + 1) return null
        val sourceBytes = ByteArray(sourceLength)
        buffer.get(sourceBytes)
        val source = sourceBytes.toString(Charsets.UTF_8)
        if (source.isBlank()) return null
        val targetLength = buffer.get().toInt() and 0xff
        if (targetLength > 64 || buffer.remaining() < targetLength) return null
        val targetBytes = ByteArray(targetLength)
        buffer.get(targetBytes)
        val target = targetBytes.toString(Charsets.UTF_8)
        val streamLength = buffer.get().toInt() and 0xff
        if (streamLength !in 1..64 || buffer.remaining() < streamLength) return null
        val streamBytes = ByteArray(streamLength)
        buffer.get(streamBytes)
        val streamId = streamBytes.toString(Charsets.UTF_8)
        if (streamId.isBlank() || buffer.remaining() <= 0) return null
        val pcm = ByteArray(buffer.remaining())
        if (pcm.isEmpty() || pcm.size > FRAME_BYTES || pcm.size % 2 != 0) return null
        if (broadcast && target.isNotEmpty()) return null
        if (!broadcast && target.isBlank()) return null
        buffer.get(pcm)
        AudioPacket(broadcast, ttl, frameSequence, source, target, streamId, pcm)
    }.getOrNull()

    private fun createPlayer(format: AudioFormat, bufferSize: Int): AudioTrack? =
        runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
                .also { track ->
                    if (track.state != AudioTrack.STATE_INITIALIZED) {
                        track.release()
                        throw IllegalStateException("Audio output is unavailable")
                    }
                    track.play()
                }
        }.getOrNull()

    private fun playPcm(pcm: ByteArray) {
        val context = appContext ?: return
        synchronized(playbackLock) {
            var current = player
            if (current == null || current.state != AudioTrack.STATE_INITIALIZED) {
                val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                if (!audioRouteConfigured) {
                    previousAudioMode = manager.mode
                    previousSpeakerphone = manager.isSpeakerphoneOn
                    manager.mode = AudioManager.MODE_IN_COMMUNICATION
                    manager.isSpeakerphoneOn = true
                    audioManager = manager
                    audioRouteConfigured = true
                }
                val format = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
                val bufferSize = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(FRAME_BYTES * 8)
                current = createPlayer(format, bufferSize) ?: return
                player = current
            }
            runCatching { current.write(pcm, 0, pcm.size, AudioTrack.WRITE_BLOCKING) }
        }
    }

    private fun startLinkRefresh(targetPeerId: String?) {
        linkRefreshJob?.cancel()
        linkRefreshJob = scope.launch {
            while (isActive && activeTargetId == targetPeerId) {
                if (targetPeerId == null) {
                    PeerNetworkState.radioCapablePeerIds().forEach { peerId ->
                        PeerNetworkState.publishRadioLinkState(PeerNetworkState.localDeviceId, peerId, true, "broadcast")
                    }
                } else {
                    PeerNetworkState.publishRadioLinkState(PeerNetworkState.localDeviceId, targetPeerId, true, "conversation")
                }
                delay(2_000L)
            }
        }
    }

    private fun stopSession(notifyRemote: Boolean) {
        synchronized(sessionLock) {
            val target = activeTargetId
            if (target != null) {
                if (notifyRemote) sendControl(target, "end")
                PeerNetworkState.publishRadioLinkState(
                    PeerNetworkState.localDeviceId, target, false, "conversation"
                )
            } else if (stateFlow.value.broadcasting) {
                PeerNetworkState.radioCapablePeerIds().forEach { peerId ->
                    PeerNetworkState.publishRadioLinkState(
                        PeerNetworkState.localDeviceId, peerId, false, "broadcast"
                    )
                }
            }
            activeTargetId = null
            releaseAudioResourcesLocked()
            appContext?.let { context ->
                runCatching { updateRadioMicrophoneForeground(context, false) }
            }
            linkRefreshJob?.cancel()
            linkRefreshJob = null
            stateFlow.value = RadioUiState(
                waitingPeerId = stateFlow.value.waitingPeerId,
                incomingRequestPeerId = stateFlow.value.incomingRequestPeerId
            )
        }
    }

    private fun releaseAudioResourcesLocked() {
        captureJob?.cancel()
        captureJob = null
        recorder?.let { runCatching { if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) it.stop() }; runCatching { it.release() } }
        recorder = null
        echoCanceler?.let { runCatching { it.enabled = false }; runCatching { it.release() } }
        echoCanceler = null
        synchronized(playbackLock) {
            player?.let { runCatching { if (it.playState == AudioTrack.PLAYSTATE_PLAYING) it.stop() }; runCatching { it.release() } }
            player = null
        }
        restoreAudioRouteLocked()
    }

    private fun releasePlaybackOnly() {
        synchronized(sessionLock) {
            if (activeTargetId != null || stateFlow.value.broadcasting) return
            synchronized(playbackLock) {
                player?.let { runCatching { if (it.playState == AudioTrack.PLAYSTATE_PLAYING) it.stop() }; runCatching { it.release() } }
                player = null
            }
            restoreAudioRouteLocked()
        }
    }

    private fun restoreAudioRouteLocked() {
        if (!audioRouteConfigured) return
        audioManager?.let { manager ->
            runCatching { manager.isSpeakerphoneOn = previousSpeakerphone }
            runCatching { manager.mode = previousAudioMode }
        }
        audioManager = null
        audioRouteConfigured = false
    }
}
