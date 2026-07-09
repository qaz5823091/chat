package cc.cppdesigns.ripples.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import cc.cppdesigns.ripples.data.engine.TextSplitter
import cc.cppdesigns.ripples.data.session.DraftStore
import cc.cppdesigns.ripples.di.AppContainer
import cc.cppdesigns.ripples.domain.model.ImportMode
import cc.cppdesigns.ripples.domain.model.ImportedModel
import cc.cppdesigns.ripples.domain.model.SubtitleSegment
import cc.cppdesigns.ripples.domain.model.TtsSession
import cc.cppdesigns.ripples.domain.model.Voice
import cc.cppdesigns.ripples.domain.repository.ModelRepository
import cc.cppdesigns.ripples.domain.repository.SessionRepository
import cc.cppdesigns.ripples.domain.repository.VoiceRepository
import cc.cppdesigns.ripples.domain.usecase.ImportModelUseCase
import cc.cppdesigns.ripples.playback.PlaybackController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Owns the editor + session/draft state, and drives playback through the
 * process-wide [PlaybackController] (so audio survives backgrounding). Mirrors
 * the controller's playback state into [uiState] for the karaoke UI.
 */
class MainViewModel(
    private val modelRepository: ModelRepository,
    private val voiceRepository: VoiceRepository,
    private val sessionRepository: SessionRepository,
    private val draftStore: DraftStore,
    private val importModel: ImportModelUseCase,
    private val textSplitter: TextSplitter,
    private val playback: PlaybackController,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TtsUiState())
    val uiState: StateFlow<TtsUiState> = _uiState.asStateFlow()

    private var pendingVoiceId: String? = null

    init {
        val draft = draftStore.load()
        pendingVoiceId = draft?.voiceId
        _uiState.update {
            it.copy(
                models = modelRepository.installedModels(),
                sessions = sessionRepository.sessions(),
                text = draft?.text ?: TtsUiState.DEMO_TEXT,
                speed = draft?.speed ?: 1.0f,
                currentSessionId = draft?.sessionId,
            )
        }
        _uiState.value.models.firstOrNull()?.let { selectModel(it) }

        // Mirror playback state (activeIndex / progress / phase / isPlaying) into the UI.
        viewModelScope.launch {
            playback.state.collect { ps ->
                _uiState.update {
                    it.copy(
                        activeIndex = ps.activeIndex,
                        segmentProgress = ps.progress,
                        phase = ps.phase,
                        isPlaying = ps.isPlaying,
                    )
                }
            }
        }
    }

    // --- Session / draft ----------------------------------------------------------

    fun newSession() {
        playback.stop()
        _uiState.update {
            it.copy(text = "", currentSessionId = null, segments = emptyList(), activeIndex = -1)
        }
        persistDraft()
    }

    fun loadSession(id: String) {
        val session = sessionRepository.sessions().firstOrNull { it.id == id } ?: return
        playback.stop()
        val voice = _uiState.value.voices.firstOrNull { it.id == session.voiceId }
            ?: _uiState.value.selectedVoice
        _uiState.update {
            it.copy(
                text = session.text,
                speed = session.speed,
                selectedVoice = voice,
                currentSessionId = id,
                segments = emptyList(),
                activeIndex = -1,
            )
        }
        persistDraft()
    }

    fun deleteSession(id: String) {
        sessionRepository.delete(id)
        _uiState.update { it.copy(sessions = sessionRepository.sessions()) }
        if (_uiState.value.currentSessionId == id) newSession()
    }

    // --- Model / voice / text / speed --------------------------------------------

    fun onImportPicked(treeUri: String, mode: ImportMode, deleteSourceAfterCopy: Boolean) {
        viewModelScope.launch {
            setStatus("匯入模型中…")
            runCatching { importModel(treeUri, mode, deleteSourceAfterCopy) }
                .onSuccess { model ->
                    _uiState.update { it.copy(models = modelRepository.installedModels()) }
                    selectModel(model)
                    setStatus("已匯入：${model.displayName}")
                }
                .onFailure { setStatus("匯入失敗：${it.message}") }
        }
    }

    fun selectModel(model: ImportedModel) {
        playback.stop()
        val voices = voiceRepository.voicesFor(model)
        val chosen = voices.firstOrNull { it.id == pendingVoiceId } ?: voices.firstOrNull()
        pendingVoiceId = null
        _uiState.update {
            it.copy(
                selectedModel = model,
                voices = voices,
                selectedVoice = chosen,
                segments = emptyList(),
                activeIndex = -1,
            )
        }
        persistDraft()
    }

    fun selectVoice(voice: Voice) {
        if (voice.id == _uiState.value.selectedVoice?.id) return
        playback.stop()
        _uiState.update { it.copy(selectedVoice = voice, segments = emptyList(), activeIndex = -1) }
        persistDraft()
    }

    fun onTextChanged(text: String) {
        playback.stop()
        _uiState.update { it.copy(text = text, segments = emptyList(), activeIndex = -1) }
        persistDraft()
    }

    fun onSpeedChanged(speed: Float) {
        _uiState.update { it.copy(speed = speed) }
        persistDraft()
    }

    // --- Playback controls (delegated to PlaybackController) ----------------------

    /** Single primary button: generate → pause → resume. */
    fun onPrimaryAction() {
        val s = _uiState.value
        when {
            s.isPlaying -> playback.pause()
            s.segments.isNotEmpty() -> playback.resume()
            else -> generateAndPlay()
        }
    }

    fun generateAndPlay() {
        val s = _uiState.value
        val model = s.selectedModel
        val voice = s.selectedVoice
        if (model == null || voice == null || s.text.isBlank()) {
            setStatus("請先匯入模型、選擇音色並輸入文字")
            return
        }
        val texts = textSplitter.split(s.text)
        val segments = texts.mapIndexed { i, t -> SubtitleSegment(index = i, text = t) }
        _uiState.update { it.copy(segments = segments, activeIndex = -1, segmentProgress = 0f) }
        saveCurrentAsSession()
        playback.start(titleOf(s.text), texts, model, voice.id, s.speed)
    }

    fun onSubtitleTapped(index: Int) = playback.seekTo(index)

    fun nextSentence() = playback.next()

    fun previousSentence() = playback.previous()

    fun stop() {
        playback.stop()
        _uiState.update { it.copy(segments = emptyList(), activeIndex = -1, segmentProgress = 0f) }
    }

    // --- Persistence helpers ------------------------------------------------------

    private fun saveCurrentAsSession() {
        val s = _uiState.value
        if (s.text.isBlank()) return
        val id = s.currentSessionId ?: UUID.randomUUID().toString()
        // Preserve a user-given name across re-submits.
        val existingCustom = sessionRepository.sessions().firstOrNull { it.id == id }?.customTitle
        sessionRepository.upsert(
            TtsSession(
                id = id,
                title = titleOf(s.text),
                text = s.text,
                voiceId = s.selectedVoice?.id,
                speed = s.speed,
                updatedAt = System.currentTimeMillis(),
                customTitle = existingCustom,
            ),
        )
        _uiState.update { it.copy(currentSessionId = id, sessions = sessionRepository.sessions()) }
        persistDraft()
    }

    /** Give a session a custom name (blank clears it → falls back to the auto title). */
    fun renameSession(id: String, newTitle: String) {
        val session = sessionRepository.sessions().firstOrNull { it.id == id } ?: return
        sessionRepository.upsert(session.copy(customTitle = newTitle.trim().ifBlank { null }))
        _uiState.update { it.copy(sessions = sessionRepository.sessions()) }
    }

    private fun persistDraft() {
        val s = _uiState.value
        draftStore.save(s.text, s.currentSessionId, s.selectedVoice?.id, s.speed)
    }

    private fun titleOf(text: String): String {
        val firstLine = text.trim().lineSequence().firstOrNull()?.trim().orEmpty()
        return when {
            firstLine.isEmpty() -> "未命名"
            firstLine.length <= 24 -> firstLine
            else -> firstLine.take(24) + "…"
        }
    }

    private fun setStatus(message: String?) = _uiState.update { it.copy(status = message) }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(MainViewModel::class.java)) { "Unknown ViewModel $modelClass" }
            return MainViewModel(
                modelRepository = container.modelRepository,
                voiceRepository = container.voiceRepository,
                sessionRepository = container.sessionRepository,
                draftStore = container.draftStore,
                importModel = container.importModelUseCase,
                textSplitter = container.textSplitter,
                playback = container.playbackController,
            ) as T
        }
    }
}
