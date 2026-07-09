package cc.cppdesigns.ripples.domain.engine

/**
 * Strategy seam #1 — text processing.
 *
 * Converts human text into the phoneme symbols a TTS model understands.
 * Swap implementations per language / model family (e.g. a pinyin-based
 * Chinese phonemizer vs. an eSpeak-NG IPA phonemizer) without touching the
 * inference engine or the player.
 */
interface Phonemizer {
    /**
     * @param text   raw user text for a single, already-split short segment.
     * @param locale BCP-47-ish tag, e.g. "zh", "en-us".
     * @return ordered phoneme tokens, e.g. "你好" -> ["n","i","h","a","o"].
     */
    fun textToPhonemes(text: String, locale: String): List<String>
}
