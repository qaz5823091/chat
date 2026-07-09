package cc.cppdesigns.ripples.data.voice

import cc.cppdesigns.ripples.domain.model.ImportedModel
import cc.cppdesigns.ripples.domain.model.Voice
import cc.cppdesigns.ripples.domain.repository.VoiceRepository
import java.io.File

/** Lists voices by scanning the model bundle's voices dir for `*.bin` files. */
class FileVoiceRepository : VoiceRepository {
    override fun voicesFor(model: ImportedModel): List<Voice> {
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
