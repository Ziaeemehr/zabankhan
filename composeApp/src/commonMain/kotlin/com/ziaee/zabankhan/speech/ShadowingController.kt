package com.ziaee.zabankhan.speech

import com.ziaee.zabankhan.data.ShadowAttempt
import com.ziaee.zabankhan.data.nowMs
import com.ziaee.zabankhan.lang.LanguageSpec
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface ShadowPhase {
    data object Idle : ShadowPhase
    data object Playing : ShadowPhase
    data object Recording : ShadowPhase
    data object Saving : ShadowPhase
    data object Recorded : ShadowPhase
    data class Result(val alignment: AlignmentResult, val pace: PaceResult?, val heard: String = "") : ShadowPhase
    data class Error(val notHeard: Boolean) : ShadowPhase
}
data class ShadowingState(val phase: ShadowPhase, val hasRecording: Boolean)

/** One target owns one recognition job; changing/retrying a target invalidates late results. */
class ShadowingController(
    private val scope: CoroutineScope,
    private val recognizer: SpeechRecognizer,
    private val saveAttempt: suspend (ShadowAttempt) -> Unit,
    private val now: () -> Long = ::nowMs,
    private val scoreRecording: Boolean = true,
    private val live: LiveSpeech? = null,
) {
    private val mutablePhase = MutableStateFlow<ShadowPhase>(ShadowPhase.Idle)
    val phase: StateFlow<ShadowPhase> = mutablePhase.asStateFlow()
    private var job: Job? = null
    private val microphone = Mutex()
    init { recognizer.live = live }
    private var generation = 0
    private var expectedMs = 0L
    private var sentence = ""
    private var textId: Long? = null
    private var lang: LanguageSpec? = null
    fun target(lang: LanguageSpec, textId: Long?, sentence: String) {
        learningSpeechLanguage(lang.code)
        cancel()
        this.lang = lang; this.textId = textId; this.sentence = sentence; expectedMs = 0
    }
    fun playing() { cancel(); mutablePhase.value = ShadowPhase.Playing }
    suspend fun preparePlayback() {
        val previous = job
        generation++; job = null; previous?.cancel()
        recognizer.stop(); recognizer.stopReplay()
        if (mutablePhase.value == ShadowPhase.Recording || mutablePhase.value == ShadowPhase.Saving) mutablePhase.value = ShadowPhase.Idle
        previous?.join() // native microphone/audio-session teardown must precede new audio
        microphone.withLock { } // a cancelled retry may have been waiting on an older session
        mutablePhase.value = ShadowPhase.Playing
    }
    fun playbackFailed() { mutablePhase.value = ShadowPhase.Error(false) }
    fun played(durationMs: Long) { expectedMs = durationMs; mutablePhase.value = ShadowPhase.Idle }
    fun listen(): Boolean {
        val language = lang ?: return false
        if (phase.value in listOf(ShadowPhase.Playing, ShadowPhase.Recording, ShadowPhase.Saving)) return false
        val token = ++generation
        val target = sentence
        val id = textId
        live?.reset()
        mutablePhase.value = ShadowPhase.Recording
        job = scope.launch {
            try {
                // Cancellation can suspend while native microphone resources are released.
                // A retry must not replace the recognizer's engine before that cleanup ends.
                val recording = microphone.withLock {
                    live?.reset()
                    (if (scoreRecording) recognizer.listenOnce(language.code) else recognizer.recordOnce(language.code)).getOrThrow()
                }
                if (token != generation) return@launch
                if (recording.durationMs < 300) { mutablePhase.value = ShadowPhase.Idle; return@launch }
                if (!scoreRecording) {
                    mutablePhase.value = if (recognizer.hasRecording) ShadowPhase.Recorded else ShadowPhase.Idle
                    return@launch
                }
                if (recording.text.isBlank()) { mutablePhase.value = ShadowPhase.Error(true); return@launch }
                val (heard, alignment) = TranscriptAligner.alignBest(target, listOf(recording.text) + recording.alternatives, language)
                val pace = if (expectedMs > 0) {
                    val ratio = recording.durationMs.toFloat() / expectedMs
                    PaceResult(ratio, PaceAnalyzer.rate(ratio))
                } else null
                mutablePhase.value = ShadowPhase.Saving
                saveAttempt(ShadowAttempt(lang = language.code, textId = id, sentence = target,
                    matched = alignment.matched, total = alignment.total, paceRatio = pace?.ratio, timestampMs = now()))
                if (token == generation) mutablePhase.value = ShadowPhase.Result(alignment, pace, heard)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (token == generation) mutablePhase.value = ShadowPhase.Error(false) }
        }
        return true
    }
    fun finishRecording() {
        if (phase.value == ShadowPhase.Recording) { mutablePhase.value = ShadowPhase.Saving; recognizer.stop() }
    }
    val hasRecording get() = recognizer.hasRecording
    fun replayMine() = recognizer.replay()
    fun stopReplay() = recognizer.stopReplay()
    fun cancel() { generation++; job?.cancel(); recognizer.stop(); recognizer.clearRecording(); mutablePhase.value = ShadowPhase.Idle }
    fun retry() = cancel()
}
