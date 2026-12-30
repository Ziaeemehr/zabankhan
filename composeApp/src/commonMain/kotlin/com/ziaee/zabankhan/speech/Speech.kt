package com.ziaee.zabankhan.speech

import androidx.compose.runtime.Composable
import com.ziaee.zabankhan.lang.Languages
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow

data class TtsVoice(val id: String, val name: String)
enum class SpeechAudioStatus { IDLE, PREPARING, READY, ERROR }

private val idleAudioStatus = MutableStateFlow(SpeechAudioStatus.IDLE)
private val idleSynthesisProgress = MutableStateFlow<Float?>(null)

interface Tts {
    val audioStatus: StateFlow<SpeechAudioStatus> get() = idleAudioStatus
    val synthesisProgress: StateFlow<Float?> get() = idleSynthesisProgress
    /** Device speech APIs do not expose a seekable audio timeline. */
    fun seekBy(deltaMs: Long): Boolean = false
    /** Returns true when active audio was paused and can be resumed. */
    fun pause(): Boolean = false
    fun resume(): Boolean = false
    suspend fun prepare(text: String, langCode: String, rate: Float): Result<Unit> = Result.success(Unit)
    fun setAudioDocument(owner: String?) {}
    fun releaseAudioDocument(owner: String) { setAudioDocument(null) }
    fun setAudioPinned(pinned: Boolean) {}
    val speakingRange: StateFlow<IntRange?>
    val isSpeaking: StateFlow<Boolean>
    fun speak(text: String, langCode: String, rate: Float, onDone: () -> Unit) =
        speak(text, langCode, rate, onError = {}, onDone = onDone)
    fun speak(text: String, langCode: String, rate: Float, onError: () -> Unit, onDone: () -> Unit)
    fun playRecording(path: String, langCode: String, rate: Float, onError: () -> Unit, onDone: () -> Unit): Boolean = false
    fun stop()
    fun voices(langCode: String): List<TtsVoice>
    fun setVoice(id: String?)
    /** Warm caches for text likely spoken next (online voice); no-op for device voices. */
    fun prefetch(text: String, langCode: String, rate: Float) {}
    /** False while this voice is still loading (the call starts the loading); another voice should speak meanwhile. */
    fun readyOrWarmUp(): Boolean = true
}
expect fun createDeviceTts(): Tts
expect fun createLocalTts(): Tts?
fun createTts(): Tts = SpeechEngine.current ?: createDeviceTts()

/** [alternatives] are other hypotheses for the same audio, best first; empty when the engine gives only [text]. */
data class RecognizedSpeech(val text: String, val durationMs: Long, val alternatives: List<String> = emptyList())
interface SpeechRecognizer {
    /** Set before [listenOnce] to follow the take while the learner speaks; engines without live output ignore it. */
    var live: LiveSpeech?
        get() = null
        set(_) {}
    suspend fun listenOnce(langCode: String, maxMs: Long = 15000): Result<RecognizedSpeech>
    suspend fun recordOnce(langCode: String, maxMs: Long = 15000): Result<RecognizedSpeech> =
        Result.failure(UnsupportedOperationException("Recording is unavailable"))
    fun stop()
    val hasRecording: Boolean get() = false
    fun replay() {}
    fun stopReplay() {}
    fun clearRecording() {}
}
expect fun createSpeechRecognizer(): SpeechRecognizer
expect fun createDictationRecognizer(): SpeechRecognizer
expect fun createVoiceRecorder(): SpeechRecognizer
interface MicPermission {
    val granted: Boolean
    fun request()
}
@Composable expect fun rememberMicPermission(): MicPermission
/** System voice-typing screen (online, supports Persian); null where the platform has none. Returns a launcher taking a BCP-47 locale. */
@Composable expect fun rememberSystemDictation(onResult: (Result<String>) -> Unit): ((String) -> Unit)?
@Composable expect fun rememberVoiceRecordingPermission(onResult: (Boolean) -> Unit = {}): MicPermission

fun learningSpeechLanguage(code: String) = requireNotNull(Languages.learnable.firstOrNull { it.code == code }) {
    "Speech is available only for learning languages"
}
