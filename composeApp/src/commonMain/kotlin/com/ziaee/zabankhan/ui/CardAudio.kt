package com.ziaee.zabankhan.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.pdf.AppFiles
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.speech.Tts
import com.ziaee.zabankhan.speech.pronounce
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.Path.Companion.toPath

@Composable
internal fun rememberCardAudio(tts: Tts): CardAudio {
    val scope = rememberCoroutineScope()
    val audio = remember(tts, scope) { CardAudio(tts, scope) }
    DisposableEffect(audio) { onDispose { audio.stop() } }
    return audio
}

internal class CardAudio(private val tts: Tts, private val scope: CoroutineScope) {
    private var pending: Job? = null

    fun play(text: String, lang: String, settings: AppSettings, toggle: Boolean = false) {
        val wasPlaying = pending?.isActive == true || tts.isSpeaking.value
        stop()
        if (text.isBlank() || (toggle && wasPlaying)) return
        pending = scope.launch {
            val file = try {
                bundledCardAudio(text, lang)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (file == null || !tts.playRecording(file, lang, settings.speechRate,
                    onError = { tts.pronounce(text, lang, settings) }, onDone = {})) {
                tts.pronounce(text, lang, settings)
            }
        }
    }

    fun stop() {
        pending?.cancel()
        tts.stop()
    }
}

private data class CardAudioPack(val clips: Map<String, List<Int>>, val bytes: ByteArray)

private val cardAudioLock = Mutex()
private var cardAudioPack: CardAudioPack? = null

private suspend fun bundledCardAudio(text: String, lang: String): String? {
    if (lang != Languages.FRENCH.code) return null
    return withContext(Dispatchers.IO) {
        cardAudioLock.withLock {
            val resource = "files/$lang/card-audio"
            val pack = cardAudioPack ?: CardAudioPack(
                Json.decodeFromString(Res.readBytes("$resource/index.json").decodeToString()),
                Res.readBytes("$resource/clips.mp3pack"),
            ).also { cardAudioPack = it }
            val key = text.trim().encodeUtf8().sha256().hex()
            val (offset, size) = pack.clips[key] ?: return@withLock null
            val files = FileSystem.SYSTEM
            val directory = AppFiles.cacheDir.toPath() / "card-audio"
            val target = directory / "$lang-$key-$size.mp3"
            if (files.metadataOrNull(target)?.size != size.toLong()) {
                files.createDirectories(directory)
                val temporary = directory / "$lang-$key.tmp"
                files.write(temporary) { write(pack.bytes, offset, size) }
                files.atomicMove(temporary, target)
            }
            target.toString()
        }
    }
}
