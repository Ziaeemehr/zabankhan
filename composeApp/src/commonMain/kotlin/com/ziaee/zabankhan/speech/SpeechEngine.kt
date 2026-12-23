package com.ziaee.zabankhan.speech

import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.speech.edge.EdgeTts
import com.ziaee.zabankhan.speech.offline.OfflineVoicePolicy
import com.ziaee.zabankhan.speech.offline.VoiceEngine
import com.ziaee.zabankhan.content.deckClipName
import com.ziaee.zabankhan.pdf.AppFiles
import kotlinx.coroutines.*
import okio.FileSystem
import okio.Path.Companion.toPath
import kotlinx.coroutines.flow.*
import kotlin.coroutines.resume

object SpeechEngine {
    internal var current: SelectedTts? = null
    internal val offlineTtsAvailable: Boolean get() = current?.offlineTtsAvailable == true
    val onlineUnavailable = MutableStateFlow(false)
    val localUnavailableNotice = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    fun configure(settings: AppSettings) { RecognitionSettings.engine = settings.speechRecognitionEngine; current?.configure(settings) }
}

/** A single router is used by every speech caller, including dictionary and shadowing. */
class SelectedTts(private val online: EdgeTts, private val device: Tts, private val scope: CoroutineScope, private val local: Tts? = null,
    private val offline: Tts? = null, private val internetAvailable: () -> Boolean = { true }, private val modelPresent: (String) -> Boolean = { false }) : Tts {
    internal val offlineTtsAvailable: Boolean get() = offline != null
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
    private var localDownUntil = 0L
    private val selected get() = engine(settings.voiceEngine)
    private fun engine(name: String): Tts = when (name) {
        "online" -> online
        "local" -> local ?: device
        else -> device
    }
    override val audioStatus get() = activeEngine?.audioStatus ?: selected.audioStatus
    override val synthesisProgress get() = activeEngine?.synthesisProgress ?: selected.synthesisProgress
    override fun seekBy(deltaMs: Long): Boolean =
        if (playingRecording) recordingPlayer.seekBy(deltaMs)
        else online.seekBy(deltaMs)
    override fun setAudioDocument(owner: String?) = online.setAudioDocument(owner)
    override fun releaseAudioDocument(owner: String) = online.releaseAudioDocument(owner)
    override fun setAudioPinned(pinned: Boolean) = online.setAudioPinned(pinned)
    override suspend fun prepare(text: String, langCode: String, rate: Float): Result<Unit> {
        if (settings.voiceEngineFor(langCode) != "online") return Result.failure(IllegalStateException("This voice engine has no downloadable audio"))
        online.setVoice(voice)
        return online.prepare(text, langCode, rate)
    }
    fun configure(value: AppSettings) {
        // configure runs on every App recomposition; only an engine switch invalidates the voice id.
        if (value.voiceEngine != settings.voiceEngine || value.voiceEngines != settings.voiceEngines) {
            stop(); voice = null
            if (value.voiceEngine == "local") local?.readyOrWarmUp()
        }
        settings = value
    }
    override fun voices(langCode: String) = if (settings.voiceEngineFor(langCode) == "offline") {
        if (offline != null && OfflineVoicePolicy.supportsLanguage(langCode)) offline.voices(langCode)
        else online.voices(langCode)
    } else engine(settings.voiceEngineFor(langCode)).voices(langCode)
    override fun setVoice(id: String?) { voice = id }
    override fun prefetch(text: String, langCode: String, rate: Float) {
        if (settings.voiceEngineFor(langCode) == "online") { online.setVoice(voice); online.prefetch(text, langCode, rate) }
    }
    override fun speak(text: String, langCode: String, rate: Float, onError: () -> Unit, onDone: () -> Unit) {
        val clip = runCatching { "${AppFiles.filesDir}/dataset_packs/$langCode/audio/${deckClipName(text)}" }.getOrNull()
        if (clip != null && FileSystem.SYSTEM.exists(clip.toPath()) && playRecording(clip, langCode, rate, onError, onDone)) return
        speakWithEngine(text, langCode, rate, settings.voiceEngineFor(langCode), voice, preview = false, onError, onDone)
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
            suspend fun play(engine: Tts, start: Int, voiceId: String?): Boolean {
                activeEngine = engine
                val tracking = launch {
                    engine.speakingRange.collect { localRange ->
                        range.value = localRange?.let { (it.first + start)..(it.last + start) }
                    }
                }
                try {
                    // Voice identifiers belong to the catalog of the engine that supplied them.
                    engine.setVoice(voiceId?.takeIf { id -> engine.voices(langCode).any { it.id == id } })
                    return suspendCancellableCoroutine { continuation ->
                        engine.speak(text.substring(start), langCode, rate,
                            onError = { if (continuation.isActive) continuation.resume(false) },
                            onDone = { if (continuation.isActive) continuation.resume(true) })
                    }
                } finally {
                    tracking.cancelAndJoin()
                    range.value = null
                    activeEngine = null
                }
            }
            try {
                // Online previews still try Edge when connectivity is reported unavailable.
                val onlinePreview = preview && requestedEngine == "online"
                var choice = OfflineVoicePolicy.chooseDecision(
                    requestedEngine, onlinePreview || internetAvailable(), offlineTtsAvailable,
                    offlineTtsAvailable && modelPresent(langCode), langCode,
                )
                if (choice.engine == VoiceEngine.LOCAL) {
                    // After a failure, skip the server for a minute so each sentence doesn't wait on a timeout again.
                    val serverDown = com.ziaee.zabankhan.data.nowMs() < localDownUntil
                    // A voice that is still loading must not keep the learner waiting; a preview is of this very voice, so it waits.
                    val loading = !serverDown && !preview && internetAvailable() && local?.readyOrWarmUp() == false
                    if (!serverDown && !loading) completed = try { play(local ?: device, 0, requestedVoice) }
                        catch (error: CancellationException) { throw error } catch (_: Exception) { false }
                    if (!completed) {
                        // The Wi-Fi voice server is unreachable: say so once and continue with the online/offline chain.
                        if (!serverDown && !loading) {
                            localDownUntil = com.ziaee.zabankhan.data.nowMs() + 60_000
                            SpeechEngine.localUnavailableNotice.tryEmit(Unit)
                        }
                        choice = OfflineVoicePolicy.chooseDecision(
                            "online", internetAvailable(), offlineTtsAvailable, offlineTtsAvailable && modelPresent(langCode), langCode,
                        )
                    }
                }
                val triedOnline = !completed && choice.engine == VoiceEngine.ONLINE
                if (triedOnline) {
                    activeEngine = online
                    online.setVoice(requestedVoice)
                    val tracking = launch { online.speakingRange.collect { range.value = it } }
                    try {
                        online.playText(text, langCode, rate) { resumeAt = it }
                        completed = true
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        choice = OfflineVoicePolicy.chooseDecision(
                            "online", false, offlineTtsAvailable, offlineTtsAvailable && modelPresent(langCode), langCode,
                        )
                    } finally {
                        tracking.cancelAndJoin()
                        range.value = null
                        activeEngine = null
                    }
                }
                if (!completed && !onlinePreview) {
                    run {
                        if (choice.engine == VoiceEngine.OFFLINE_TTS && offline != null) {
                            if (choice.switchedBecauseOffline && !triedOnline) offlineSwitchedNotice.tryEmit(Unit)
                            completed = try {
                                play(offline, resumeAt, requestedVoice.takeIf { requestedEngine == "offline" })
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                false
                            }
                        }
                        if (!completed) {
                            if (triedOnline && !preview) SpeechEngine.onlineUnavailable.value = true
                            completed = play(device, resumeAt, requestedVoice)
                        }
                    }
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
    override fun pause(): Boolean {
        if (!speaking.value) return false
        val paused = if (playingRecording) recordingPlayer.pause() else activeEngine?.pause() == true
        if (paused) speaking.value = false
        return paused
    }
    override fun resume(): Boolean {
        val resumed = if (playingRecording) recordingPlayer.resume() else activeEngine?.resume() == true
        if (resumed) speaking.value = true
        return resumed
    }
    override fun stop() {
        generation++; job?.cancel(); job = null
        if (playingRecording) recordingPlayer.stop()
        playingRecording = false
        online.stop(); device.stop(); local?.stop(); offline?.stop(); activeEngine = null; range.value = null; speaking.value = false
    }
}
