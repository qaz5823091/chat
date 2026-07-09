package cc.cppdesigns.chat.domain.usecase

import cc.cppdesigns.chat.domain.model.ImportMode
import cc.cppdesigns.chat.domain.model.ImportedModel
import cc.cppdesigns.chat.domain.repository.ModelRepository

/** Imports a model bundle, delegating storage strategy to the repository. */
class ImportModelUseCase(
    private val modelRepository: ModelRepository,
) {
    suspend operator fun invoke(
        treeUri: String,
        mode: ImportMode,
        deleteSourceAfterCopy: Boolean = false,
    ): ImportedModel = modelRepository.import(treeUri, mode, deleteSourceAfterCopy)
}
