package com.ziaee.zabankhan.speech.offline

import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.lang.OfflineTtsModel
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.use

object OfflineVoiceModel {
    const val TOKENS_FILE = "tokens.txt"
    const val DATA_DIR = "espeak-ng-data"
    data class Paths(val root: Path, val model: Path, val tokens: Path, val dataDir: Path)
    fun paths(baseDir: Path, model: OfflineTtsModel): Paths {
        val root = baseDir / model.dirName
        return Paths(root, root / model.modelFile, root / TOKENS_FILE, root / DATA_DIR)
    }
    fun isComplete(baseDir: Path, model: OfflineTtsModel, fileSystem: FileSystem = FileSystem.SYSTEM): Boolean {
        val p = paths(baseDir, model)
        return fileSystem.exists(p.model) && fileSystem.exists(p.tokens) && fileSystem.metadataOrNull(p.dataDir)?.isDirectory == true
    }
}

sealed interface ChecksumResult {
    data class Ok(val sha256: String) : ChecksumResult
    data class Mismatch(val expected: String, val actual: String) : ChecksumResult
}

fun verifySha256(path: Path, expected: String, fileSystem: FileSystem = FileSystem.SYSTEM): ChecksumResult {
    val actual = fileSystem.source(path).buffer().use { source -> source.readByteString().sha256().hex() }
    return if (actual.equals(expected, ignoreCase = true)) ChecksumResult.Ok(actual) else ChecksumResult.Mismatch(expected, actual)
}
fun verifySha256(path: String, expected: String, fileSystem: FileSystem = FileSystem.SYSTEM) = verifySha256(path.toPath(), expected, fileSystem)

data class SentenceRange(val range: IntRange)
fun splitSentences(text: String): List<IntRange> {
    val result = mutableListOf<IntRange>()
    var start = 0
    for (i in text.indices) {
        if (text[i] in ".!?…\n\r") {
            var end = i + 1
            while (end < text.length && text[end].isWhitespace()) end++
            val first = (start until end).firstOrNull { !text[it].isWhitespace() }
            val last = (start until end).lastOrNull { !text[it].isWhitespace() }
            if (first != null && last != null) result += first..last
            start = i + 1
        }
    }
    if (start < text.length) {
        val first = (start until text.length).firstOrNull { !text[it].isWhitespace() }
        val last = (start until text.length).lastOrNull { !text[it].isWhitespace() }
        if (first != null && last != null) result += first..last
    }
    return result
}

internal fun offlineTtsBaseCode(langCode: String): String =
    langCode.substringBefore('-').substringBefore('_').lowercase()

enum class VoiceEngine { ONLINE, DEVICE, LOCAL, OFFLINE_TTS }
data class VoiceChoice(val engine: VoiceEngine, val switchedBecauseOffline: Boolean)
object OfflineVoicePolicy {
    fun supportsLanguage(langCode: String): Boolean =
        Languages.byCode(offlineTtsBaseCode(langCode))?.offlineTtsModel != null

    fun chooseDecision(userEngine: String, internetAvailable: Boolean, platformSupported: Boolean, modelPresent: Boolean, langCode: String): VoiceChoice {
        val eligible = platformSupported && modelPresent && supportsLanguage(langCode)
        return when (userEngine.lowercase()) {
            "online" -> if (internetAvailable) VoiceChoice(VoiceEngine.ONLINE, false)
                else if (eligible) VoiceChoice(VoiceEngine.OFFLINE_TTS, true) else VoiceChoice(VoiceEngine.DEVICE, true)
            "offline" -> VoiceChoice(when {
                eligible -> VoiceEngine.OFFLINE_TTS
                internetAvailable -> VoiceEngine.ONLINE
                else -> VoiceEngine.DEVICE
            }, false)
            "local" -> VoiceChoice(VoiceEngine.LOCAL, false)
            else -> VoiceChoice(VoiceEngine.DEVICE, false)
        }
    }
}
