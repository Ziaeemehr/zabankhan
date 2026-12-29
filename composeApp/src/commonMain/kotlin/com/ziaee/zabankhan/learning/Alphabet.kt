package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.pdf.AppFiles
import com.ziaee.zabankhan.resources.Res
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path.Companion.toPath
import kotlin.random.Random

/** The bundled "lesson zero", written by tools/alphabet/build.py. */
@Serializable
internal data class AlphabetLesson(val stations: List<List<AlphabetCard>>, val letters: List<AlphabetLetter>)

@Serializable
internal data class AlphabetNote(val sound: String, val meaning: String, val tip: String)

/** A letter with its name, or (no [lower] and no [name]) a sound such as "CH" that is taught through its word. */
@Serializable
internal data class AlphabetCard(
    val upper: String,
    val lower: String = "",
    val name: String = "",
    val nameAudio: String = "",
    val word: String,
    val wordAudio: String,
    val picture: String,
    val fa: AlphabetNote,
    val en: AlphabetNote,
) {
    val isLetter get() = lower.isNotEmpty()
    val audio get() = nameAudio.ifEmpty { wordAudio }
    val quizAnswer get() = if (isLetter) lower else word
    fun note(meaningLocale: String) = if (meaningLocale == Languages.PERSIAN.code) fa else en
}

@Serializable
internal data class AlphabetLetter(val letter: String, val name: String, val audio: String)

internal data class AlphabetRound(val answer: AlphabetCard, val options: List<AlphabetCard>)

internal const val ALPHABET_ROUNDS = 5

private val alphabetJson = Json { ignoreUnknownKeys = true }

internal fun parseAlphabetLesson(json: String): AlphabetLesson = alphabetJson.decodeFromString(json)

/** Null for a language without an alphabet lesson. */
internal suspend fun loadAlphabetLesson(language: String): AlphabetLesson? {
    if (language !in alphabetLanguages) return null
    return parseAlphabetLesson(Res.readBytes("files/alphabet/$language/lesson.json").decodeToString())
}

private val alphabetLanguages = setOf(
    Languages.RUSSIAN, Languages.ITALIAN, Languages.SPANISH, Languages.GERMAN, Languages.FRENCH, Languages.ENGLISH,
).map { it.code }.toSet()

internal fun hasAlphabetLesson(language: String) = language in alphabetLanguages

internal fun alphabetStationKey(language: String, station: Int) = "learning:alphabet:v1:$language:$station"

internal fun AlphabetLesson.isFinished(language: String, finished: Map<String, Int>) =
    stations.indices.all { alphabetStationKey(language, it) in finished }

/** Rounds with different answers and four different options each. */
internal fun alphabetQuiz(station: List<AlphabetCard>, random: Random = Random): List<AlphabetRound> {
    // Щ next to Ш cannot be told apart by a beginner's ear alone.
    val pool = station.filterNot { it.upper == "Щ" }.distinctBy { it.quizAnswer }
    return pool.shuffled(random).take(ALPHABET_ROUNDS).map { answer ->
        AlphabetRound(answer, (pool.filterNot { it == answer }.shuffled(random).take(3) + answer).shuffled(random))
    }
}

/** Where [part] of the card's spelling sits in its word, to colour it: "SC + e, i" is "sc" in "pesce". */
internal fun alphabetHighlight(card: AlphabetCard): IntRange? {
    val parts = if (card.isLetter) listOf(card.lower)
    else card.upper.lowercase().substringBefore('+').split(',', ' ', '…').filter { it.isNotBlank() }
    val word = card.word.lowercase()
    return parts.firstNotNullOfOrNull { part -> word.indexOf(part).takeIf { it >= 0 }?.let { it until it + part.length } }
}

internal suspend fun alphabetClipPath(language: String, clip: String): String =
    bundledClipPath("files/alphabet/$language/$clip.mp3", "alphabet/$language/$clip.mp3")

/** The platform players need a file, so a bundled clip is copied to [cachePath] in the cache first. */
internal suspend fun bundledClipPath(resource: String, cachePath: String): String = withContext(Dispatchers.IO) {
    val files = FileSystem.SYSTEM
    val target = AppFiles.cacheDir.toPath() / cachePath
    val bytes = Res.readBytes(resource)
    if (files.metadataOrNull(target)?.size != bytes.size.toLong()) {
        val directory = requireNotNull(target.parent)
        files.createDirectories(directory)
        val temporary = directory / "${target.name}.tmp"
        files.write(temporary) { write(bytes) }
        files.atomicMove(temporary, target)
    }
    target.toString()
}
