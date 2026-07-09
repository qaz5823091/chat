package cc.cppdesigns.ripples.playback

import android.content.Context
import android.content.Intent
import android.util.Log
import cc.cppdesigns.ripples.data.audio.PcmAudioPlayer
import cc.cppdesigns.ripples.domain.engine.AudioInferenceEngine
import cc.cppdesigns.ripples.domain.model.ImportedModel
import cc.cppdesigns.ripples.domain.model.PlaybackPhase
import cc.cppdesigns.ripples.domain.usecase.SynthesizeSegmentUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Process-wide playback engine, independent of the UI lifecycle so audio keeps
 * going when the app is backgrounded or its task is removed. Owns the segment
 * queue, the synthesize→play loop, and starts/stops [PlaybackService] (the
 * foreground service that shows the media notification).
 *
 * Pause is sentence-granular: pausing stops the current sentence and resume
 * replays it from its start (sentences are short; this matches the app's
 * tap-to-seek-by-sentence model).
 */
class PlaybackController(
    private val appContext: Context,
    private val engine: AudioInferenceEngine,
    private val player: PcmAudioPlayer,
    private val synthesize: SynthesizeSegmentUseCase,
    private val locale: String,
) {
    data class State(
        val title: String = "",
        val segments: List<String> = emptyList(),
        val activeIndex: Int = -1,
        val isPlaying: Boolean = false,
        val progress: Float = 0f,
        val phase: PlaybackPhase = PlaybackPhase.IDLE,
    ) {
        val hasQueue: Boolean get() = segments.isNotEmpty()
        val currentText: String? get() = segments.getOrNull(activeIndex)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val pcmCache = HashMap<Int, FloatArray>()
    private var model: ImportedModel? = null
    private var voiceId: String = ""
    private var speed: Float = 1f
    private var loadedModelId: String? = null
    private var job: Job? = null

    /** Load a new queue and start playing from the top. */
    fun start(title: String, segments: List<String>, model: ImportedModel, voiceId: String, speed: Float) {
        job?.cancel()
        pcmCache.clear()
        this.model = model
        this.voiceId = voiceId
        this.speed = speed
        _state.value = State(title = title, segments = segments)
        playFrom(0)
    }

    fun seekTo(index: Int) {
        if (index in _state.value.segments.indices) playFrom(index)
    }

    fun next() = seekTo(_state.value.activeIndex + 1)

    fun previous() = seekTo((_state.value.activeIndex - 1).coerceAtLeast(0))

    fun pause() {
        job?.cancel()
        job = null
        player.stop()
        // Keep the queue + activeIndex so the notification stays and can resume.
        _state.update { it.copy(isPlaying = false, phase = PlaybackPhase.STOPPED) }
    }

    fun resume() {
        if (_state.value.hasQueue) playFrom(_state.value.activeIndex.coerceAtLeast(0))
    }

    fun togglePlayPause() {
        if (_state.value.isPlaying) pause() else resume()
    }

    fun stop() {
        job?.cancel()
        job = null
        player.stop()
        _state.update { it.copy(isPlaying = false, activeIndex = -1, progress = 0f, phase = PlaybackPhase.IDLE) }
        stopService()
    }

    private fun playFrom(startIndex: Int) {
        val m = model ?: return
        job?.cancel()
        player.stop()
        startService()
        job = scope.launch {
            try {
                ensureEngine(m)
                val segs = _state.value.segments
                for (i in startIndex until segs.size) {
                    _state.update {
                        it.copy(activeIndex = i, progress = 0f, isPlaying = true, phase = PlaybackPhase.SYNTHESIZING)
                    }
                    val pcm = pcmCache[i] ?: synthesize(segs[i], locale, voiceId, speed).also { pcmCache[i] = it }
                    _state.update { it.copy(phase = PlaybackPhase.PLAYING) }
                    val progressJob = launch {
                        player.positionFrames.collect { frames ->
                            val frac = if (pcm.isNotEmpty()) (frames.toFloat() / pcm.size).coerceIn(0f, 1f) else 0f
                            _state.update { it.copy(progress = frac) }
                        }
                    }
                    player.playAndAwait(pcm, engine.sampleRate)
                    progressJob.cancel()
                }
                _state.update {
                    it.copy(isPlaying = false, activeIndex = -1, progress = 0f, phase = PlaybackPhase.STOPPED)
                }
                stopService()
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                Log.w(TAG, "playback failed", e)
                _state.update { it.copy(isPlaying = false, phase = PlaybackPhase.ERROR) }
                stopService()
            }
        }
    }

    private suspend fun ensureEngine(m: ImportedModel) {
        if (engine.isReady && loadedModelId == m.id) return
        _state.update { it.copy(phase = PlaybackPhase.LOADING_MODEL) }
        withContext(Dispatchers.Default) { engine.initialize(m.modelPath, m.configPath) }
        loadedModelId = m.id
    }

    private fun startService() {
        runCatching {
            appContext.startForegroundService(Intent(appContext, PlaybackService::class.java))
        }.onFailure { Log.w(TAG, "startForegroundService failed", it) }
    }

    private fun stopService() {
        runCatching { appContext.stopService(Intent(appContext, PlaybackService::class.java)) }
    }

    companion object {
        private const val TAG = "PlaybackController"
    }
}
