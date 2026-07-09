package cc.cppdesigns.ripples.domain.repository

import cc.cppdesigns.ripples.domain.model.ImportMode
import cc.cppdesigns.ripples.domain.model.ImportedModel

/**
 * Manages the on-device catalogue of TTS models.
 *
 * Import source is a SAF tree uri (ACTION_OPEN_DOCUMENT_TREE) pointing at a
 * folder that contains model.onnx + config.json + voices/. Uri is passed as a
 * String so the domain layer stays free of Android types.
 */
interface ModelRepository {

    /** Models the app already knows about (persisted index in app storage). */
    fun installedModels(): List<ImportedModel>

    /**
     * Bring a model bundle into the app.
     *
     * @param treeUri               SAF tree uri string of the source folder.
     * @param mode                  copy into app storage, or reference in place.
     * @param deleteSourceAfterCopy delete the user's source files after a
     *                              successful COPY_INTO_APP (ignored otherwise).
     * @return the registered [ImportedModel].
     */
    suspend fun import(
        treeUri: String,
        mode: ImportMode,
        deleteSourceAfterCopy: Boolean,
    ): ImportedModel

    /** Remove a model from the catalogue (and delete copied files, if any). */
    suspend fun remove(model: ImportedModel)
}
