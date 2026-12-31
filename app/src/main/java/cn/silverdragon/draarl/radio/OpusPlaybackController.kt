package cn.silverdragon.draarl.radio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import cn.silverdragon.draarl.protocol.DraarlProtocol
import java.util.LinkedHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

internal class OpusPlaybackController(
    private val onLevel: (Float) -> Unit = {},
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "draarl-opus-playback")
    }
) {
    private val released = AtomicBoolean(false)
    private val recordingDecoder = OpusFrameDecoder()
    private val liveDecoders = LinkedHashMap<String, OpusFrameDecoder>(8, 0.75f, true)
    private val denoiser = RnnoisePlaybackDenoiser()

    @Volatile private var audioTrack: AudioTrack? = null
    private var lastLiveStreamKey = ""
    private var lastLiveWriteNanos = 0L
    private val startupSilence = ShortArray(OpusAudioFormat.SAMPLE_RATE * 60 / 1_000)
    private data class LivePacket(val key: String, val frames: List<ByteArray>, val onError: (String) -> Unit)
    private val liveQueue = LivePlaybackQueue<LivePacket>(executor, { !released.get() }, { packet, reset ->
        playLivePacket(packet, reset)
    })
    internal val droppedBacklog: Int get() = liveQueue.droppedBacklog.get()

    @Volatile private var muted = false

    fun playLive(streamKey: String, mergedFrames: ByteArray, onError: (String) -> Unit) {
        if (released.get() || muted) return
        if (streamKey.isBlank()) return
        val frames = DraarlProtocol.splitOpusFrames(mergedFrames)
        if (frames.isEmpty()) return
        val submitted = liveQueue.submit(LivePacket(streamKey, frames, onError))
        if (!submitted && !released.get()) onError("语音播放线程不可用")
    }

    private fun playLivePacket(packet: LivePacket, resetAfterDrop: Boolean) {
        if (released.get() || muted) return
        val (streamKey, frames, onError) = packet
        runCatching {
            val track = obtainTrack()
            val decoder = liveDecoder(streamKey)
            if (resetAfterDrop || lastLiveStreamKey != streamKey) {
                denoiser.reset()
                lastLiveStreamKey = streamKey
            }
            val now = System.nanoTime()
            if (lastLiveWriteNanos == 0L || now - lastLiveWriteNanos > LIVE_STARTUP_SILENCE_GAP_NANOS) {
                track.write(startupSilence, 0, startupSilence.size, AudioTrack.WRITE_BLOCKING)
            }
            for (frame in frames) {
                if (released.get()) break
                writeFrame(track, frame, decoder)
                lastLiveWriteNanos = System.nanoTime()
            }
        }.onFailure { error ->
            if (!released.get()) {
                onLevel(0f)
                onError(error.message ?: "语音播放失败")
            }
        }
    }

    fun endLiveStream(streamKey: String) {
        if (streamKey.isBlank()) return
        executeIfActive(executor, { !released.get() }) {
            liveDecoders.remove(streamKey)
            if (lastLiveStreamKey == streamKey) lastLiveStreamKey = ""
        }
    }

    fun playRecording(
        bytes: ByteArray,
        isActive: () -> Boolean,
        onFinished: () -> Unit,
        onError: (String) -> Unit
    ): Boolean = executeIfActive(executor, { !released.get() && isActive() }) {
        val result = runCatching {
            val recording = RawOpusRecording.decode(bytes)
            require(
                recording.sampleRate == OpusAudioFormat.SAMPLE_RATE &&
                    recording.channels == OpusAudioFormat.CHANNELS
            ) { "不支持的语音采样格式" }
            val frames = recording.splitFrames()
            require(frames.isNotEmpty()) { "语音记录没有可播放的数据" }
            recordingDecoder.reset()
            denoiser.reset()
            val track = obtainTrack(reset = true)
            for (frame in frames) {
                if (!isActive() || released.get()) break
                writeFrame(track, frame, recordingDecoder)
            }
        }
        if (!released.get()) onLevel(0f)
        if (!released.get() && isActive()) {
            result.fold(
                onSuccess = { onFinished() },
                onFailure = { onError(it.message ?: "语音回放失败") }
            )
        }
    }

    fun stopRecording() {
        if (released.get()) return
        onLevel(0f)
        executeIfActive(executor, { !released.get() }) {
            runCatching { audioTrack?.pause() }
            runCatching { audioTrack?.flush() }
        }
    }

    fun setMuted(value: Boolean) {
        if (released.get()) return
        muted = value
        if (value) onLevel(0f)
        runCatching { audioTrack?.setVolume(if (value) 0f else 1f) }
    }

    fun setDenoiseEnabled(value: Boolean) {
        if (!released.get()) denoiser.setEnabled(value)
    }

    fun setDenoiseWetMix(value: Float) {
        if (!released.get()) denoiser.setWetMix(value)
    }

    fun resetDecoder() {
        if (released.get()) return
        liveQueue.clear()
        onLevel(0f)
        executeIfActive(executor, { !released.get() }) {
            recordingDecoder.reset()
            liveDecoders.clear()
            lastLiveStreamKey = ""
            lastLiveWriteNanos = 0L
            denoiser.reset()
            runCatching { audioTrack?.flush() }
        }
    }

    fun release() {
        if (!released.compareAndSet(false, true)) return
        liveQueue.clear()
        onLevel(0f)
        val cleanup = Runnable {
            val track = audioTrack
            audioTrack = null
            runCatching { track?.stop() }
            runCatching { track?.release() }
            denoiser.release()
        }
        try {
            executor.execute(cleanup)
        } catch (_: RejectedExecutionException) {
            cleanup.run()
        }
        executor.shutdown()
    }

    private fun obtainTrack(reset: Boolean = false): AudioTrack {
        val track = audioTrack ?: createAudioTrack().also { audioTrack = it }
        runCatching { track.setVolume(if (muted) 0f else 1f) }
        if (reset) {
            runCatching { track.pause() }
            runCatching { track.flush() }
        }
        if (track.playState != AudioTrack.PLAYSTATE_PLAYING) track.play()
        return track
    }

    private fun createAudioTrack(): AudioTrack {
        val minBuffer = AudioTrack.getMinBufferSize(
            OpusAudioFormat.SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(OpusAudioFormat.SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(maxOf(minBuffer, OpusAudioFormat.FRAME_SAMPLES * 8))
            .build()
    }

    private fun liveDecoder(streamKey: String): OpusFrameDecoder {
        liveDecoders[streamKey]?.let { return it }
        if (liveDecoders.size >= MAX_LIVE_STREAMS) {
            val oldest = liveDecoders.entries.iterator()
            if (oldest.hasNext()) {
                val removed = oldest.next().key
                oldest.remove()
                if (lastLiveStreamKey == removed) lastLiveStreamKey = ""
            }
        }
        return OpusFrameDecoder().also { liveDecoders[streamKey] = it }
    }

    private fun writeFrame(track: AudioTrack, frame: ByteArray, decoder: OpusFrameDecoder) {
        val pcm = decoder.decode(frame)
        if (pcm.isNotEmpty()) {
            val playbackPcm = denoiser.process(pcm)
            if (released.get()) return
            onLevel(normalizedPcmLevel(playbackPcm))
            if (released.get()) return
            track.write(playbackPcm, 0, playbackPcm.size, AudioTrack.WRITE_BLOCKING)
        }
    }

    companion object {
        private const val MAX_LIVE_STREAMS = 32
        private const val LIVE_STARTUP_SILENCE_GAP_NANOS = 400_000_000L
    }
}
