package cc.cppdesigns.ripples.domain.model

/**
 * One karaoke line. Text is known up front (shown immediately); [startMs] and
 * [durationMs] are filled in lazily once the segment has been synthesized and
 * its PCM length measured, because the model gives us no per-token timestamps.
 */
data class SubtitleSegment(
    val index: Int,
    val text: String,
    val startMs: Long = 0L,
    val durationMs: Long = 0L,
) {
    val endMs: Long get() = startMs + durationMs
    val isTimed: Boolean get() = durationMs > 0L
}
