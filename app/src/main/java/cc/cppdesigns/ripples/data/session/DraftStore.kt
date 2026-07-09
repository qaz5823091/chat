package cc.cppdesigns.ripples.data.session

import android.content.Context

/**
 * Remembers the current editor state (draft) across app restarts, so reopening
 * the app restores what the user last had — not the hardcoded demo text.
 */
class DraftStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("draft", Context.MODE_PRIVATE)

    data class Draft(
        val text: String,
        val sessionId: String?,
        val voiceId: String?,
        val speed: Float,
    )

    /** Returns the saved draft, or null on first run (never saved). */
    fun load(): Draft? {
        if (!prefs.contains(KEY_TEXT)) return null
        return Draft(
            text = prefs.getString(KEY_TEXT, "") ?: "",
            sessionId = prefs.getString(KEY_SESSION, null),
            voiceId = prefs.getString(KEY_VOICE, null),
            speed = prefs.getFloat(KEY_SPEED, 1.0f),
        )
    }

    fun save(text: String, sessionId: String?, voiceId: String?, speed: Float) {
        prefs.edit()
            .putString(KEY_TEXT, text)
            .putString(KEY_SESSION, sessionId)
            .putString(KEY_VOICE, voiceId)
            .putFloat(KEY_SPEED, speed)
            .apply()
    }

    private companion object {
        const val KEY_TEXT = "text"
        const val KEY_SESSION = "sessionId"
        const val KEY_VOICE = "voiceId"
        const val KEY_SPEED = "speed"
    }
}
