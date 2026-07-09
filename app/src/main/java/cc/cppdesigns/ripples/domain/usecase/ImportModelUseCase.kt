package cc.cppdesigns.ripples.domain.usecase

import cc.cppdesigns.ripples.domain.model.ImportMode
import cc.cppdesigns.ripples.domain.model.ImportedModel
import cc.cppdesigns.ripples.domain.repository.ModelRepository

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
