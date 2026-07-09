package cc.cppdesigns.ripples.domain.repository

import cc.cppdesigns.ripples.domain.model.TtsSession

/** Persists saved TTS sessions (the drawer history). */
interface SessionRepository {
    /** All sessions, most recently updated first. */
    fun sessions(): List<TtsSession>

    /** Create or update a session (matched by id). */
    fun upsert(session: TtsSession)

    /** Remove a session by id. */
    fun delete(id: String)
}
