package cc.cppdesigns.ripples.domain.engine

/**
 * Strategy seam #2 — model inference.
 *
 * Loads a model, turns phonemes into raw PCM audio, and releases native
 * resources deterministically. Implementations may wrap ONNX Runtime, GGUF,
 * TFLite, CoreML, etc. — the rest of the app only sees this interface.
 *
 * Threading contract: [initialize] and [generateAudio] are BLOCKING and may be
 * slow (model load is 300-500MB). Callers MUST invoke them off the main thread
 * (Dispatchers.Default). Implementations are not required to be thread-safe for
 * concurrent [generateAudio] calls.
 */
interface AudioInferenceEngine {

    /** Output PCM sample rate in Hz (e.g. 24000). Valid only after [initialize]. */
    val sampleRate: Int

    /** True once a model is loaded and ready to synthesize. */
    val isReady: Boolean

    /**
     * @param modelPath  absolute path to the .onnx model file.
     * @param configPath absolute path to the model's config JSON
     *                   (vocab, sample_rate, voices_dir, style_dim).
     */
    fun initialize(modelPath: String, configPath: String)

    /**
     * @param phonemes     tokens from a [Phonemizer].
     * @param voiceStyleId voice identifier; the engine loads the matching
     *                     style vector (a few KB) from its voices dir.
     * @param speed        speaking rate multiplier (1.0 = normal).
     * @return mono PCM float samples in [-1, 1] at [sampleRate].
     */
    fun generateAudio(phonemes: List<String>, voiceStyleId: String, speed: Float): FloatArray

    /** Frees the native session and buffers. Safe to call multiple times. */
    fun release()
}
