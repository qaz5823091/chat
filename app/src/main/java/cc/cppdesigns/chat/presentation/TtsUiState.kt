package cc.cppdesigns.chat.presentation

import cc.cppdesigns.chat.domain.model.ImportedModel
import cc.cppdesigns.chat.domain.model.PlaybackPhase
import cc.cppdesigns.chat.domain.model.SubtitleSegment
import cc.cppdesigns.chat.domain.model.Voice

/** Single source of truth for the TTS screen. */
data class TtsUiState(
    val models: List<ImportedModel> = emptyList(),
    val selectedModel: ImportedModel? = null,
    val voices: List<Voice> = emptyList(),
    val selectedVoice: Voice? = null,
    val text: String = DEMO_TEXT,
    val speed: Float = 1.0f,

    // Karaoke state
    val segments: List<SubtitleSegment> = emptyList(),
    val activeIndex: Int = -1,
    val segmentProgress: Float = 0f, // 0..1 within the active segment

    val phase: PlaybackPhase = PlaybackPhase.IDLE,
    val status: String? = null,
) {
    val canPlay: Boolean
        get() = selectedModel != null && selectedVoice != null && text.isNotBlank() &&
            phase != PlaybackPhase.LOADING_MODEL

    val isBusy: Boolean
        get() = phase == PlaybackPhase.LOADING_MODEL ||
            phase == PlaybackPhase.SYNTHESIZING ||
            phase == PlaybackPhase.PLAYING

    companion object {
        const val DEMO_TEXT = "你好，世界。這是一個中文語音測試,今天天氣很好。"
    }
}
