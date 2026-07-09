package cc.cppdesigns.ripples.presentation

import cc.cppdesigns.ripples.domain.model.ImportedModel
import cc.cppdesigns.ripples.domain.model.PlaybackPhase
import cc.cppdesigns.ripples.domain.model.SubtitleSegment
import cc.cppdesigns.ripples.domain.model.TtsSession
import cc.cppdesigns.ripples.domain.model.Voice

/** Single source of truth for the TTS screen. */
data class TtsUiState(
    val models: List<ImportedModel> = emptyList(),
    val selectedModel: ImportedModel? = null,
    val voices: List<Voice> = emptyList(),
    val selectedVoice: Voice? = null,
    val text: String = "",
    val speed: Float = 1.0f,

    // Session history (drawer)
    val sessions: List<TtsSession> = emptyList(),
    val currentSessionId: String? = null,

    // Karaoke state
    val segments: List<SubtitleSegment> = emptyList(),
    val activeIndex: Int = -1,
    val segmentProgress: Float = 0f, // 0..1 within the active segment

    val phase: PlaybackPhase = PlaybackPhase.IDLE,
    val isPlaying: Boolean = false,
    val status: String? = null,
) {
    val canPlay: Boolean
        get() = selectedModel != null && selectedVoice != null && text.isNotBlank() &&
            phase != PlaybackPhase.LOADING_MODEL

    val isBusy: Boolean
        get() = isPlaying ||
            phase == PlaybackPhase.LOADING_MODEL ||
            phase == PlaybackPhase.SYNTHESIZING

    companion object {
        const val DEMO_TEXT = "你好，我在銀行工作，平常喜歡聽音樂。"
    }
}
