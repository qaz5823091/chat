package cc.cppdesigns.ripples.data.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import cc.cppdesigns.ripples.domain.engine.AudioPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min

/**
 * Low-latency PCM player built on [AudioTrack] in streaming, float mode.
 *
 * Beyond the [AudioPlayer] contract it exposes [playAndAwait] — a cancellable
 * suspend function that drives one segment to completion while publishing the
 * playback head position via [positionFrames]. The ViewModel uses this to
 * advance the karaoke highlight and to interrupt/seek instantly (cancel + stop).
 */
class PcmAudioPlayer : AudioPlayer {

    private var track: AudioTrack? = null
    private var trackSampleRate: Int = 0

    @Volatile
    private var playing: Boolean = false

    private val _positionFrames = MutableStateFlow(0)
    /** Frames rendered for the CURRENT segment (0-based, reset each segment). */
    val positionFrames: StateFlow<Int> = _positionFrames.asStateFlow()

    // --- AudioPlayer contract -------------------------------------------------

    /** Fire-and-forget blocking write; call from a background thread. Prefer [playAndAwait]. */
    override fun play(pcmData: FloatArray, sampleRate: Int) {
        val t = ensureTrack(sampleRate)
        resetHead(t)
        t.play()
        playing = true
        var offset = 0
        while (offset < pcmData.size) {
            val written = t.write(pcmData, offset, pcmData.size - offset, AudioTrack.WRITE_BLOCKING)
            if (written < 0) break
            offset += written
        }
        playing = false
    }

    override fun stop() {
        playing = false
        track?.let { t ->
            runCatching {
                if (t.playState != AudioTrack.PLAYSTATE_STOPPED) t.pause()
                t.flush()
            }
        }
        _positionFrames.value = 0
    }

    override fun isPlaying(): Boolean = playing

    // --- Richer API used by the orchestrator ---------------------------------

    /**
     * Plays [pcmData] and suspends until it has fully drained or the coroutine
     * is cancelled. Publishes progress to [positionFrames] as it goes.
     */
    suspend fun playAndAwait(pcmData: FloatArray, sampleRate: Int) = withContext(Dispatchers.IO) {
        val t = ensureTrack(sampleRate)
        resetHead(t)
        _positionFrames.value = 0
        t.play()
        playing = true
        try {
            var offset = 0
            val chunk = 4096
            while (offset < pcmData.size && coroutineContext.isActive) {
                val toWrite = min(chunk, pcmData.size - offset)
                val written = t.write(pcmData, offset, toWrite, AudioTrack.WRITE_BLOCKING)
                if (written < 0) error("AudioTrack.write failed: $written")
                offset += written
                _positionFrames.value = t.playbackHeadPosition
            }
            // Drain: AudioTrack buffers ahead of the speaker; wait for the head to catch up.
            while (coroutineContext.isActive && playing && t.playbackHeadPosition < pcmData.size) {
                _positionFrames.value = t.playbackHeadPosition
                delay(16)
            }
            _positionFrames.value = pcmData.size
        } finally {
            playing = false
        }
    }

    /** Releases native resources. Call from the owner's teardown (e.g. ViewModel.onCleared). */
    fun release() {
        runCatching {
            track?.pause()
            track?.flush()
            track?.release()
        }
        track = null
        trackSampleRate = 0
        playing = false
    }

    // --- internals ------------------------------------------------------------

    private fun ensureTrack(sampleRate: Int): AudioTrack {
        val existing = track
        if (existing != null && trackSampleRate == sampleRate) return existing
        existing?.let { runCatching { it.release() } }

        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_FLOAT,
        )
        val bufferBytes = max(minBuf, 1) * 4

        val newTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(bufferBytes)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()

        track = newTrack
        trackSampleRate = sampleRate
        return newTrack
    }

    /** Resets the playback head to 0 so per-segment progress starts fresh. */
    private fun resetHead(t: AudioTrack) {
        runCatching {
            if (t.playState != AudioTrack.PLAYSTATE_STOPPED) t.pause()
            t.flush()
        }
    }
}
