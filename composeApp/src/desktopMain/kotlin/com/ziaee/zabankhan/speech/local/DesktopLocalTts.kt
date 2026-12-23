package com.ziaee.zabankhan.speech.local

import com.ziaee.zabankhan.data.DesktopDirs
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.speech.AudioPlayer
import com.ziaee.zabankhan.speech.SpeechAudioStatus
import com.ziaee.zabankhan.speech.SpeechEngine
import com.ziaee.zabankhan.speech.Tts
import com.ziaee.zabankhan.speech.TtsVoice
import com.ziaee.zabankhan.speech.createAudioPlayer
import com.ziaee.zabankhan.speech.edge.EdgeProtocol
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

internal class DesktopLocalTts(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val player: AudioPlayer = createAudioPlayer(),
    private val settings: () -> XttsSettings = { XttsPrefs.settings.value },
    private val cacheDirectory: () -> File = { DesktopDirs.cache.resolve("xtts") },
) : Tts {
    private val range = MutableStateFlow<IntRange?>(null)
    private val speaking = MutableStateFlow(false)
    private val status = MutableStateFlow(SpeechAudioStatus.IDLE)
    override val speakingRange = range.asStateFlow()
    override val isSpeaking = speaking.asStateFlow()
    override val audioStatus = status.asStateFlow()
    private var job: Job? = null
    private var generation = 0
    private var speaker: String? = null
    private var refresh: Job? = null
    private var lastRefresh: Pair<XttsSettings, Long>? = null

    override fun voices(langCode: String): List<TtsVoice> {
        val current = settings()
        val previous = lastRefresh
        val now = System.nanoTime()
        if (current.remote && current.url.isNotBlank() && current.voices.names.isEmpty() &&
            (previous == null || !previous.first.sameSource(current) || now - previous.second > 30_000_000_000L)
        ) {
            lastRefresh = current to now
            refresh?.cancel()
            refresh = scope.launch {
                try {
                    refreshXttsSpeakers(current)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // A missing catalog is retried on the next use or explicit refresh.
                }
            }
        }
        return current.voices.names.map { TtsVoice(it, it) }
    }

    private var warmUp: Job? = null
    @Volatile private var retryWarmUpAt = Long.MIN_VALUE

    override fun readyOrWarmUp(): Boolean {
        if (settings().remote || XttsInstall.state.value != XttsInstallState.Ready || XttsServer.ready) return true
        if (warmUp?.isActive == true) return false
        if (System.nanoTime() / 1_000_000 < retryWarmUpAt) return false
        warmUp = scope.launch(Dispatchers.IO) {
            try { XttsServer.use { } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                // Say so once; the other voice keeps speaking until the next try.
                retryWarmUpAt = System.nanoTime() / 1_000_000 + 10 * 60_000L
                SpeechEngine.localUnavailableNotice.tryEmit(Unit)
            }
        }
        return false
    }

    override fun setVoice(id: String?) {
        speaker = id?.takeIf { it.isNotBlank() && it != "local" }
    }

    override fun speak(text: String, langCode: String, rate: Float, onError: () -> Unit, onDone: () -> Unit) {
        stop()
        val token = generation
        val current = settings()
        val requestedSpeaker = speaker
        status.value = SpeechAudioStatus.PREPARING
        speaking.value = true
        job = scope.launch {
            val successful = try {
                play(text, langCode, rate, current, requestedSpeaker)
                true
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            } finally {
                if (token == generation) {
                    speaking.value = false
                    range.value = null
                }
            }
            if (token != generation) return@launch
            status.value = if (successful) SpeechAudioStatus.READY else SpeechAudioStatus.ERROR
            if (successful) onDone() else onError()
        }
    }

    private suspend fun play(text: String, langCode: String, rate: Float, current: XttsSettings, requested: String?) {
        if (text.isBlank()) return
        val language = checkNotNull(Languages.byCode(langCode))
        val chunks = EdgeProtocol.chunks(text, language, 220)
        val remote = if (current.remote) XttsClient.remote(current.url, current.token) else null
        if (remote == null) check(XttsInstall.state.value == XttsInstallState.Ready) { "XTTS is not installed" }
        val name = requested ?: current.voices.selected
            ?: XttsVoices(names = refreshXttsSpeakers(current, remote)).selected
            ?: error("XTTS server has no speakers")
        val audioRate = EdgeProtocol.ratePercent(rate)
        val cache = cacheDirectory()
        // A failure preparing the next chunk must not interrupt the one already playing.
        supervisorScope {
            fun render(index: Int) = async(Dispatchers.IO) {
                val chunk = chunks[index]
                val file = xttsAudioFile(cache, current, name, language.code, audioRate, chunk.text)
                if (!file.isFile) {
                    val bytes = remote?.synthesize(chunk.text, name, audioRate, language.code)
                        ?: XttsServer.use { it.synthesize(chunk.text, name, audioRate, language.code) }
                    ensureActive()
                    writeXttsFile(file) { it.writeBytes(bytes) }
                    trimXttsCache(cache)
                } else {
                    file.setLastModified(System.currentTimeMillis())
                }
                file
            }
            var next = render(0)
            for ((index, chunk) in chunks.withIndex()) {
                status.value = SpeechAudioStatus.PREPARING
                val file = next.await()
                if (index < chunks.lastIndex) next = render(index + 1)
                range.value = chunk.start until (chunk.start + chunk.text.length)
                status.value = SpeechAudioStatus.READY
                player.play(file.absolutePath)
                range.value = null
            }
        }
    }

    override fun pause(): Boolean {
        if (!speaking.value || !player.pause()) return false
        speaking.value = false
        return true
    }

    override fun resume(): Boolean {
        if (!player.resume()) return false
        speaking.value = true
        return true
    }

    override fun stop() {
        generation++
        job?.cancel()
        job = null
        player.stop()
        speaking.value = false
        range.value = null
        status.value = SpeechAudioStatus.IDLE
    }
}

internal suspend fun refreshXttsSpeakers(current: XttsSettings, remote: XttsClient? = null): List<String> =
    withContext(Dispatchers.IO) {
        val names = if (current.remote) {
            (remote ?: XttsClient.remote(current.url, current.token)).speakers()
        } else {
            XttsServer.use { it.speakers() }
        }
        XttsPrefs.update { latest ->
            if (latest.sameSource(current)) latest.withVoices(latest.voices.copy(names = names)) else latest
        }
        names
    }
