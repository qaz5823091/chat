package cc.cppdesigns.ripples.data.engine

import android.util.Log
import cc.cppdesigns.ripples.domain.engine.AudioInferenceEngine
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsZipVoiceModelConfig
import com.k2fsa.sherpa.onnx.WaveReader
import org.json.JSONObject
import java.io.File
import kotlin.math.min

/**
 * TTS engine backed by sherpa-onnx (the AAR statically links its own ONNX
 * Runtime). 100% on-device. Unlike [KokoroOnnxEngine] it consumes RAW TEXT —
 * sherpa-onnx has a built-in text frontend (lexicon / jieba / espeak-ng), so
 * [acceptsRawText] is true and the app's Phonemizer stage is skipped.
 *
 * Supported bundle kinds (config.json "engine"):
 *
 *  "sherpa-vits" — e.g. MediaTek Breeze2-VITS-onnx (Taiwanese Mandarin).
 *      Fields: model / tokens (+ optional lexicon, data_dir, dict_dir,
 *      noise_scale, noise_scale_w, length_scale).
 *      voiceStyleId = integer speaker id ("0", "1", ...).
 *
 *  "sherpa-zipvoice" — ZipVoice zero-shot voice cloning (zh+en).
 *      Fields: tokens / encoder / decoder / vocoder (+ optional data_dir,
 *      lexicon, num_steps). voiceStyleId names a reference clip in the
 *      bundle's voices dir: voices/<id>.wav (5-10s mono) + voices/<id>.txt
 *      (its exact transcript). The cloned voice carries the reference
 *      speaker's accent and emotion.
 *
 * Relative paths in config.json resolve against the bundle folder.
 * Threading contract: same as the interface — blocking, call off-main.
 */
class SherpaOnnxEngine : AudioInferenceEngine {

    private class RefClip(val samples: FloatArray, val sampleRate: Int, val text: String)

    private var tts: OfflineTts? = null
    private var kind: String = ""
    private var bundleDir: File = File("")
    private var voicesDir: File = File("")
    private var numSteps: Int = DEFAULT_NUM_STEPS

    // ZipVoice reference clips are small (a few hundred KB); cached per voice id.
    private val refCache = HashMap<String, RefClip>()

    override var sampleRate: Int = DEFAULT_SAMPLE_RATE
        private set

    override val isReady: Boolean get() = tts != null

    override val acceptsRawText: Boolean get() = true

    override fun initialize(modelPath: String, configPath: String) {
        release()

        val cfg = JSONObject(File(configPath).readText())
        bundleDir = File(configPath).parentFile ?: File(".")
        kind = cfg.optString("engine")
        numSteps = cfg.optInt("num_steps", DEFAULT_NUM_STEPS)
        val voicesRel = cfg.optString("voices_dir", "voices")
        voicesDir = File(voicesRel).takeIf { it.isAbsolute } ?: File(bundleDir, voicesRel)

        val cores = Runtime.getRuntime().availableProcessors()
        val modelConfig = OfflineTtsModelConfig(numThreads = min(4, maxOf(1, cores / 2)))
        when (kind) {
            ENGINE_VITS -> modelConfig.vits = OfflineTtsVitsModelConfig(
                model = path(cfg, "model", required = true),
                lexicon = path(cfg, "lexicon"),
                tokens = path(cfg, "tokens", required = true),
                dataDir = path(cfg, "data_dir"),
                dictDir = path(cfg, "dict_dir"),
                noiseScale = cfg.optDouble("noise_scale", 0.667).toFloat(),
                noiseScaleW = cfg.optDouble("noise_scale_w", 0.8).toFloat(),
                lengthScale = cfg.optDouble("length_scale", 1.0).toFloat(),
            )
            ENGINE_ZIPVOICE -> modelConfig.zipvoice = OfflineTtsZipVoiceModelConfig(
                tokens = path(cfg, "tokens", required = true),
                encoder = path(cfg, "encoder", required = true),
                decoder = path(cfg, "decoder", required = true),
                vocoder = path(cfg, "vocoder", required = true),
                dataDir = path(cfg, "data_dir"),
                lexicon = path(cfg, "lexicon"),
            )
            else -> error(
                "config.json engine='$kind' is not a sherpa engine " +
                    "(expected $ENGINE_VITS or $ENGINE_ZIPVOICE)",
            )
        }

        // Heavy: loads 100-500MB of native sessions. Caller guarantees a
        // background thread (see PlaybackController.ensureEngine).
        val engine = OfflineTts(config = OfflineTtsConfig(model = modelConfig))
        tts = engine
        sampleRate = engine.sampleRate()
        Log.i(TAG, "Ready: kind=$kind sampleRate=$sampleRate speakers=${engine.numSpeakers()}")
    }

    override fun generateAudio(phonemes: List<String>, voiceStyleId: String, speed: Float): FloatArray =
        throw UnsupportedOperationException(
            "SherpaOnnxEngine consumes raw text (acceptsRawText=true); use generateAudioFromText()",
        )

    override fun generateAudioFromText(text: String, voiceStyleId: String, speed: Float): FloatArray {
        val engine = tts ?: error("Engine not initialized; call initialize() first")
        val audio = if (kind == ENGINE_ZIPVOICE) {
            val ref = refClip(voiceStyleId)
            engine.generateWithConfig(
                text,
                GenerationConfig(
                    speed = speed,
                    referenceAudio = ref.samples,
                    referenceSampleRate = ref.sampleRate,
                    referenceText = ref.text,
                    numSteps = numSteps,
                ),
            )
        } else {
            engine.generate(text = text, sid = voiceStyleId.toIntOrNull() ?: 0, speed = speed)
        }
        sampleRate = audio.sampleRate
        return audio.samples
    }

    override fun release() {
        tts?.let { runCatching(it::release).onFailure { e -> Log.w(TAG, "release() failed", e) } }
        tts = null
        refCache.clear()
    }

    /** Loads (and caches) the ZipVoice reference clip behind a voice id. */
    private fun refClip(voiceId: String): RefClip = refCache.getOrPut(voiceId) {
        val wav = File(voicesDir, "$voiceId.wav")
        val txt = File(voicesDir, "$voiceId.txt")
        require(wav.exists() && txt.exists()) {
            "ZipVoice voice '$voiceId' needs ${wav.name} + ${txt.name} in ${voicesDir.absolutePath} " +
                "(a 5-10s mono reference recording and its exact transcript)"
        }
        val wave = WaveReader.readWave(wav.absolutePath)
        RefClip(wave.samples, wave.sampleRate, txt.readText().trim())
    }

    /**
     * Resolves a config.json path entry against the bundle dir; "" if absent.
     * A declared-but-missing file fails fast with the folder listing — the
     * most common bundle-authoring mistake.
     */
    private fun path(cfg: JSONObject, key: String, required: Boolean = false): String {
        val name = cfg.optString(key)
        if (name.isEmpty()) {
            require(!required) { "config.json is missing required field '$key' for engine '$kind'" }
            return ""
        }
        val f = File(name).takeIf { it.isAbsolute } ?: File(bundleDir, name)
        require(f.exists()) {
            "config.json '$key'='$name' not found in the bundle. " +
                "Folder contains: ${bundleDir.list()?.sorted()?.joinToString() ?: "(nothing)"}"
        }
        return f.absolutePath
    }

    companion object {
        private const val TAG = "SherpaOnnxEngine"
        const val ENGINE_VITS = "sherpa-vits"
        const val ENGINE_ZIPVOICE = "sherpa-zipvoice"
        private const val DEFAULT_SAMPLE_RATE = 24000

        // ZipVoice-Distill is tuned for few-step flow matching; 4 steps keeps
        // RTF around 1.0 on phone-class CPUs.
        private const val DEFAULT_NUM_STEPS = 4
    }
}
