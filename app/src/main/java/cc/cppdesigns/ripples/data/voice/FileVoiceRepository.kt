package cc.cppdesigns.ripples.data.voice

import cc.cppdesigns.ripples.data.engine.SherpaOnnxEngine
import cc.cppdesigns.ripples.domain.model.ImportedModel
import cc.cppdesigns.ripples.domain.model.Voice
import cc.cppdesigns.ripples.domain.repository.VoiceRepository
import org.json.JSONObject
import java.io.File

/**
 * Lists the voices a model bundle offers. The shape depends on the engine the
 * bundle's config.json declares:
 *   kokoro (default)  -> voices/<id>.bin style vectors
 *   sherpa-vits       -> integer speaker ids, named by the config "voices" array
 *   sherpa-zipvoice   -> reference clips: voices/<id>.wav + voices/<id>.txt
 */
class FileVoiceRepository : VoiceRepository {

    override fun voicesFor(model: ImportedModel): List<Voice> {
        val cfg = runCatching { JSONObject(File(model.configPath).readText()) }.getOrNull()
        return when (cfg?.optString("engine").orEmpty()) {
            SherpaOnnxEngine.ENGINE_VITS -> vitsSpeakers(cfg!!)
            SherpaOnnxEngine.ENGINE_ZIPVOICE -> referenceClips(model)
            else -> styleVectors(model)
        }
    }

    /** VITS speakers are integer sids; the bundle config may name them. */
    private fun vitsSpeakers(cfg: JSONObject): List<Voice> {
        val arr = cfg.optJSONArray("voices") ?: return listOf(Voice(id = "0", displayName = "預設聲音"))
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Voice(id = o.optString("id", i.toString()), displayName = o.optString("name", "聲音 $i"))
        }
    }

    /** ZipVoice voices = cloning references: a wav plus its transcript. */
    private fun referenceClips(model: ImportedModel): List<Voice> {
        val dir = File(model.voicesDir)
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".wav") }
            ?.filter { File(dir, "${it.nameWithoutExtension}.txt").exists() }
            ?.sortedBy { it.name }
            ?.map { file ->
                val id = file.nameWithoutExtension
                Voice(id = id, displayName = id.replaceFirstChar { it.uppercase() })
            }
            .orEmpty()
    }

    /** Kokoro voices = float32 style-vector files. */
    private fun styleVectors(model: ImportedModel): List<Voice> {
        val dir = File(model.voicesDir)
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".bin") }
            ?.sortedBy { it.name }
            ?.map { file ->
                val id = file.nameWithoutExtension
                Voice(id = id, displayName = id.replaceFirstChar { it.uppercase() })
            }
            .orEmpty()
    }
}
