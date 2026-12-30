package com.ziaee.zabankhan.speech

import java.io.File
import kotlinx.coroutines.*
import org.vosk.Recognizer
import kotlinx.serialization.json.*

data class Recording(val transcript: String, val pcm: ShortArray?, val durationMs: Long, val alternatives: List<String> = emptyList())
private const val MAX_ALTERNATIVES = 10
/** Hypotheses of a result made with setMaxAlternatives, best first. */
internal fun parseVoskAlternatives(json: String): List<String> = runCatching {
    Json.parseToJsonElement(json).jsonObject["alternatives"]?.jsonArray.orEmpty()
        .map { it.jsonObject["text"]?.jsonPrimitive?.content.orEmpty().trim() }
}.getOrDefault(emptyList()).filter { it.isNotEmpty() }.distinct()

private fun voskText(json: String, field: String): String =
    runCatching { Json.parseToJsonElement(json).jsonObject[field]?.jsonPrimitive?.content }.getOrNull().orEmpty()

class VoskEngine(private val modelDir: File) {
    private val recorder = MicRecorder()

    private var liveJob: Job? = null

    /** With [live], words appear while the learner speaks; [stop] still recognizes the whole take for the score. */
    fun start(scope: CoroutineScope, live: LiveSpeech?) {
        if (live == null) return recorder.start()
        val audio = LiveAudio(live)
        recorder.start(audio::feed)
        liveJob = scope.launch(Dispatchers.Default) {
            try { typeLive(audio, live) } catch (e: CancellationException) { throw e }
            catch (_: Exception) { } // the take itself does not depend on the live words
        }
    }

    internal suspend fun typeLive(audio: LiveAudio, live: LiveSpeech) = VoskModels.forDir(modelDir).withModel { model ->
        Recognizer(model, SAMPLE_RATE.toFloat()).use { rec ->
            var said = ""
            for (chunk in audio.chunks) {
                currentCoroutineContext().ensureActive() // queued chunks do not suspend, so a slow phone would finish them all
                if (rec.acceptWaveForm(chunk, chunk.size)) { said = "$said ${voskText(rec.result, "text")}".trim(); live.heard(said) }
                else live.heard("$said ${voskText(rec.partialResult, "partial")}")
            }
        }
    }

    suspend fun stop(): Recording {
        val pcm = normalizeGain(recorder.stop())
        liveJob?.cancelAndJoin() // it holds the model
        val texts = withContext(Dispatchers.Default) {
            VoskModels.forDir(modelDir).withModel { model ->
                Recognizer(model, SAMPLE_RATE.toFloat()).use { rec ->
                    rec.setMaxAlternatives(MAX_ALTERNATIVES)
                    rec.acceptWaveForm(pcm, pcm.size)
                    parseVoskAlternatives(rec.finalResult)
                }
            }
        }
        return Recording(texts.firstOrNull().orEmpty(), pcm, durationMsOf(pcm.size), texts.drop(1))
    }

    fun cancel() { liveJob?.cancel(); recorder.cancel() }
    fun release() = cancel()
}


internal class VoskRecognizer : SpeechRecognizer {
    override var live: LiveSpeech? = null
    private var engine: VoskEngine? = null
    private var released: CompletableDeferred<Unit>? = null
    private var recording: ShortArray? = null
    override val hasRecording get() = recording != null
    override suspend fun listenOnce(langCode: String, maxMs: Long): Result<RecognizedSpeech> = coroutineScope {
        val manager = VoskModelManager(learningSpeechLanguage(langCode))
        val current = VoskEngine(File(manager.modelDir.toString()))
        val end = CompletableDeferred<Unit>()
        released = end; engine = current; clearRecording()
        try {
            check(manager.isInstalled()) { "Offline speech model is not installed" }
            current.start(this, live)
            withTimeoutOrNull(maxMs) { end.await() }
            val result = current.stop()
            recording = result.pcm
            Result.success(RecognizedSpeech(result.transcript, result.durationMs, result.alternatives))
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { Result.failure(e) }
        finally { current.release(); if (engine === current) { engine = null; released = null } }
    }
    override fun stop() { released?.complete(Unit) }
    override fun replay() { recording?.let(PcmPlayer::play) }
    override fun stopReplay() { PcmPlayer.stop() }
    override fun clearRecording() { stopReplay(); recording = null }
}
