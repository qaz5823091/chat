package cc.cppdesigns.ripples.data.engine

/**
 * Splits a long document into short segments for safe, incremental inference.
 *
 * Why: feeding a whole document to the model at once blows up peak memory and
 * risks an OOM crash on-device. We cut on punctuation first, and hard-cap each
 * segment at [maxChars] characters (spec: "< 50 字"). Each segment doubles as a
 * karaoke subtitle line.
 */
class TextSplitter(
    private val maxChars: Int = 50,
) {
    // Strong sentence boundaries — always cut here.
    private val hardBreakers = charArrayOf('。', '！', '？', '!', '?', '.', ';', '；', '\n')

    // Soft boundaries — cut here only once we're already near the length cap.
    private val softBreakers = charArrayOf('，', '、', ',', '：', ':', ' ', '\t')

    fun split(text: String): List<String> {
        val segments = ArrayList<String>()
        val buf = StringBuilder()

        fun flush() {
            val s = buf.toString().trim()
            if (s.isNotEmpty()) segments.add(s)
            buf.setLength(0)
        }

        for (ch in text) {
            buf.append(ch)
            when {
                ch in hardBreakers -> flush()
                buf.length >= maxChars && ch in softBreakers -> flush()
                // Absolute safety valve for text with no punctuation at all.
                buf.length >= maxChars * 2 -> flush()
            }
        }
        flush()
        return segments
    }
}
