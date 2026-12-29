package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.content.readStoredZip
import com.ziaee.zabankhan.pdf.AppFiles
import io.ktor.client.HttpClient
import io.ktor.client.plugins.onDownload
import io.ktor.client.request.get
import io.ktor.client.statement.readRawBytes
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okio.ByteString.Companion.toByteString
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

/** The recordings of the sentences in one language. New sentences come with a new pack, so an old one never says the wrong words. */
@Serializable
internal data class DictationVoicePack(val sha256: String, val bytes: Long) {
    val version: String get() = sha256.take(8)
}

internal sealed interface DictationVoiceState {
    data object Missing : DictationVoiceState
    data object Failed : DictationVoiceState
    data object Ready : DictationVoiceState
    data class Loading(val percent: Int) : DictationVoiceState
}

private val dictationClipFile = Regex("[a-z0-9.]+\\.mp3")

/** Downloads the dictation voices after the app is installed, one language at a time; they stay until the learner deletes them. */
internal class DictationVoices(
    private val http: HttpClient,
    private val scope: CoroutineScope,
    private val root: Path = AppFiles.filesDir.toPath() / "dictation",
    private val fs: FileSystem = FileSystem.SYSTEM,
    private val baseUrl: String = "https://ziaeemehr.github.io/zabankhan-langs/dictation/", // The voices of every language are here.
) {
    private val mutableStates = MutableStateFlow<Map<String, DictationVoiceState>>(emptyMap())
    val states: StateFlow<Map<String, DictationVoiceState>> = mutableStates.asStateFlow()

    private fun folder(language: String, pack: DictationVoicePack) = root / language / pack.version
    private fun set(language: String, state: DictationVoiceState) = mutableStates.update { it + (language to state) }

    /** Looks at the files once per start of the app; the voices of older sentences are of no more use. */
    suspend fun check(language: String, pack: DictationVoicePack) {
        if (language in states.value) return
        val ready = withContext(Dispatchers.IO) {
            fs.exists(folder(language, pack)).also { if (!it) fs.deleteRecursively(root / language) }
        }
        mutableStates.update { if (language in it) it else it + (language to if (ready) DictationVoiceState.Ready else DictationVoiceState.Missing) }
    }

    suspend fun clip(language: String, pack: DictationVoicePack?, clip: String): String? = withContext(Dispatchers.IO) {
        pack?.let { folder(language, it) / "$clip.mp3" }?.takeIf(fs::exists)?.toString()
    }

    /** Goes on when the learner leaves the page. */
    fun download(language: String, pack: DictationVoicePack) {
        if (states.value[language].let { it is DictationVoiceState.Loading || it == DictationVoiceState.Ready }) return
        set(language, DictationVoiceState.Loading(0))
        scope.launch {
            try {
                install(language, pack)
                set(language, DictationVoiceState.Ready)
            } catch (cancelled: CancellationException) {
                set(language, DictationVoiceState.Missing)
                throw cancelled
            } catch (_: Exception) {
                set(language, DictationVoiceState.Failed)
            }
        }
    }

    fun delete(language: String) {
        if (states.value[language] != DictationVoiceState.Ready) return
        scope.launch {
            try {
                withContext(Dispatchers.IO) { fs.deleteRecursively(root / language) }
                set(language, DictationVoiceState.Missing)
            } catch (_: okio.IOException) {
                // Still there, and still shown as downloaded.
            }
        }
    }

    internal suspend fun install(language: String, pack: DictationVoicePack) = withContext(Dispatchers.IO) {
        val response = http.get("$baseUrl$language-${pack.version}.zip") {
            onDownload { received, _ -> set(language, DictationVoiceState.Loading((received * 100 / pack.bytes).toInt().coerceIn(0, 100))) }
        }
        check(response.status.isSuccess()) { "HTTP ${response.status.value}" }
        val bytes = response.readRawBytes()
        check(bytes.toByteString().sha256().hex() == pack.sha256) { "Damaged voice pack" }
        // The folder gets its name last, so a pack that was only half written is never used; older packs go with it.
        val home = root / language
        val temporary = home / "new"
        fs.deleteRecursively(home)
        fs.createDirectories(temporary)
        for ((name, clip) in readStoredZip(bytes)) if (dictationClipFile.matches(name)) fs.write(temporary / name) { write(clip) }
        fs.atomicMove(temporary, folder(language, pack))
    }
}
