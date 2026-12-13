package com.ziaee.zabankhan.watch

import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.tokenizeSurface
import com.ziaee.zabankhan.translate.KeyValueCache
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.encodeUtf8

@Serializable
internal data class CaptionCorrection(val lines: List<String>, val enabled: Boolean = true) {
    fun changedCount(original: VideoCaptions): Int {
        require(lines.size == original.cues.size)
        return lines.indices.count { lines[it] != original.cues[it].text }
    }

    fun applyTo(original: VideoCaptions): VideoCaptions {
        require(lines.size == original.cues.size)
        return original.copy(cues = original.cues.zip(lines) { cue, line ->
            if (cue.text == line) cue else cue.copy(text = line, timedWords = emptyList())
        })
    }
}

internal class CaptionCorrectionCache(private val cache: KeyValueCache) {
    private fun key(videoId: String, lang: LanguageSpec, captions: VideoCaptions): String {
        val source = Json.encodeToString(captions.cues.map { it.copy(timedWords = emptyList()) })
        return "watch:caption-correction:${lang.code}:$videoId:${source.encodeUtf8().sha256().hex()}"
    }

    suspend fun read(videoId: String, lang: LanguageSpec, original: VideoCaptions): CaptionCorrection? {
        val raw = cache.get(key(videoId, lang, original)) ?: return null
        return runCatching { Json.decodeFromString<CaptionCorrection>(raw) }.getOrNull()
            ?.takeIf { it.lines.size == original.cues.size && it.lines.none(String::isBlank) }
    }

    suspend fun write(videoId: String, lang: LanguageSpec, original: VideoCaptions, correction: CaptionCorrection) {
        cache.put(key(videoId, lang, original), Json.encodeToString(correction))
    }
}

internal suspend fun correctCaptions(
    original: VideoCaptions,
    lang: LanguageSpec,
    correct: suspend (List<String>, String?, String?) -> List<String>,
): CaptionCorrection {
    val lines = original.cues.map { it.text }
    val batchSize = 24
    val corrected = lines.chunked(batchSize).flatMapIndexed { batch, targets ->
        val start = batch * batchSize
        val before = lines.getOrNull(start - 1)
        val after = lines.getOrNull(start + targets.size)
        val result = correct(targets, before, after)
        require(result.size == targets.size)
        targets.zip(result) { source, candidate ->
            val clean = cleanSubtitleText(candidate)
            val sourceWords = tokenizeSurface(source, lang)
            val correctedWords = tokenizeSurface(clean, lang)
            if (clean.isBlank() || clean.length > source.length * 2 + 20 ||
                (sourceWords.isNotEmpty() && correctedWords.isEmpty()) ||
                kotlin.math.abs(correctedWords.size - sourceWords.size) > maxOf(1, sourceWords.size / 4)
            ) source else clean
        }
    }
    return CaptionCorrection(corrected)
}
