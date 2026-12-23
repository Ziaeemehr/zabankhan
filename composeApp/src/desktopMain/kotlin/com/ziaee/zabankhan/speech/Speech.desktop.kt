package com.ziaee.zabankhan.speech

import androidx.compose.runtime.*
import com.ziaee.zabankhan.lang.LanguageSpec
import kotlinx.coroutines.*

actual fun createSpeechRecognizer(): SpeechRecognizer = VoskRecognizer()
actual fun createDictationRecognizer(): SpeechRecognizer = VoskRecognizer()
actual fun createVoiceRecorder(): SpeechRecognizer = DesktopVoiceRecorder()
actual fun recognitionSupport(language: LanguageSpec): RecognitionSupport =
    RecognitionSupport(downloadableModels = true, systemAvailable = false, onDeviceAvailable = language.offlineSpeechModel != null)

actual fun createLocalTts(): Tts? = com.ziaee.zabankhan.speech.local.DesktopLocalTts()
actual val localTtsSupported: Boolean = true
@Composable actual fun LocalTtsSettings(language: LanguageSpec) = com.ziaee.zabankhan.speech.local.XttsSettingsUi(language)
@Composable actual fun rememberSystemDictation(onResult: (Result<String>) -> Unit): ((String) -> Unit)? = null
@Composable actual fun rememberMicPermission(): MicPermission = rememberVoiceRecordingPermission()
@Composable actual fun rememberVoiceRecordingPermission(onResult: (Boolean) -> Unit): MicPermission {
    val callback by rememberUpdatedState(onResult)
    var available by remember { mutableStateOf(desktopMicAvailable()) }
    return object : MicPermission {
        override val granted get() = available
        override fun request() {
            available = desktopMicAvailable()
            callback(available)
        }
    }
}

private class DesktopVoiceRecorder : SpeechRecognizer {
    private var stopped: CompletableDeferred<Unit>? = null
    private var recording: ShortArray? = null
    override val hasRecording get() = recording != null
    override suspend fun listenOnce(langCode: String, maxMs: Long) = recordOnce(langCode, maxMs)
    override suspend fun recordOnce(langCode: String, maxMs: Long): Result<RecognizedSpeech> {
        val mic = MicRecorder()
        val end = CompletableDeferred<Unit>()
        stopped?.complete(Unit)
        stopped = end
        clearRecording()
        return try {
            withContext(Dispatchers.IO) { mic.start() }
            withTimeoutOrNull(maxMs.coerceIn(1, 30_000)) { end.await() }
            val pcm = withContext(Dispatchers.IO) { mic.stop() }
            if (stopped === end) recording = pcm
            Result.success(RecognizedSpeech("", durationMsOf(pcm.size)))
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { Result.failure(e) }
        finally {
            if (stopped === end) stopped = null
            withContext(NonCancellable + Dispatchers.IO) { mic.cancel() }
        }
    }
    override fun stop() { stopped?.complete(Unit) }
    override fun replay() { recording?.let(PcmPlayer::play) }
    override fun stopReplay() = PcmPlayer.stop()
    override fun clearRecording() { stopReplay(); recording = null }
}
