package cc.cppdesigns.ripples.domain.model

/** A selectable voice (a style vector bundled with the model, e.g. "bella", "sarah"). */
data class Voice(
    val id: String,
    val displayName: String,
)
