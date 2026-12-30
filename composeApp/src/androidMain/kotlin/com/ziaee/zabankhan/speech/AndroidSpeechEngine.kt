package com.ziaee.zabankhan.speech

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.completeWith
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

private fun ShortArray.littleEndianBytes(): ByteArray =
    ByteBuffer.allocate(size * 2).order(ByteOrder.LITTLE_ENDIAN).also { it.asShortBuffer().put(this) }.array()

/** The live text can be the result only when one session heard the whole take; null asks for a new recognition. */
internal fun wholeTakeText(said: String, endedEarly: Boolean): String? = said.takeIf { it.isNotBlank() && !endedEarly }

internal suspend fun awaitResultWhileWriting(
    write: suspend () -> Unit,
    result: Deferred<String>,
    onDone: () -> Unit,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
): String = coroutineScope {
    val writer = launch(ioDispatcher) {
        try {
            write()
        } catch (_: IOException) {
            // The recognizer may stop reading before all audio has been written.
        }
    }
    try {
        result.await()
    } finally {
        try {
            onDone()
        } finally {
            writer.cancel()
        }
    }
}

internal class SpeechServiceException(val code: Int) : IllegalStateException("Speech recognition failed (error $code)")

/** Many phones have no offline pack for the language, so a failed attempt is retried online.
 * Google's service drops a session opened right after a failed one (error 11), hence the pause and the second retry. */
internal suspend fun recognizeWithOnlineRetry(preferOffline: Boolean, attempt: suspend (Boolean) -> String): String {
    var offline = preferOffline
    repeat(2) {
        try { return attempt(offline) } catch (_: SpeechServiceException) { offline = false; delay(500) }
    }
    return attempt(offline)
}

/** One failed or stuck part becomes "…" so the learner sees the gap and keeps the rest; it is an error only when nothing works. */
internal suspend fun recognizeParts(parts: List<ShortArray>, recognize: suspend (ShortArray) -> String): String {
    val texts = mutableListOf<String?>()
    for (part in parts) {
        var failure: Exception? = null
        texts += try {
            withTimeoutOrNull(25_000 + durationMsOf(part.size)) { recognize(part).trim() }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { failure = e; null }
        // Two failures and no success: the service is not working, so do not make the learner wait for every part.
        if (texts.none { it != null } && (texts.size == 2 || texts.size == parts.size)) throw failure ?: IllegalStateException("Speech recognition timed out")
    }
    return texts.map { it ?: "…" }.filter { it.isNotEmpty() }.joinToString(" ")
}

/** Some recognizers (Google on-device, fed via EXTRA_AUDIO_SOURCE) deliver the text only as
 * partial results and send an empty final bundle, so the last non-empty partial is the fallback.
 * After a pause Google sends an empty partial and starts again without the words before it, so those are kept here. */
internal class TranscriptCollector {
    private var beforePause = ""
    private var lastPartial = ""

    private fun joined(text: String) = if (text.startsWith(beforePause)) text else "$beforePause $text".trim()

    /** Returns everything heard so far. */
    fun onPartial(hypotheses: List<String>?): String {
        val text = hypotheses?.firstOrNull()?.trim() ?: return lastPartial
        if (text.isEmpty()) beforePause = lastPartial else lastPartial = joined(text)
        return lastPartial
    }

    fun final(hypotheses: List<String>?): String =
        hypotheses?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.let(::joined) ?: lastPartial

    /** Silence is an empty transcript; anything else without text is a failure of the service. */
    fun onError(code: Int): Result<String> = when {
        lastPartial.isNotBlank() || code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> Result.success(lastPartial)
        else -> Result.failure(SpeechServiceException(code))
    }
}

/** Android's recognizer. API 33+: we record, then feed our PCM through EXTRA_AUDIO_SOURCE, so
 * replay works. Older: the recognizer owns the mic live, so pcm is null (no replay). Main thread only. */
class AndroidSpeechEngine(private val context: Context, private val locale: String) {
    private val feedsAudio = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    private val recorder = MicRecorder()
    private var recognizer: SpeechRecognizer? = null
    private var result: CompletableDeferred<String>? = null
    private var startedAtMs = 0L
    private var liveAudio: LiveAudio? = null
    private var liveText: Deferred<String?>? = null
    private var endedEarly = false

    private fun baseIntent(preferOffline: Boolean) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
    }

    private fun newRecognizer(live: LiveSpeech? = null, onPartial: (String) -> Unit = {}): SpeechRecognizer {
        recognizer?.destroy()
        val deferred = CompletableDeferred<String>().also { result = it }
        val collector = TranscriptCollector()
        return SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(b: Bundle?) {
                    deferred.complete(collector.final(b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)))
                }
                override fun onError(error: Int) { deferred.completeWith(collector.onError(error)) }
                override fun onReadyForSpeech(p: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                // The service reports about -2 to 10 dB. When we record ourselves, the wave comes from our own audio.
                override fun onRmsChanged(v: Float) { if (!feedsAudio) live?.level((v + 2) / 12) }
                override fun onBufferReceived(b: ByteArray?) = Unit
                override fun onEndOfSpeech() { if (liveAudio?.chunks?.isClosedForSend == false) endedEarly = true }
                override fun onPartialResults(b: Bundle?) {
                    onPartial(collector.onPartial(b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)))
                }
                override fun onEvent(t: Int, b: Bundle?) = Unit
            })
        }.also { recognizer = it }
    }

    fun start(scope: CoroutineScope, live: LiveSpeech?) {
        startedAtMs = System.currentTimeMillis()
        if (!feedsAudio) return newRecognizer(live) { live?.heard(it) }.startListening(baseIntent(locale !in withoutOfflinePack))
        if (live == null) return recorder.start()
        val audio = LiveAudio(live).also { liveAudio = it }
        recorder.start(audio::feed)
        liveText = scope.async { recognizeLive(audio, live) }
    }

    /** Recognizes during the take. The service ends at a pause, so another session goes on from there.
     * Returns the text only when one session heard the whole take; null means it must be recognized again. */
    private suspend fun recognizeLive(audio: LiveAudio, live: LiveSpeech): String? {
        var said = ""
        var failures = 0
        val unheard = mutableListOf<ShortArray>() // what a failed session took; the next one gets it again
        while (true) {
            val before = said
            try {
                val text = session(locale !in withoutOfflinePack, onPartial = { live.heard("$before $it") }) { output ->
                    unheard.toList().forEach { output.write(it.littleEndianBytes()); delay(15) }
                    for (chunk in audio.chunks) { unheard += chunk; output.write(chunk.littleEndianBytes()) }
                }
                unheard.clear()
                said = "$before ${text.trim()}".trim()
                live.heard(said)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                noteMissingPack(e)
                // Two retries, as in recognizeWithOnlineRetry; after that stop() recognizes the take.
                if (++failures > 2) return null
            }
            if (audio.chunks.isClosedForSend) return wholeTakeText(said, endedEarly)
            endedEarly = true
            delay(500) // the service drops a session opened right after another
        }
    }

    private fun noteMissingPack(e: Exception) {
        if (e is SpeechServiceException && (e.code == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED || e.code == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE)) withoutOfflinePack += locale
    }

    /** Before API 33 the recognizer owns the microphone and ends by itself at the first pause; otherwise only [stop] ends the recording. */
    suspend fun awaitOwnEnd() {
        val live = result.takeUnless { feedsAudio } ?: awaitCancellation()
        live.join()
    }

    /** [freeSpeech] has pauses, so its parts are recognized one by one. */
    suspend fun stop(freeSpeech: Boolean = false): Recording {
        if (!feedsAudio) {
            recognizer?.stopListening()
            // The service owned the microphone, so this audio cannot be sent again: only the next attempt goes online.
            val text = try { result?.await().orEmpty() }
                catch (e: SpeechServiceException) { withoutOfflinePack += locale; throw e }
            return Recording(text.trim(), null, System.currentTimeMillis() - startedAtMs)
        }
        val pcm = normalizeGain(recorder.stop())
        liveAudio?.chunks?.close()
        val heardLive = withTimeoutOrNull(4_000) { liveText?.await() }
        liveText?.cancelAndJoin()
        if (liveText != null && heardLive == null) delay(500) // as in recognizeLive; else the retry would go online without need
        val text = heardLive ?: if (freeSpeech) recognizeParts(withContext(Dispatchers.Default) { splitAtPauses(pcm) }, ::recognize) else recognize(pcm)
        return Recording(text.trim(), pcm, durationMsOf(pcm.size))
    }

    private suspend fun recognize(pcm: ShortArray): String = recognizeWithOnlineRetry(preferOffline = locale !in withoutOfflinePack) { offline ->
        try { transcribe(pcm, offline) } catch (e: SpeechServiceException) {
            noteMissingPack(e)
            throw e
        }
    }

    private suspend fun transcribe(pcm: ShortArray, preferOffline: Boolean): String = session(preferOffline) { output ->
        // 100 ms chunks every 25 ms (~4x real time) so the recognizer's buffer keeps up.
        writePaced(pcm.littleEndianBytes(), chunkBytes = 3_200, pauseMs = 25) { output.write(it) }
    }

    private suspend fun session(preferOffline: Boolean, onPartial: (String) -> Unit = {}, write: suspend (OutputStream) -> Unit): String {
        val pipe = ParcelFileDescriptor.createPipe()
        val intent = baseIntent(preferOffline).apply {
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pipe[0])
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, SAMPLE_RATE)
        }
        val output = ParcelFileDescriptor.AutoCloseOutputStream(pipe[1])
        val closePipe = {
            runCatching { output.close() }
            runCatching { pipe[0].close() }
            Unit
        }
        return try {
            newRecognizer(onPartial = onPartial).startListening(intent)
            val pendingResult = checkNotNull(result)
            awaitResultWhileWriting(
                write = {
                    // Closing signals end-of-audio so the recognizer finalizes instead of waiting for more.
                    try { write(output) }
                    finally { runCatching { output.close() } }
                },
                result = pendingResult,
                onDone = closePipe
            )
        } finally {
            closePipe()
        }
    }

    fun cancel() {
        liveText?.cancel()
        recorder.cancel()
        recognizer?.cancel()
        result?.complete("")
    }

    fun release() { cancel(); recognizer?.destroy(); recognizer = null }

    companion object {
        /** Locales whose offline attempt failed in this process; main thread only. */
        private val withoutOfflinePack = mutableSetOf<String>()
        fun isAvailable(context: Context) = SpeechRecognizer.isRecognitionAvailable(context)
    }
}
