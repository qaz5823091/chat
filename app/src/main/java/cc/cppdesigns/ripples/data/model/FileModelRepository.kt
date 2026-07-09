package cc.cppdesigns.ripples.data.model

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import cc.cppdesigns.ripples.domain.model.ImportMode
import cc.cppdesigns.ripples.domain.model.ImportedModel
import cc.cppdesigns.ripples.domain.repository.ModelRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Imports Kokoro bundles picked via the Storage Access Framework
 * (ACTION_OPEN_DOCUMENT_TREE) and tracks them in a small JSON index.
 *
 * Both import modes materialize real local files, because ONNX Runtime and our
 * binary readers need file paths (SAF content URIs are not mmap-able):
 *   - COPY_INTO_APP      -> filesDir/models/<id>  (persistent; source may be deleted)
 *   - REFERENCE_IN_PLACE -> cacheDir/models/<id>  (transient; source left untouched)
 */
class FileModelRepository(
    private val context: Context,
) : ModelRepository {

    private val indexFile = File(context.filesDir, "models_index.json")

    override fun installedModels(): List<ImportedModel> = readIndex()

    override suspend fun import(
        treeUri: String,
        mode: ImportMode,
        deleteSourceAfterCopy: Boolean,
    ): ImportedModel = withContext(Dispatchers.IO) {
        val root = DocumentFile.fromTreeUri(context, Uri.parse(treeUri))
            ?: error("Cannot open the selected folder")

        val modelDoc = root.findFile("model.onnx")
            ?: error("model.onnx not found in the selected folder")
        val configDoc = root.findFile("config.json")
            ?: error("config.json not found in the selected folder")
        val voicesDoc = root.findFile("voices")?.takeIf { it.isDirectory }

        val id = uniqueId(root.name ?: "kokoro")
        val baseDir = when (mode) {
            ImportMode.COPY_INTO_APP -> File(context.filesDir, "models")
            ImportMode.REFERENCE_IN_PLACE -> File(context.cacheDir, "models")
        }
        val destDir = File(baseDir, id).apply { mkdirs() }
        val voicesDest = File(destDir, "voices").apply { mkdirs() }

        var totalBytes = 0L
        totalBytes += copy(modelDoc.uri, File(destDir, "model.onnx"))
        totalBytes += copy(configDoc.uri, File(destDir, "config.json"))
        voicesDoc?.listFiles()?.forEach { vf ->
            val name = vf.name
            if (vf.isFile && name != null) totalBytes += copy(vf.uri, File(voicesDest, name))
        }

        if (mode == ImportMode.COPY_INTO_APP && deleteSourceAfterCopy) {
            runCatching {
                voicesDoc?.delete()
                configDoc.delete()
                modelDoc.delete()
            }.onFailure { Log.w(TAG, "Failed to delete some source files", it) }
        }

        val model = ImportedModel(
            id = id,
            displayName = root.name ?: id,
            mode = mode,
            modelPath = File(destDir, "model.onnx").absolutePath,
            configPath = File(destDir, "config.json").absolutePath,
            voicesDir = voicesDest.absolutePath,
            sizeBytes = totalBytes,
        )
        writeIndex(readIndex().filter { it.id != id } + model)
        Log.i(TAG, "Imported '$id' ($mode, ${totalBytes / 1_000_000}MB)")
        model
    }

    override suspend fun remove(model: ImportedModel) = withContext(Dispatchers.IO) {
        File(model.modelPath).parentFile?.deleteRecursively()
        writeIndex(readIndex().filter { it.id != model.id })
    }

    // --- SAF copy -------------------------------------------------------------

    private fun copy(source: Uri, dest: File): Long {
        context.contentResolver.openInputStream(source).use { input ->
            requireNotNull(input) { "Cannot read $source" }
            dest.outputStream().use { output -> return input.copyTo(output, bufferSize = 1 shl 16) }
        }
    }

    private fun uniqueId(rawName: String): String {
        val base = rawName.lowercase()
            .replace(Regex("[^a-z0-9_]+"), "_")
            .trim('_')
            .ifEmpty { "kokoro" }
        val existing = readIndex().map { it.id }.toSet()
        if (base !in existing) return base
        var i = 1
        while ("${base}_$i" in existing) i++
        return "${base}_$i"
    }

    // --- JSON index -----------------------------------------------------------

    private fun readIndex(): List<ImportedModel> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(indexFile.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                ImportedModel(
                    id = o.getString("id"),
                    displayName = o.getString("displayName"),
                    mode = ImportMode.valueOf(o.getString("mode")),
                    modelPath = o.getString("modelPath"),
                    configPath = o.getString("configPath"),
                    voicesDir = o.getString("voicesDir"),
                    sizeBytes = o.optLong("sizeBytes", 0L),
                )
            }
        }.getOrElse {
            Log.w(TAG, "Corrupt model index; resetting", it)
            emptyList()
        }
    }

    private fun writeIndex(models: List<ImportedModel>) {
        val arr = JSONArray()
        models.forEach { m ->
            arr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("displayName", m.displayName)
                    .put("mode", m.mode.name)
                    .put("modelPath", m.modelPath)
                    .put("configPath", m.configPath)
                    .put("voicesDir", m.voicesDir)
                    .put("sizeBytes", m.sizeBytes),
            )
        }
        indexFile.writeText(arr.toString())
    }

    companion object {
        private const val TAG = "FileModelRepository"
    }
}
