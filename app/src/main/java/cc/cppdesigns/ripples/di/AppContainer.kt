package cc.cppdesigns.ripples.di

import android.content.Context
import cc.cppdesigns.ripples.data.audio.PcmAudioPlayer
import cc.cppdesigns.ripples.data.engine.EngineDispatcher
import cc.cppdesigns.ripples.data.engine.KokoroOnnxEngine
import cc.cppdesigns.ripples.data.engine.SherpaOnnxEngine
import cc.cppdesigns.ripples.data.engine.TextSplitter
import cc.cppdesigns.ripples.data.model.FileModelRepository
import cc.cppdesigns.ripples.data.phonemizer.ChinesePhonemizer
import cc.cppdesigns.ripples.data.session.DraftStore
import cc.cppdesigns.ripples.data.session.FileSessionRepository
import cc.cppdesigns.ripples.data.voice.FileVoiceRepository
import cc.cppdesigns.ripples.domain.engine.AudioInferenceEngine
import cc.cppdesigns.ripples.domain.engine.Phonemizer
import cc.cppdesigns.ripples.domain.repository.ModelRepository
import cc.cppdesigns.ripples.domain.repository.SessionRepository
import cc.cppdesigns.ripples.domain.repository.VoiceRepository
import cc.cppdesigns.ripples.domain.usecase.ImportModelUseCase
import cc.cppdesigns.ripples.domain.usecase.SynthesizeSegmentUseCase
import cc.cppdesigns.ripples.playback.PlaybackController

/**
 * Manual dependency container (no DI framework — keeps the app lean and 100%
 * offline with zero reflection). Wire concrete implementations to interfaces
 * here; the rest of the app depends only on the abstractions.
 *
 * [engine] and [player] are process singletons: one loaded model, one audio
 * output. [synthesizeSegmentUseCase] is built with the same [engine] instance
 * the ViewModel initializes.
 */
class AppContainer(context: Context) {

    private val appContext: Context = context.applicationContext

    val phonemizerLocale: String = "zh"

    // Real Chinese G2P (misaki-zh compatible, arrow tones). English is TODO (espeak-ng).
    // Only the Kokoro engine consumes it; sherpa engines bring their own frontend.
    private val phonemizer: Phonemizer = ChinesePhonemizer(appContext)

    // Engine family is chosen per model bundle (config.json "engine" field).
    val engine: AudioInferenceEngine = EngineDispatcher(
        kokoroFactory = { KokoroOnnxEngine() },
        sherpaFactory = { SherpaOnnxEngine() },
    )
    val player: PcmAudioPlayer = PcmAudioPlayer()

    val modelRepository: ModelRepository = FileModelRepository(appContext)
    val voiceRepository: VoiceRepository = FileVoiceRepository()
    val sessionRepository: SessionRepository = FileSessionRepository(appContext)
    val draftStore: DraftStore = DraftStore(appContext)

    val textSplitter: TextSplitter = TextSplitter(maxChars = 50)

    val importModelUseCase: ImportModelUseCase = ImportModelUseCase(modelRepository)
    val synthesizeSegmentUseCase: SynthesizeSegmentUseCase =
        SynthesizeSegmentUseCase(phonemizer, engine)

    // Process-wide playback engine (survives UI lifecycle for background audio).
    val playbackController: PlaybackController = PlaybackController(
        appContext = appContext,
        engine = engine,
        player = player,
        synthesize = synthesizeSegmentUseCase,
        locale = phonemizerLocale,
    )
}
