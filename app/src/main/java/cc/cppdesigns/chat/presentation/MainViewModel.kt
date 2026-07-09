package cc.cppdesigns.chat.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import cc.cppdesigns.chat.data.audio.PcmAudioPlayer
import cc.cppdesigns.chat.data.engine.TextSplitter
import cc.cppdesigns.chat.di.AppContainer
import cc.cppdesigns.chat.domain.engine.AudioInferenceEngine
import cc.cppdesigns.chat.domain.model.ImportMode
import cc.cppdesigns.chat.domain.model.ImportedModel
import cc.cppdesigns.chat.domain.model.PlaybackPhase
import cc.cppdesigns.chat.domain.model.SubtitleSegment
import cc.cppdesigns.chat.domain.model.Voice
import cc.cppdesigns.chat.domain.repository.ModelRepository
import cc.cppdesigns.chat.domain.repository.VoiceRepository
import cc.cppdesigns.chat.domain.usecase.ImportModelUseCase
import cc.cppdesigns.chat.domain.usecase.SynthesizeSegmentUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Orchestrates model lifecycle, incremental synthesis, and karaoke playback.
 *
 * Playback loop: split text -> for each segment, synthesize (cached) -> play
 * while advancing the active line + intra-line progress. Tapping a subtitle
 * cancels the loop and restarts it from that line (Spotify-style seek).
 */
class MainViewModel(
    private val engine: AudioInferenceEngine,
    private val player: PcmAudioPlayer,
    private val phonemizerLocale: String,
    private val modelRepository: ModelRepository,
    private val voiceRepository: VoiceRepository,
    private val importModel: ImportModelUseCase,
    private val synthesizeSegment: SynthesizeSegmentUseCase,
    private val textSplitter: TextSplitter,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TtsUiState())
    val uiState: StateFlow<TtsUiState> = _uiState.asStateFlow()

    /** PCM cache keyed by segment index; invalidated when text/model/voice changes. */
    private val pcmCache = HashMap<Int, FloatArray>()
    private var loadedModelId: String? = null
    private var playbackJob: Job? = null

    init {
        val models = modelRepository.installedModels()
        _uiState.update { it.copy(models = models) }
        models.firstOrNull()?.let { selectModel(it) }
    }

    // --- User intents ---------------------------------------------------------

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
        stop()
        pcmCache.clear()
        val voices = voiceRepository.voicesFor(model)
        _uiState.update {
            it.copy(
                selectedModel = model,
                voices = voices,
                selectedVoice = voices.firstOrNull(),
                segments = emptyList(),
                activeIndex = -1,
            )
        }
    }

    fun selectVoice(voice: Voice) {
        if (voice.id == _uiState.value.selectedVoice?.id) return
        stop()
        pcmCache.clear() // audio depends on the voice
        _uiState.update { it.copy(selectedVoice = voice) }
    }

    fun onTextChanged(text: String) {
        stop()
        pcmCache.clear()
        _uiState.update { it.copy(text = text, segments = emptyList(), activeIndex = -1) }
    }

    fun onSpeedChanged(speed: Float) {
        // Speed changes the waveform, so cached PCM is stale.
        pcmCache.clear()
        _uiState.update { it.copy(speed = speed) }
    }

    fun generateAndPlay() {
        val text = _uiState.value.text
        if (!_uiState.value.canPlay) {
            setStatus("請先匯入模型、選擇音色並輸入文字")
            return
        }
        val segments = textSplitter.split(text)
            .mapIndexed { i, s -> SubtitleSegment(index = i, text = s) }
        _uiState.update { it.copy(segments = segments, activeIndex = -1, segmentProgress = 0f) }
        playFrom(0)
    }

    /** Spotify-style tap-to-seek: interrupt current audio, resume from [index]. */
    fun onSubtitleTapped(index: Int) {
        if (index in _uiState.value.segments.indices) playFrom(index)
    }

    fun stop() {
        playbackJob?.cancel()
        playbackJob = null
        player.stop()
        _uiState.update {
            val phase = if (it.phase == PlaybackPhase.IDLE) it.phase else PlaybackPhase.STOPPED
            it.copy(phase = phase, segmentProgress = 0f)
        }
    }

    // --- Playback loop --------------------------------------------------------

    private fun playFrom(startIndex: Int) {
        playbackJob?.cancel()
        player.stop()
        playbackJob = viewModelScope.launch {
            try {
                val model = _uiState.value.selectedModel ?: return@launch
                val voice = _uiState.value.selectedVoice ?: return@launch

                ensureEngine(model)

                val segments = _uiState.value.segments
                for (i in startIndex until segments.size) {
                    val speed = _uiState.value.speed
                    _uiState.update {
                        it.copy(activeIndex = i, segmentProgress = 0f, phase = PlaybackPhase.SYNTHESIZING)
                    }

                    val pcm = pcmCache[i] ?: synthesizeSegment(
                        segments[i].text, phonemizerLocale, voice.id, speed,
                    ).also { pcmCache[i] = it }

                    markTiming(i, durationMs = pcm.size * 1000L / engine.sampleRate.coerceAtLeast(1))

                    _uiState.update { it.copy(phase = PlaybackPhase.PLAYING) }
                    val progressJob = launch {
                        player.positionFrames.collect { frames ->
                            val frac = if (pcm.isNotEmpty()) {
                                (frames.toFloat() / pcm.size).coerceIn(0f, 1f)
                            } else 0f
                            _uiState.update { it.copy(segmentProgress = frac) }
                        }
                    }
                    player.playAndAwait(pcm, engine.sampleRate)
                    progressJob.cancel()
                }
                _uiState.update {
                    it.copy(phase = PlaybackPhase.STOPPED, activeIndex = -1, segmentProgress = 0f)
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                _uiState.update { it.copy(phase = PlaybackPhase.ERROR, status = "播放失敗：${e.message}") }
            }
        }
    }

    /** Loads the model into the engine if not already loaded (heavy; off main thread). */
    private suspend fun ensureEngine(model: ImportedModel) {
        if (engine.isReady && loadedModelId == model.id) return
        _uiState.update { it.copy(phase = PlaybackPhase.LOADING_MODEL, status = "載入模型中…") }
        withContext(Dispatchers.Default) {
            engine.initialize(model.modelPath, model.configPath)
        }
        loadedModelId = model.id
        _uiState.update { it.copy(status = null) }
    }

    private fun markTiming(index: Int, durationMs: Long) {
        _uiState.update { state ->
            val updated = state.segments.toMutableList()
            if (index in updated.indices) {
                val prevEnd = if (index > 0) updated[index - 1].endMs else 0L
                updated[index] = updated[index].copy(startMs = prevEnd, durationMs = durationMs)
            }
            state.copy(segments = updated)
        }
    }

    private fun setStatus(message: String?) = _uiState.update { it.copy(status = message) }

    override fun onCleared() {
        playbackJob?.cancel()
        player.release()
        engine.release()
    }

    /** Builds a [MainViewModel] from the app-wide [AppContainer]. */
    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(MainViewModel::class.java)) { "Unknown ViewModel $modelClass" }
            return MainViewModel(
                engine = container.engine,
                player = container.player,
                phonemizerLocale = container.phonemizerLocale,
                modelRepository = container.modelRepository,
                voiceRepository = container.voiceRepository,
                importModel = container.importModelUseCase,
                synthesizeSegment = container.synthesizeSegmentUseCase,
                textSplitter = container.textSplitter,
            ) as T
        }
    }
}
