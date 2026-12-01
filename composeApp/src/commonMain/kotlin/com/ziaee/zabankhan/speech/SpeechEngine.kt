package com.ziaee.zabankhan.speech

import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.speech.edge.EdgeTts
import com.ziaee.zabankhan.speech.offline.OfflineVoicePolicy
import com.ziaee.zabankhan.speech.offline.VoiceEngine
import com.ziaee.zabankhan.speech.offline.offlineFrenchAvailable
import com.ziaee.zabankhan.content.deckClipName
import com.ziaee.zabankhan.pdf.AppFiles
import kotlinx.coroutines.*
import okio.FileSystem
import okio.Path.Companion.toPath
import kotlinx.coroutines.flow.*
import kotlin.coroutines.resume

object SpeechEngine {
    internal var current: SelectedTts? = null
    val onlineUnavailable = MutableStateFlow(false)
    fun configure(settings: AppSettings) { RecognitionSettings.engine = settings.speechRecognitionEngine; current?.configure(settings) }
}

/** A single router is used by every speech caller, including dictionary and shadowing. */
class SelectedTts(private val online: EdgeTts, private val device: Tts, private val scope: CoroutineScope, private val local: Tts? = null,
    private val offline: Tts? = null, private val internetAvailable: () -> Boolean = { true }, private val modelPresent: () -> Boolean = { false }) : Tts {
    private val range = MutableStateFlow<IntRange?>(null)
    private val speaking = MutableStateFlow(false)
    override val speakingRange = range.asStateFlow()
    override val isSpeaking = speaking.asStateFlow()
    private var settings = AppSettings()
    private var voice: String? = null
    private var job: Job? = null
    private val recordingPlayer by lazy { createAudioPlayer() }
    private var playingRecording = false
    private var generation = 0
    val offlineSwitchedNotice = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var activeEngine: Tts? = null
    private val selected get() = when (settings.voiceEngine) {
        "online" -> online
        "local" -> local ?: device
        else -> device
    }
    override val audioStatus get() = activeEngine?.audioStatus ?: selected.audioStatus
    override val synthesisProgress get() = activeEngine?.synthesisProgress ?: selected.synthesisProgress
    override fun seekBy(deltaMs: Long): Boolean =
        if (playingRecording) recordingPlayer.seekBy(deltaMs)
        else settings.voiceEngine == "online" && online.seekBy(deltaMs)
    override fun setAudioDocument(owner: String?) { if (settings.voiceEngine == "online") online.setAudioDocument(owner) }
    override fun releaseAudioDocument(owner: String) = online.releaseAudioDocument(owner)
    override fun setAudioPinned(pinned: Boolean) { if (settings.voiceEngine == "online") online.setAudioPinned(pinned) }
    override suspend fun prepare(text: String, langCode: String, rate: Float): Result<Unit> {
        if (settings.voiceEngine != "online") return Result.failure(IllegalStateException("This voice engine has no downloadable audio"))
        online.setVoice(voice)
        return online.prepare(text, langCode, rate)
    }
    fun configure(value: AppSettings) {
        // configure runs on every App recomposition; only an engine switch invalidates the voice id.
        if (value.voiceEngine != settings.voiceEngine) { stop(); voice = null }
        settings = value
    }
    override fun voices(langCode: String) =
        if (settings.voiceEngine == "offline" && settings.offlineFrenchAvailable && OfflineVoicePolicy.supportsLanguage(langCode))
            (offline ?: device).voices(langCode)
        else selected.voices(langCode)
    override fun setVoice(id: String?) { voice = id }
    override fun prefetch(text: String, langCode: String, rate: Float) {
        if (settings.voiceEngine == "online") { online.setVoice(voice); online.prefetch(text, langCode, rate) }
    }
    override fun speak(text: String, langCode: String, rate: Float, onError: () -> Unit, onDone: () -> Unit) {
        val clip = runCatching { "${AppFiles.filesDir}/dataset_packs/$langCode/audio/${deckClipName(text)}" }.getOrNull()
        if (clip != null && FileSystem.SYSTEM.exists(clip.toPath()) && playRecording(clip, langCode, rate, onError, onDone)) return
        speakWithEngine(text, langCode, rate, settings.voiceEngine, voice, preview = false, onError, onDone)
    }

    internal fun preview(text: String, langCode: String, rate: Float, engine: String, voiceId: String?) {
        speakWithEngine(text, langCode, rate, engine, voiceId, preview = true, onError = {}, onDone = {})
    }

    private fun speakWithEngine(
        text: String, langCode: String, rate: Float, requestedEngine: String, requestedVoice: String?,
        preview: Boolean, onError: () -> Unit, onDone: () -> Unit,
    ) {
        learningSpeechLanguage(langCode)
        val previous = job
        stop()
        SpeechActivity.speaking(langCode)
        val token = generation
        speaking.value = true
        job = scope.launch {
            previous?.join()
            ensureActive()
            var completed = false
            var resumeAt = 0
            try {
                // Online samples stay with Edge even when connectivity is reported unavailable.
                val choice = OfflineVoicePolicy.chooseDecision(
                    requestedEngine, preview || internetAvailable(), settings.offlineFrenchAvailable,
                    offline != null && modelPresent(), langCode,
                )
                if (choice.engine == VoiceEngine.OFFLINE_FRENCH && offline != null) {
                    if (choice.switchedBecauseOffline) offlineSwitchedNotice.tryEmit(Unit)
                    activeEngine = offline
                    val tracking = launch { offline.speakingRange.collect { range.value = it } }
                    try {
                        completed = suspendCancellableCoroutine { continuation ->
                            offline.speak(text, langCode, rate,
                                onError = { if (continuation.isActive) continuation.resume(false) },
                                onDone = { if (continuation.isActive) continuation.resume(true) })
                        }
                    } finally { tracking.cancelAndJoin(); range.value = null; activeEngine = null }
                } else if (choice.engine == VoiceEngine.LOCAL) {
                    val active = local ?: device
                    activeEngine = active
                    val tracking = launch { active.speakingRange.collect { range.value = it } }
                    try {
                        suspendCancellableCoroutine<Boolean> { continuation ->
                            active.setVoice(requestedVoice?.takeIf { id -> active.voices(langCode).any { it.id == id } })
                            active.speak(text, langCode, rate,
                                onError = { if (continuation.isActive) continuation.resume(false) },
                                onDone = { if (continuation.isActive) continuation.resume(true) })
                        }.also { completed = it }
                    } finally { tracking.cancelAndJoin(); activeEngine = null }
                } else if (requestedEngine == "online") {
                    // Edge can still play cached audio when there is no connection.
                    activeEngine = online
                    online.setVoice(requestedVoice)
                    val tracking = launch { online.speakingRange.collect { range.value = it } }
                    try {
                        online.playText(text, langCode, rate) { resumeAt = it }
                        completed = true
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { if (!preview) SpeechEngine.onlineUnavailable.value = true }
                    finally { tracking.cancelAndJoin(); range.value = null; activeEngine = null }
                }
                if (!completed && requestedEngine != "local" && (!preview || requestedEngine != "online")) {
                    val remaining = text.substring(resumeAt)
                    // Device and online identifiers have different formats; validate against its catalog.
                    val active = device
                    active.setVoice(requestedVoice?.takeIf { id -> active.voices(langCode).any { it.id == id } })
                    val tracking = launch { active.speakingRange.collect { localRange -> range.value = localRange?.let { (it.first + resumeAt)..(it.last + resumeAt) } } }
                    try {
                        suspendCancellableCoroutine<Boolean> { continuation ->
                            active.speak(remaining, langCode, rate,
                                onError = { if (continuation.isActive) continuation.resume(false) },
                                onDone = { if (continuation.isActive) continuation.resume(true) })
                        }.also { completed = it }
                    } finally { tracking.cancelAndJoin() }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                completed = false
            } finally {
                if (token == generation) { speaking.value = false; range.value = null }
            }
            if (token == generation) if (completed) onDone() else onError()
        }
    }
    override fun playRecording(path: String, langCode: String, rate: Float, onError: () -> Unit, onDone: () -> Unit): Boolean {
        val previous = job
        stop()
        SpeechActivity.speaking(langCode)
        val token = generation
        playingRecording = true
        speaking.value = true
        job = scope.launch {
            previous?.join()
            ensureActive()
            val completed = try {
                recordingPlayer.playFrom(path, 0, rate)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            } finally {
                if (token == generation) {
                    playingRecording = false
                    speaking.value = false
                }
            }
            if (token == generation) if (completed) onDone() else onError()
        }
        return true
    }
    override fun stop() {
        generation++; job?.cancel(); job = null
        if (playingRecording) recordingPlayer.stop()
        playingRecording = false
        online.stop(); device.stop(); local?.stop(); offline?.stop(); activeEngine = null; range.value = null; speaking.value = false
    }
}
