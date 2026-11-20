package com.workofaditya.scinet

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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
import kotlin.math.floor
import kotlin.math.roundToInt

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
 * Audio is captured as 24 kHz mono PCM16 and transported in 20 ms WebSocket
 * frames. A versioned 16 kHz fallback keeps older radio-capable peers working.
 * TCP/WebSocket preserves frame order while connected; application queues never
 * silently discard old audio. Broadcast frames are relayed with bounded TTL and
 * per-stream sequence deduplication. One-to-one frames are never relayed.
 */
internal object RadioManager {
    private const val SAMPLE_RATE = 24_000
    private const val LEGACY_SAMPLE_RATE = 16_000
    private const val FRAME_DURATION_MS = 20
    private const val FRAME_BYTES = SAMPLE_RATE / 1_000 * FRAME_DURATION_MS * 2
    private const val LEGACY_FRAME_BYTES = LEGACY_SAMPLE_RATE / 1_000 * FRAME_DURATION_MS * 2
    private const val MAGIC_V1 = 0x534E5241 // "SNRA", legacy 16 kHz frame.
    private const val MAGIC_V2 = 0x534E5242 // "SNRB", sample rate follows the magic.
    private const val BROADCAST_TTL = 6
    private const val RECEIVE_TIMEOUT_MS = 1_600L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sequence = AtomicLong(0L)
    private val lastSequences = ConcurrentHashMap<String, Long>()
    private val stateFlow = MutableStateFlow(RadioUiState())
    private data class PlaybackFrame(val sampleRate: Int, val pcm: ByteArray)
    private val playbackQueue = Channel<PlaybackFrame>(Channel.UNLIMITED)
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
    private var noiseSuppressor: NoiseSuppressor? = null
    private var automaticGainControl: AutomaticGainControl? = null
    private var audioManager: AudioManager? = null
    private var previousAudioMode = AudioManager.MODE_NORMAL
    private var previousSpeakerphone = false
    private var previousCommunicationDevice: AudioDeviceInfo? = null
    private var audioRouteConfigured = false
    private var proximitySensorManager: SensorManager? = null
    private var proximitySensor: Sensor? = null
    private var proximitySensorListener: SensorEventListener? = null
    @Volatile private var proximityNear = false
    @Volatile private var lastBroadcastAt = 0L
    @Volatile private var lastBroadcastSource: String? = null

    private data class AudioPacket(
        val broadcast: Boolean,
        val ttl: Int,
        val sequence: Long,
        val sourceId: String,
        val targetId: String,
        val streamId: String,
        val sampleRate: Int,
        val pcm: ByteArray
    ) {
        fun encode(): ByteArray {
            val source = sourceId.toByteArray(Charsets.UTF_8)
            val target = targetId.toByteArray(Charsets.UTF_8)
            val stream = streamId.toByteArray(Charsets.UTF_8)
            val highQuality = sampleRate == SAMPLE_RATE
            if (source.isEmpty() || source.size > 64 || target.size > 64 || stream.isEmpty() ||
                stream.size > 64 || (!highQuality && sampleRate != LEGACY_SAMPLE_RATE) || pcm.isEmpty()
            ) {
                return ByteArray(0)
            }
            val headerBytes = 4 + (if (highQuality) 4 else 0) + 1 + 1 + 8 +
                1 + source.size + 1 + target.size + 1 + stream.size
            val buffer = ByteBuffer.allocate(headerBytes + pcm.size).order(ByteOrder.BIG_ENDIAN)
            buffer.putInt(if (highQuality) MAGIC_V2 else MAGIC_V1)
            if (highQuality) buffer.putInt(sampleRate)
            buffer.put(if (broadcast) 1.toByte() else 0.toByte())
            buffer.put(ttl.coerceIn(0, BROADCAST_TTL).toByte())
            buffer.putLong(sequence)
            buffer.put(source.size.toByte())
            buffer.put(source)
            buffer.put(target.size.toByte())
            buffer.put(target)
            buffer.put(stream.size.toByte())
            buffer.put(stream)
            buffer.put(pcm)
            return buffer.array()
        }
    }

    fun initialize(context: Context) {
        appContext = context.applicationContext
        if (playbackJob?.isActive != true) {
            playbackJob = scope.launch(Dispatchers.IO) {
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
                for (frame in playbackQueue) {
                    if (isActive) playPcm(frame)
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
                    if (activeTargetId == null) {
                        clearPlaybackQueue()
                        releasePlaybackOnly()
                    }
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

            clearPlaybackQueue()
            configureAudioRouteLocked(context)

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

            val recordMinimum = AudioRecord.getMinBufferSize(
                SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            val recordBuffer = (recordMinimum.takeIf { it > 0 } ?: FRAME_BYTES * 2)
                .coerceAtLeast(FRAME_BYTES * 3)
            val trackMinimum = AudioTrack.getMinBufferSize(
                SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            val trackBuffer = (trackMinimum.takeIf { it > 0 } ?: FRAME_BYTES * 2)
                .coerceAtLeast(FRAME_BYTES * 2)

            val newRecorder = runCatching {
                AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(recordBuffer)
                    .setPerformanceMode(AudioRecord.PERFORMANCE_MODE_LOW_LATENCY)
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
                runCatching {
                    AcousticEchoCanceler.create(newRecorder.audioSessionId)?.apply { enabled = true }
                }.getOrNull()
            } else null
            noiseSuppressor = if (NoiseSuppressor.isAvailable()) {
                runCatching {
                    NoiseSuppressor.create(newRecorder.audioSessionId)?.apply { enabled = true }
                }.getOrNull()
            } else null
            automaticGainControl = if (AutomaticGainControl.isAvailable()) {
                runCatching {
                    AutomaticGainControl.create(newRecorder.audioSessionId)?.apply { enabled = true }
                }.getOrNull()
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
                val frame = ByteArray(FRAME_BYTES)
                var filledBytes = 0
                try {
                    while (isActive && activeTargetId == targetPeerId) {
                        val count = newRecorder.read(
                            frame, filledBytes, frame.size - filledBytes, AudioRecord.READ_BLOCKING
                        )
                        if (count > 0) {
                            filledBytes += count
                            if (filledBytes == FRAME_BYTES) {
                                sendAudioFrame(targetPeerId, frame.copyOf())
                                filledBytes = 0
                            }
                        } else if (count < 0) {
                            break
                        }
                    }
                    if (isActive && activeTargetId == targetPeerId) {
                        stopSession(notifyRemote = true)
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
        val peers = if (targetPeerId == null) {
            PeerNetworkState.radioCapablePeerIds()
        } else {
            setOf(targetPeerId)
        }
        if (peers.isEmpty()) return

        // One sequence identifies this captured audio interval for every peer,
        // including peers that receive a downsampled legacy-compatible copy.
        val frameSequence = sequence.incrementAndGet()
        for (peerId in peers) {
            val highQuality = PeerNetworkState.supportsHighQualityRadio(peerId)
            val peerSampleRate = if (highQuality) SAMPLE_RATE else LEGACY_SAMPLE_RATE
            val peerPcm = if (highQuality) pcm else {
                resamplePcm16(pcm, SAMPLE_RATE, LEGACY_SAMPLE_RATE)
            }
            val payload = AudioPacket(
                broadcast = targetPeerId == null,
                ttl = if (targetPeerId == null) BROADCAST_TTL else 0,
                sequence = frameSequence,
                sourceId = sourceId,
                targetId = targetPeerId.orEmpty(),
                streamId = activeStreamId,
                sampleRate = peerSampleRate,
                pcm = peerPcm
            ).encode()
            if (payload.isNotEmpty()) PeerNetworkState.sendRadioAudio(peerId, payload)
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
                val relayPacket = packet.copy(ttl = packet.ttl - 1)
                for (peerId in PeerNetworkState.radioCapablePeerIds()) {
                    if (peerId == fromPeerId) continue
                    val peerPacket = if (
                        relayPacket.sampleRate == SAMPLE_RATE &&
                        !PeerNetworkState.supportsHighQualityRadio(peerId)
                    ) {
                        relayPacket.copy(
                            sampleRate = LEGACY_SAMPLE_RATE,
                            pcm = resamplePcm16(relayPacket.pcm, SAMPLE_RATE, LEGACY_SAMPLE_RATE)
                        )
                    } else {
                        relayPacket
                    }
                    val relay = peerPacket.encode()
                    if (relay.isNotEmpty()) PeerNetworkState.sendRadioAudio(peerId, relay)
                }
            }
            lastBroadcastAt = System.currentTimeMillis()
            lastBroadcastSource = packet.sourceId
            stateFlow.update { it.copy(receivingBroadcastFrom = packet.sourceId) }
            playbackQueue.trySend(PlaybackFrame(packet.sampleRate, packet.pcm))
        } else if (
            packet.targetId == PeerNetworkState.localDeviceId &&
            stateFlow.value.activePeerId == packet.sourceId
        ) {
            playbackQueue.trySend(PlaybackFrame(packet.sampleRate, packet.pcm))
        }
    }

    private fun decodePacket(bytes: ByteArray): AudioPacket? = runCatching {
        if (bytes.size < 16 || bytes.size > 4_096) return null
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        val magic = buffer.int
        val sampleRate = when (magic) {
            MAGIC_V1 -> LEGACY_SAMPLE_RATE
            MAGIC_V2 -> {
                if (buffer.remaining() < 4) return null
                buffer.int.also {
                    if (it != SAMPLE_RATE) return null
                }
            }
            else -> return null
        }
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
        val maximumFrameBytes = if (sampleRate == SAMPLE_RATE) FRAME_BYTES else LEGACY_FRAME_BYTES
        if (pcm.isEmpty() || pcm.size > maximumFrameBytes || pcm.size % 2 != 0) return null
        if (broadcast && target.isNotEmpty()) return null
        if (!broadcast && target.isBlank()) return null
        buffer.get(pcm)
        AudioPacket(broadcast, ttl, frameSequence, source, target, streamId, sampleRate, pcm)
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
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .build()
                .also { track ->
                    if (track.state != AudioTrack.STATE_INITIALIZED) {
                        track.release()
                        throw IllegalStateException("Audio output is unavailable")
                    }
                    track.play()
                }
        }.getOrNull()

    private fun playPcm(frame: PlaybackFrame) {
        val context = appContext ?: return
        ensureAudioRoute(context)
        val pcm = if (frame.sampleRate == SAMPLE_RATE) {
            frame.pcm
        } else {
            resamplePcm16(frame.pcm, frame.sampleRate, SAMPLE_RATE)
        }
        if (pcm.isEmpty()) return

        synchronized(playbackLock) {
            var current = player
            if (current == null || current.state != AudioTrack.STATE_INITIALIZED) {
                val format = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
                val minimum = AudioTrack.getMinBufferSize(
                    SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
                )
                val bufferSize = (minimum.takeIf { it > 0 } ?: FRAME_BYTES * 2)
                    .coerceAtLeast(FRAME_BYTES * 2)
                current = createPlayer(format, bufferSize) ?: return
                player = current
            }

            var offset = 0
            while (offset < pcm.size) {
                val written = runCatching {
                    current.write(pcm, offset, pcm.size - offset, AudioTrack.WRITE_BLOCKING)
                }.getOrDefault(AudioTrack.ERROR)
                if (written <= 0) break
                offset += written
            }
        }
    }

    private fun resamplePcm16(pcm: ByteArray, sourceRate: Int, targetRate: Int): ByteArray {
        if (pcm.isEmpty() || pcm.size % 2 != 0 || sourceRate <= 0 || targetRate <= 0) {
            return ByteArray(0)
        }
        if (sourceRate == targetRate) return pcm
        val input = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        val inputSamples = ShortArray(pcm.size / 2) { input.short }
        if (inputSamples.isEmpty()) return ByteArray(0)
        val outputCount = (inputSamples.size.toLong() * targetRate / sourceRate)
            .toInt()
            .coerceAtLeast(1)
        val output = ByteBuffer.allocate(outputCount * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (index in 0 until outputCount) {
            val sourcePosition = index.toDouble() * sourceRate / targetRate
            val leftIndex = floor(sourcePosition).toInt().coerceIn(0, inputSamples.lastIndex)
            val rightIndex = (leftIndex + 1).coerceAtMost(inputSamples.lastIndex)
            val fraction = sourcePosition - leftIndex
            val left = inputSamples[leftIndex].toDouble()
            val right = inputSamples[rightIndex].toDouble()
            val value = (left + (right - left) * fraction)
                .roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            output.putShort(value.toShort())
        }
        return output.array()
    }

    private fun ensureAudioRoute(context: Context) {
        synchronized(sessionLock) {
            configureAudioRouteLocked(context)
        }
    }

    private fun configureAudioRouteLocked(context: Context) {
        if (audioRouteConfigured) return
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager = manager
        previousAudioMode = manager.mode
        previousSpeakerphone = manager.isSpeakerphoneOn
        previousCommunicationDevice = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            manager.communicationDevice
        } else {
            null
        }
        manager.mode = AudioManager.MODE_IN_COMMUNICATION
        audioRouteConfigured = true
        proximityNear = false

        val sensors = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val proximity = sensors?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        if (sensors != null && proximity != null) {
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    val distance = event.values.firstOrNull() ?: proximity.maximumRange
                    val near = distance < proximity.maximumRange
                    if (near != proximityNear) {
                        proximityNear = near
                        synchronized(sessionLock) {
                            if (audioRouteConfigured) applyPreferredAudioRouteLocked()
                        }
                    }
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
            proximitySensorManager = sensors
            proximitySensor = proximity
            proximitySensorListener = listener
            runCatching {
                sensors.registerListener(
                    listener,
                    proximity,
                    SensorManager.SENSOR_DELAY_UI,
                    Handler(Looper.getMainLooper())
                )
            }
        }
        applyPreferredAudioRouteLocked()
    }

    private fun applyPreferredAudioRouteLocked() {
        val manager = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val devices = manager.availableCommunicationDevices
            val desiredType = if (proximityNear) {
                AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
            } else {
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            }
            val desired = devices.firstOrNull { it.type == desiredType }
                ?: if (proximityNear) devices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                } else null
            if (desired != null) runCatching { manager.setCommunicationDevice(desired) }
        } else {
            runCatching { manager.isSpeakerphoneOn = !proximityNear }
        }
    }

    private fun clearPlaybackQueue() {
        while (playbackQueue.tryReceive().isSuccess) {
            // Frames are cleared only after a session ends or the receive timeout expires.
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
            clearPlaybackQueue()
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
        noiseSuppressor?.let { runCatching { it.enabled = false }; runCatching { it.release() } }
        noiseSuppressor = null
        automaticGainControl?.let { runCatching { it.enabled = false }; runCatching { it.release() } }
        automaticGainControl = null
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
        proximitySensorListener?.let { listener ->
            runCatching { proximitySensorManager?.unregisterListener(listener) }
        }
        proximitySensorListener = null
        proximitySensor = null
        proximitySensorManager = null

        audioManager?.let { manager ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val previous = previousCommunicationDevice
                val stillAvailable = previous != null &&
                    manager.availableCommunicationDevices.any { it.id == previous.id }
                if (stillAvailable) {
                    runCatching { manager.setCommunicationDevice(previous!!) }
                } else {
                    runCatching { manager.clearCommunicationDevice() }
                }
            } else {
                runCatching { manager.isSpeakerphoneOn = previousSpeakerphone }
            }
            runCatching { manager.mode = previousAudioMode }
        }
        audioManager = null
        previousCommunicationDevice = null
        audioRouteConfigured = false
        proximityNear = false
    }
}
