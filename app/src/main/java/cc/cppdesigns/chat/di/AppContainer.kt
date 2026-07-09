package cc.cppdesigns.chat.di

import android.content.Context
import cc.cppdesigns.chat.data.audio.PcmAudioPlayer
import cc.cppdesigns.chat.data.engine.KokoroOnnxEngine
import cc.cppdesigns.chat.data.engine.TextSplitter
import cc.cppdesigns.chat.data.model.FileModelRepository
import cc.cppdesigns.chat.data.phonemizer.ChinesePhonemizer
import cc.cppdesigns.chat.data.session.DraftStore
import cc.cppdesigns.chat.data.session.FileSessionRepository
import cc.cppdesigns.chat.data.voice.FileVoiceRepository
import cc.cppdesigns.chat.domain.engine.AudioInferenceEngine
import cc.cppdesigns.chat.domain.engine.Phonemizer
import cc.cppdesigns.chat.domain.repository.ModelRepository
import cc.cppdesigns.chat.domain.repository.SessionRepository
import cc.cppdesigns.chat.domain.repository.VoiceRepository
import cc.cppdesigns.chat.domain.usecase.ImportModelUseCase
import cc.cppdesigns.chat.domain.usecase.SynthesizeSegmentUseCase
import cc.cppdesigns.chat.playback.PlaybackController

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
    private val phonemizer: Phonemizer = ChinesePhonemizer(appContext)
    val engine: AudioInferenceEngine = KokoroOnnxEngine()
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
