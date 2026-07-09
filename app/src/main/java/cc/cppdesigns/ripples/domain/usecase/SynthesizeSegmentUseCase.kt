package cc.cppdesigns.ripples.domain.usecase

import cc.cppdesigns.ripples.domain.engine.AudioInferenceEngine
import cc.cppdesigns.ripples.domain.engine.Phonemizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Synthesizes ONE short text segment to PCM: phonemize -> infer (or hand raw
 * text straight to engines that bring their own frontend — see
 * [AudioInferenceEngine.acceptsRawText]).
 *
 * Runs on Dispatchers.Default so neither phonemization nor the heavy ONNX
 * inference ever touches the UI thread. Segments are kept short by the caller
 * (see TextSplitter) so a single call stays well under the OOM ceiling.
 */
class SynthesizeSegmentUseCase(
    private val phonemizer: Phonemizer,
    private val engine: AudioInferenceEngine,
) {
    suspend operator fun invoke(
        text: String,
        locale: String,
        voiceStyleId: String,
        speed: Float,
    ): FloatArray = withContext(Dispatchers.Default) {
        if (engine.acceptsRawText) {
            engine.generateAudioFromText(text, voiceStyleId, speed)
        } else {
            engine.generateAudio(phonemizer.textToPhonemes(text, locale), voiceStyleId, speed)
        }
    }
}
