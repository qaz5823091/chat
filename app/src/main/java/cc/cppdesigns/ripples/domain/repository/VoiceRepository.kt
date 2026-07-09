package cc.cppdesigns.ripples.domain.repository

import cc.cppdesigns.ripples.domain.model.ImportedModel
import cc.cppdesigns.ripples.domain.model.Voice

/** Lists the voices (style vectors) that ship inside a model bundle. */
interface VoiceRepository {
    /** Enumerate voices found in the model's voices dir. Empty if none. */
    fun voicesFor(model: ImportedModel): List<Voice>
}
