package cc.cppdesigns.chat.domain.model

/**
 * A saved "conversation" — a piece of text plus the settings it was spoken
 * with. Shown in the navigation drawer, Gemini-style.
 */
data class TtsSession(
    val id: String,
    val title: String,
    val text: String,
    val voiceId: String?,
    val speed: Float,
    val updatedAt: Long,
)
