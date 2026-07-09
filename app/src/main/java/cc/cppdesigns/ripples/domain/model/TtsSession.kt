package cc.cppdesigns.ripples.domain.model

/**
 * A saved "conversation" — text plus the settings it was spoken with. Shown in
 * the navigation drawer, Gemini-style.
 *
 * [title] is auto-derived from the text; [customTitle] is a user-given name that
 * overrides it. [displayTitle] is what the UI should show.
 */
data class TtsSession(
    val id: String,
    val title: String,
    val text: String,
    val voiceId: String?,
    val speed: Float,
    val updatedAt: Long,
    val customTitle: String? = null,
) {
    val displayTitle: String
        get() = customTitle?.takeIf { it.isNotBlank() } ?: title
}
