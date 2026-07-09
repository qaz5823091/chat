package cc.cppdesigns.ripples.data.phonemizer

import android.content.Context
import android.util.Log
import cc.cppdesigns.ripples.domain.engine.Phonemizer
import org.json.JSONObject

/**
 * Mandarin Chinese G2P producing Kokoro-compatible IPA with misaki-zh arrow
 * tones (→ ↗ ↓ ↘). Word-aware, so heteronyms (多音字) are resolved by context.
 *
 * Pipeline (all data precomputed offline with the official misaki-zh):
 *   1. Traditional → Simplified per char (trad2simp.json), because misaki/
 *      pypinyin's phrase dictionary is Simplified. Pronunciation is identical.
 *   2. Greedy longest-match over a word table (zh_words.json, ~47k words) —
 *      approximates jieba segmentation and picks the correct reading, e.g.
 *      銀行→háng, 音樂→yuè, 長度→cháng vs 長大→zhǎng, 重新→chóng.
 *   3. Fallback to a per-char table (zh_g2p.json, ~21k chars) for the rest.
 *   4. Char-by-char tokenization; the engine maps each token to a vocab id.
 *
 * Limitations: cross-word tone sandhi (三声连读) is not applied — this matches
 * misaki/Kokoro's citation-tone training convention. English/Latin is not
 * phonemized (needs espeak-ng); ASCII passes through best-effort.
 */
class ChinesePhonemizer(context: Context) : Phonemizer {

    private val appContext = context.applicationContext

    private class Tables(
        val chars: Map<Char, String>,
        val words: Map<String, String>,
        val trad2simp: Map<Char, Char>,
        val maxWordLen: Int,
    )

    private val tables: Tables by lazy { load() }

    // Ported from misaki-zh ZHG2P.map_punctuation (vocab-safe targets only).
    private val punctuation = mapOf(
        '、' to ", ", '，' to ", ", '。' to ". ", '．' to ". ",
        '！' to "! ", '：' to ": ", '；' to "; ", '？' to "? ",
        '《' to " “", '》' to "” ", '「' to " “", '」' to "” ",
        '（' to " (", '）' to ") ",
    )

    override fun textToPhonemes(text: String, locale: String): List<String> {
        val t = tables

        // 1. Traditional → Simplified (per char; non-CJK passes through).
        val s = buildString(text.length) {
            for (ch in text) append(t.trad2simp[ch] ?: ch)
        }

        // 2. Greedy longest word match → 3. char fallback.
        val out = StringBuilder(s.length * 3)
        var i = 0
        var unmapped = 0
        while (i < s.length) {
            var matched = false
            var len = minOf(t.maxWordLen, s.length - i)
            while (len >= 2) {
                val ipa = t.words[s.substring(i, i + len)]
                if (ipa != null) {
                    out.append(ipa)
                    i += len
                    matched = true
                    break
                }
                len--
            }
            if (matched) continue

            val ch = s[i]
            when {
                t.chars.containsKey(ch) -> out.append(t.chars[ch])
                punctuation.containsKey(ch) -> out.append(punctuation[ch])
                ch.isWhitespace() -> out.append(' ')
                ch.code < 0x80 -> out.append(ch) // best-effort ASCII (English TODO: espeak-ng)
                else -> unmapped++
            }
            i++
        }
        if (unmapped > 0) Log.w(TAG, "$unmapped char(s) had no IPA mapping (rare/ext CJK)")

        // Kokoro tokenizes phonemes one Unicode char at a time.
        return out.toString().map { it.toString() }
    }

    private fun load(): Tables {
        val chars = HashMap<Char, String>(32 * 1024)
        readInto("zh_g2p.json") { k, v -> if (k.length == 1) chars[k[0]] = v }
        val words = HashMap<String, String>(64 * 1024)
        readInto("zh_words.json") { k, v -> words[k] = v }
        val t2s = HashMap<Char, Char>(8 * 1024)
        readInto("trad2simp.json") { k, v -> if (k.length == 1 && v.length == 1) t2s[k[0]] = v[0] }
        val maxWordLen = words.keys.maxOfOrNull { it.length } ?: 8
        Log.i(TAG, "Loaded chars=${chars.size} words=${words.size} trad2simp=${t2s.size} maxWordLen=$maxWordLen")
        return Tables(chars, words, t2s, maxWordLen)
    }

    /** Reads a flat {string: string} JSON asset. */
    private fun readInto(asset: String, put: (String, String) -> Unit) {
        val obj = JSONObject(appContext.assets.open(asset).bufferedReader().use { it.readText() })
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            put(k, obj.getString(k))
        }
    }

    companion object {
        private const val TAG = "ChinesePhonemizer"
    }
}
