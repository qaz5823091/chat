package cc.cppdesigns.ripples.domain.model

/** High-level playback lifecycle for the karaoke player. */
enum class PlaybackPhase {
    IDLE,
    LOADING_MODEL,
    SYNTHESIZING,
    PLAYING,
    STOPPED,
    ERROR,
}
