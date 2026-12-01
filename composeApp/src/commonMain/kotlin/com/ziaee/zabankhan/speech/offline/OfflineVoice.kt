package com.ziaee.zabankhan.speech.offline

import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer
import okio.use

object OfflineVoiceModel {
    const val URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-fr_FR-tom-medium.tar.bz2"
    const val SHA256 = "3d8258ef8466b5d5f2cc46c06e1415d3d01c9cbaeed8b6d5b3d152073672472c"
    const val SIZE_BYTES = 67202955L
    const val DIR_NAME = "vits-piper-fr_FR-tom-medium"
    const val MODEL_FILE = "fr_FR-tom-medium.onnx"
    const val TOKENS_FILE = "tokens.txt"
    const val DATA_DIR = "espeak-ng-data"
    data class Paths(val root: Path, val model: Path, val tokens: Path, val dataDir: Path)
    fun paths(baseDir: Path): Paths {
        val root = baseDir / DIR_NAME
        return Paths(root, root / MODEL_FILE, root / TOKENS_FILE, root / DATA_DIR)
    }
    fun paths(baseDir: String): Paths = paths(baseDir.toPath())
    fun isComplete(baseDir: Path, fileSystem: FileSystem = FileSystem.SYSTEM): Boolean {
        val p = paths(baseDir)
        return fileSystem.exists(p.model) && fileSystem.exists(p.tokens) && fileSystem.metadata(p.dataDir).isDirectory == true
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

enum class VoiceEngine { ONLINE, DEVICE, LOCAL, OFFLINE_FRENCH }
data class VoiceChoice(val engine: VoiceEngine, val switchedBecauseOffline: Boolean)
object OfflineVoicePolicy {
    fun choose(userEngine: String, internetAvailable: Boolean, flagOn: Boolean, modelPresent: Boolean, alwaysOffline: Boolean, langCode: String): VoiceEngine = chooseDecision(userEngine, internetAvailable, flagOn, modelPresent, alwaysOffline, langCode).engine
    fun chooseDecision(userEngine: String, internetAvailable: Boolean, flagOn: Boolean, modelPresent: Boolean, alwaysOffline: Boolean, langCode: String): VoiceChoice {
        val eligible = langCode.startsWith("fr", ignoreCase = true) && flagOn && modelPresent
        if (eligible && alwaysOffline) return VoiceChoice(VoiceEngine.OFFLINE_FRENCH, userEngine.equals("online", true))
        return when (userEngine.lowercase()) {
            "online" -> if (internetAvailable) VoiceChoice(VoiceEngine.ONLINE, false)
                else if (eligible) VoiceChoice(VoiceEngine.OFFLINE_FRENCH, true) else VoiceChoice(VoiceEngine.DEVICE, true)
            "local" -> VoiceChoice(VoiceEngine.LOCAL, false)
            else -> VoiceChoice(VoiceEngine.DEVICE, false)
        }
    }
}

expect val isDebugBuild: Boolean
