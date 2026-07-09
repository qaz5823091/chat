package cc.cppdesigns.ripples.data.engine

import cc.cppdesigns.ripples.domain.engine.AudioInferenceEngine
import org.json.JSONObject
import java.io.File

/**
 * Strategy router: picks the concrete [AudioInferenceEngine] from the bundle's
 * config.json "engine" field at [initialize] time, so the rest of the app can
 * hold ONE engine reference while models of different families are swapped:
 *
 *   (absent) / "kokoro"               -> Kokoro engine (phoneme-based)
 *   "sherpa-vits" / "sherpa-zipvoice" -> sherpa-onnx engine (raw-text-based)
 *
 * Engine instances are created lazily and reused across model switches, but
 * only one holds a loaded model at a time (models are hundreds of MB): when
 * the family changes, the previously active engine is released first.
 */
class EngineDispatcher(
    private val kokoroFactory: () -> AudioInferenceEngine,
    private val sherpaFactory: () -> AudioInferenceEngine,
) : AudioInferenceEngine {

    private var kokoro: AudioInferenceEngine? = null
    private var sherpa: AudioInferenceEngine? = null

    @Volatile
    private var active: AudioInferenceEngine? = null

    override val sampleRate: Int get() = active?.sampleRate ?: DEFAULT_SAMPLE_RATE

    override val isReady: Boolean get() = active?.isReady == true

    override val acceptsRawText: Boolean get() = active?.acceptsRawText == true

    override fun initialize(modelPath: String, configPath: String) {
        val declared = runCatching {
            JSONObject(File(configPath).readText()).optString("engine")
        }.getOrDefault("")
        val next = if (declared.startsWith("sherpa")) {
            sherpa ?: sherpaFactory().also { sherpa = it }
        } else {
            kokoro ?: kokoroFactory().also { kokoro = it }
        }
        if (active !== next) active?.release()
        active = next
        next.initialize(modelPath, configPath)
    }

    override fun generateAudio(phonemes: List<String>, voiceStyleId: String, speed: Float): FloatArray =
        requireActive().generateAudio(phonemes, voiceStyleId, speed)

    override fun generateAudioFromText(text: String, voiceStyleId: String, speed: Float): FloatArray =
        requireActive().generateAudioFromText(text, voiceStyleId, speed)

    override fun release() {
        active?.release()
    }

    private fun requireActive(): AudioInferenceEngine =
        active ?: error("Engine not initialized; call initialize() first")

    companion object {
        private const val DEFAULT_SAMPLE_RATE = 24000
    }
}
