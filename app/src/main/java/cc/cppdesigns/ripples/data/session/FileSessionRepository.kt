package cc.cppdesigns.ripples.data.session

import android.content.Context
import android.util.Log
import cc.cppdesigns.ripples.domain.model.TtsSession
import cc.cppdesigns.ripples.domain.repository.SessionRepository
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Stores sessions as a JSON array in the app's private storage. */
class FileSessionRepository(context: Context) : SessionRepository {

    private val file = File(context.applicationContext.filesDir, "sessions.json")

    override fun sessions(): List<TtsSession> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                TtsSession(
                    id = o.getString("id"),
                    title = o.getString("title"),
                    text = o.getString("text"),
                    voiceId = if (o.isNull("voiceId")) null else o.getString("voiceId"),
                    speed = o.getDouble("speed").toFloat(),
                    updatedAt = o.getLong("updatedAt"),
                    customTitle = if (o.isNull("customTitle")) null else o.optString("customTitle", null),
                )
            }.sortedByDescending { it.updatedAt }
        }.getOrElse {
            Log.w(TAG, "Corrupt sessions.json; resetting", it)
            emptyList()
        }
    }

    override fun upsert(session: TtsSession) {
        val next = sessions().filter { it.id != session.id } + session
        write(next)
    }

    override fun delete(id: String) {
        write(sessions().filter { it.id != id })
    }

    private fun write(list: List<TtsSession>) {
        val arr = JSONArray()
        list.sortedByDescending { it.updatedAt }.forEach { s ->
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("title", s.title)
                    .put("text", s.text)
                    .put("voiceId", s.voiceId ?: JSONObject.NULL)
                    .put("speed", s.speed.toDouble())
                    .put("updatedAt", s.updatedAt)
                    .put("customTitle", s.customTitle ?: JSONObject.NULL),
            )
        }
        file.writeText(arr.toString())
    }

    companion object {
        private const val TAG = "FileSessionRepository"
    }
}
