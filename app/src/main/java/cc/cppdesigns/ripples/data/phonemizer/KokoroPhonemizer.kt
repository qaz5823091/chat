package cc.cppdesigns.ripples.data.phonemizer

import android.util.Log
import cc.cppdesigns.ripples.domain.engine.Phonemizer

/**
 * Placeholder Chinese/Latin phonemizer.
 *
 * ⚠️ PRODUCTION GAP — read before shipping:
 * Real Kokoro phonemization for Chinese needs a full Han→pinyin dictionary with
 * tone handling plus a G2P step (the reference pipeline uses `misaki`, i.e.
 * jieba + pypinyin, or eSpeak-NG for IPA). That table is thousands of entries
 * and cannot live inline. Two production paths, both 100% offline:
 *   1. Bundle a pinyin dictionary as an app asset and load it here, or
 *   2. Ship a tiny C++ G2P lib via JNI (the spec's "輕量化 C++ 庫" option).
 *
 * This implementation only covers a handful of demo characters + Latin
 * pass-through so the pipeline is exercisable end-to-end. Unknown CJK chars are
 * counted and dropped, and the engine maps whatever it can't find to <unk>.
 */
class KokoroPhonemizer : Phonemizer {

    /** Pause marker emitted for punctuation; the engine maps it to a silence token. */
    private val pause = "_"

    // Tiny demo dictionary (toneless pinyin letters). NOT production data.
    private val demoHanPinyin: Map<Char, String> = mapOf(
        '你' to "ni", '好' to "hao", '世' to "shi", '界' to "jie",
        '我' to "wo", '是' to "shi", '中' to "zhong", '文' to "wen",
        '語' to "yu", '音' to "yin", '測' to "ce", '試' to "shi",
        '大' to "da", '家' to "jia", '早' to "zao", '安' to "an",
    )

    override fun textToPhonemes(text: String, locale: String): List<String> {
        val out = ArrayList<String>()
        var unknownCjk = 0

        for (ch in text) {
            when {
                ch.isWhitespace() -> { /* skip; handled by pause on punctuation */ }
                ch.isLetter() && ch.code < 0x80 -> out += ch.lowercaseChar().toString() // Latin
                isCjk(ch) -> {
                    val py = demoHanPinyin[ch]
                    if (py != null) {
                        // "你" -> n,i ; "好" -> h,a,o  (spec example shape)
                        py.forEach { out += it.toString() }
                    } else {
                        unknownCjk++
                    }
                }
                isPunctuation(ch) -> if (out.lastOrNull() != pause) out += pause
            }
        }
        if (unknownCjk > 0) {
            Log.w(TAG, "$unknownCjk CJK char(s) had no pinyin mapping (placeholder dict). See class doc.")
        }
        return out
    }

    private fun isCjk(ch: Char): Boolean = ch.code in 0x4E00..0x9FFF
    private fun isPunctuation(ch: Char): Boolean =
        !ch.isLetterOrDigit() && !ch.isWhitespace()

    companion object {
        private const val TAG = "KokoroPhonemizer"
    }
}
