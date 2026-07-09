package cc.cppdesigns.ripples.domain.engine

/**
 * Strategy seam #3 — audio playback.
 *
 * Receives raw PCM and plays it back locally with low latency, releasing its
 * buffers automatically. Implementations may use AudioTrack, Oboe, etc.
 */
interface AudioPlayer {
    /** Enqueue and play a PCM buffer. Non-suspending; playback runs async. */
    fun play(pcmData: FloatArray, sampleRate: Int)

    /** Stop playback immediately and flush pending audio. */
    fun stop()

    /** True while audio is actively being rendered. */
    fun isPlaying(): Boolean
}
