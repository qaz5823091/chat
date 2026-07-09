package cc.cppdesigns.ripples.data.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.util.Log
import cc.cppdesigns.ripples.domain.engine.AudioInferenceEngine
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

/**
 * Kokoro-82M TTS engine backed by ONNX Runtime Mobile. 100% on-device.
 *
 * Expects a bundle folder containing:
 *   - model.onnx
 *   - config.json  : { sample_rate, style_dim, pad_id, voices_dir,
 *                      vocab: { "<phoneme>": <int id>, ... },
 *                      input_names?: { ids, style, speed } }
 *   - <voices_dir>/<voiceId>.bin : float32 little-endian style vector(s),
 *                      either [style_dim] or [rows, style_dim].
 *
 * Threading: [initialize] and [generateAudio] block and MUST be called off the
 * main thread (see SynthesizeSegmentUseCase / the ViewModel's Dispatchers.Default).
 */
class KokoroOnnxEngine : AudioInferenceEngine {

    private data class InputNames(val ids: String, val style: String, val speed: String)

    // OrtEnvironment is a process-wide singleton — we never close it, only the session.
    private val env: OrtEnvironment get() = OrtEnvironment.getEnvironment()

    @Volatile
    private var session: OrtSession? = null

    private var vocab: Map<String, Int> = emptyMap()
    private var voicesDir: File = File("")
    private var styleDim: Int = DEFAULT_STYLE_DIM
    private var padId: Int = 0
    private var inputNames: InputNames = InputNames("input_ids", "style", "speed")

    override var sampleRate: Int = DEFAULT_SAMPLE_RATE
        private set

    override val isReady: Boolean get() = session != null

    override fun initialize(modelPath: String, configPath: String) {
        // Idempotent: releasing any previously-loaded model first.
        release()

        val cfg = JSONObject(File(configPath).readText())
        sampleRate = cfg.optInt("sample_rate", DEFAULT_SAMPLE_RATE)
        styleDim = cfg.optInt("style_dim", DEFAULT_STYLE_DIM)
        padId = cfg.optInt("pad_id", 0)

        val vocabJson = cfg.optJSONObject("vocab")
            ?: error("config.json is missing the required 'vocab' object")
        vocab = buildMap {
            for (key in vocabJson.keys()) put(key, vocabJson.getInt(key))
        }

        val voicesRel = cfg.optString("voices_dir", "voices")
        val configDir = File(configPath).parentFile ?: File(".")
        voicesDir = File(voicesRel).takeIf { it.isAbsolute } ?: File(configDir, voicesRel)

        cfg.optJSONObject("input_names")?.let { n ->
            inputNames = InputNames(
                ids = n.optString("ids", inputNames.ids),
                style = n.optString("style", inputNames.style),
                speed = n.optString("speed", inputNames.speed),
            )
        }

        val cores = Runtime.getRuntime().availableProcessors()
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(min(4, maxOf(1, cores / 2)))
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }

        // Heavy: mmaps a 300-500MB model. Caller guarantees a background thread.
        session = env.createSession(modelPath, opts)

        val actual = session!!.inputNames
        val missing = listOf(inputNames.ids, inputNames.style, inputNames.speed)
            .filter { it !in actual }
        if (missing.isNotEmpty()) {
            release()
            error(
                "Model input name(s) $missing not found. Model exposes $actual. " +
                    "Set the correct names in config.json -> input_names.",
            )
        }
        Log.i(TAG, "Model ready. sampleRate=$sampleRate styleDim=$styleDim vocab=${vocab.size} inputs=$actual")
    }

    override fun generateAudio(phonemes: List<String>, voiceStyleId: String, speed: Float): FloatArray {
        val s = session ?: error("Engine not initialized; call initialize() first")

        // Phonemes -> int64 token ids, wrapped with pad tokens (Kokoro convention).
        val ids = ArrayList<Long>(phonemes.size + 2)
        ids += padId.toLong()
        var dropped = 0
        for (p in phonemes) {
            val id = vocab[p] ?: vocab["<unk>"]
            if (id != null) ids += id.toLong() else dropped++
        }
        ids += padId.toLong()
        if (dropped > 0) Log.w(TAG, "$dropped phoneme(s) not in vocab; dropped")

        val idArray = ids.toLongArray()
        val styleVec = loadStyleVector(voiceStyleId, idArray.size)

        // Nested arrays make ORT infer the shapes: ids -> int64[1,N], style -> float[1,D], speed -> float[1].
        val idsTensor = OnnxTensor.createTensor(env, arrayOf(idArray))
        val styleTensor = OnnxTensor.createTensor(env, arrayOf(styleVec))
        val speedTensor = OnnxTensor.createTensor(env, floatArrayOf(speed))
        try {
            val inputs = mapOf(
                inputNames.ids to idsTensor,
                inputNames.style to styleTensor,
                inputNames.speed to speedTensor,
            )
            s.run(inputs).use { result ->
                return extractPcm(result.get(0).value)
            }
        } finally {
            idsTensor.close()
            styleTensor.close()
            speedTensor.close()
        }
    }

    override fun release() {
        session?.let {
            runCatching { it.close() }.onFailure { e -> Log.w(TAG, "session.close() failed", e) }
        }
        session = null
        // NOTE: we intentionally do NOT close OrtEnvironment — it is shared per-process.
    }

    /** Reads a float32 LE style vector; if the file holds [rows, dim], indexes the row by token length. */
    private fun loadStyleVector(voiceStyleId: String, tokenLen: Int): FloatArray {
        val file = File(voicesDir, "$voiceStyleId.bin")
        require(file.exists()) { "Voice style file not found: ${file.absolutePath}" }

        val bytes = file.readBytes()
        val floatBuf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        val floats = FloatArray(floatBuf.remaining()).also { floatBuf.get(it) }

        return when {
            floats.size == styleDim -> floats
            floats.size % styleDim == 0 -> {
                val rows = floats.size / styleDim
                val row = min(tokenLen, rows - 1)
                floats.copyOfRange(row * styleDim, row * styleDim + styleDim)
            }
            else -> error("Style vector size ${floats.size} is not a multiple of style_dim $styleDim")
        }
    }

    /** Model output may be float[1,N] or float[N]; normalize to a flat FloatArray. */
    private fun extractPcm(value: Any?): FloatArray = when (value) {
        is FloatArray -> value
        is Array<*> -> value.firstOrNull() as? FloatArray
            ?: error("Unexpected model output element type: ${value.firstOrNull()?.javaClass}")
        else -> error("Unexpected model output type: ${value?.javaClass}")
    }

    companion object {
        private const val TAG = "KokoroOnnxEngine"
        private const val DEFAULT_SAMPLE_RATE = 24000
        private const val DEFAULT_STYLE_DIM = 256
    }
}
