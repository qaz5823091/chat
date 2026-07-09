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
 * Imports TTS model bundles (Kokoro / sherpa-onnx) picked via the Storage
 * Access Framework (ACTION_OPEN_DOCUMENT_TREE) and tracks them in a small
 * JSON index. Every bundle must contain a config.json; its "engine" field
 * decides the layout (see EngineDispatcher), so the whole folder is copied
 * recursively rather than cherry-picking known file names.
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

        root.findFile("config.json")
            ?: error("config.json not found in the selected folder")

        val id = uniqueId(root.name ?: "model")
        val baseDir = when (mode) {
            ImportMode.COPY_INTO_APP -> File(context.filesDir, "models")
            ImportMode.REFERENCE_IN_PLACE -> File(context.cacheDir, "models")
        }
        val destDir = File(baseDir, id)

        try {
            destDir.mkdirs()
            val entries = root.listFiles()
            var totalBytes = 0L
            entries.forEach { totalBytes += copyTree(it, destDir) }

            val configFile = File(destDir, "config.json")
            val cfg = JSONObject(configFile.readText())
            // The "primary" model file (display/size sanity check; sherpa
            // engines resolve their full file set from config.json themselves).
            val primaryName = cfg.optString("model")
                .ifEmpty { cfg.optString("encoder") }
                .ifEmpty { "model.onnx" }
            val primary = File(destDir, primaryName)
            require(primary.exists()) {
                "Bundle is missing its model file '$primaryName' " +
                    "(engine='${cfg.optString("engine", "kokoro")}'); " +
                    "check config.json against the folder contents"
            }

            if (mode == ImportMode.COPY_INTO_APP && deleteSourceAfterCopy) {
                entries.forEach { doc ->
                    runCatching { doc.delete() }
                        .onFailure { Log.w(TAG, "Failed to delete source ${doc.name}", it) }
                }
            }

            val model = ImportedModel(
                id = id,
                displayName = root.name ?: id,
                mode = mode,
                modelPath = primary.absolutePath,
                configPath = configFile.absolutePath,
                voicesDir = File(destDir, cfg.optString("voices_dir", "voices")).absolutePath,
                sizeBytes = totalBytes,
            )
            writeIndex(readIndex().filter { it.id != id } + model)
            Log.i(TAG, "Imported '$id' ($mode, ${totalBytes / 1_000_000}MB)")
            model
        } catch (t: Throwable) {
            destDir.deleteRecursively()
            throw t
        }
    }

    override suspend fun remove(model: ImportedModel) = withContext(Dispatchers.IO) {
        File(model.modelPath).parentFile?.deleteRecursively()
        writeIndex(readIndex().filter { it.id != model.id })
    }

    // --- SAF copy -------------------------------------------------------------

    /** Recursively copies a picked SAF document (file or directory) into [destDir]. */
    private fun copyTree(doc: DocumentFile, destDir: File): Long {
        val name = doc.name ?: return 0L
        return when {
            doc.isFile -> copy(doc.uri, File(destDir, name))
            doc.isDirectory -> {
                val sub = File(destDir, name).apply { mkdirs() }
                doc.listFiles().sumOf { copyTree(it, sub) }
            }
            else -> 0L
        }
    }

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
            .ifEmpty { "model" }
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
