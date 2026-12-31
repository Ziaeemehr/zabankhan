package com.ziaee.zabankhan.learning

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ziaee.zabankhan.data.VocabEntry
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.tokenizeSurface
import com.ziaee.zabankhan.watch.SubtitleCue
import com.ziaee.zabankhan.watch.mergeIntoSentences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.random.Random

internal const val DICTATION_SET_SIZE = 5
private val dictationWordCount = 3..10
internal const val MAX_SAVED_MISTAKES = 60

/** One sentence to write, heard from a lesson recording ([lessonId], [turnId]) or from a piece of a video. */
@Serializable
internal data class DictationSentence(
    val text: String,
    /** Blank until a video sentence has been translated. */
    val meaning: String = "",
    val picture: String? = null,
    val level: String = "",
    val lessonId: String = "",
    val turnId: String = "",
    val videoId: String = "",
    val path: String = "",
    val startMs: Long = 0,
    val endMs: Long = 0,
    val meaningLocale: String? = null,
    /** A recording that comes with the app and says the same as the video. */
    val clip: String = "",
) {
    val video: Boolean get() = videoId.isNotBlank() || path.isNotBlank()
    val id: String get() = if (video) "$videoId$path:$startMs" else "$lessonId:$turnId"
    fun meaningFor(locale: String): String = meaning.takeIf { meaningLocale == locale }.orEmpty()
}

private fun fitsDictation(text: String, language: LanguageSpec): Boolean =
    '♪' !in text && tokenizeSurface(text, language).size in dictationWordCount

internal fun flashcardDictation(entry: VocabEntry, meaning: String?, locale: String): DictationSentence =
    DictationSentence(
        text = entry.sentence.lineSequence().map(String::trim).filter(String::isNotEmpty).joinToString(" "),
        meaning = meaning.orEmpty().trim(),
        turnId = "card-${entry.id}",
        meaningLocale = locale,
    )

internal fun lessonDictation(lesson: DialoguePreviewLesson, language: LanguageSpec, meaningLocale: String): List<DictationSentence> =
    lesson.turns.filter { fitsDictation(it.french, language) }.map { turn ->
        val locale = meaningLocale.takeIf { it in turn.persianI18n } ?: LESSON_MEANING_LOCALE
        DictationSentence(
            turn.french, meaningText(turn.persian, turn.persianI18n, locale), lesson.cover, lesson.level, lesson.id, turn.id,
            meaningLocale = locale,
        )
    }

/** Only whole sentences: captions without full stops would give pieces cut in the middle. */
internal fun videoDictation(cues: List<SubtitleCue>, language: LanguageSpec, videoId: String, path: String): List<DictationSentence> =
    mergeIntoSentences(cues, language).filter { unit ->
        val end = unit.text.trimEnd('"', '»', '”', ')', ' ', '\u00A0').lastOrNull()
        unit.endMs - unit.startMs in 700..12_000 && end != null && end in ".!?…" &&
            unit.text.firstOrNull { it.isLetterOrDigit() }?.isLowerCase() == false &&
            unit.text.any { it.isLowerCase() } && fitsDictation(unit.text, language)
    }.map { DictationSentence(it.text, videoId = videoId, path = path, startMs = it.startMs, endMs = it.endMs) }

/** Sentences of the [previous] set come back only when the pool has nothing newer. The order of the pool is kept. */
internal fun pickDictation(pool: List<DictationSentence>, previous: Set<String>, random: Random = Random): List<DictationSentence> {
    val (old, fresh) = pool.distinctBy { it.text.lowercase() }.shuffled(random).partition { it.id in previous }
    val chosen = (fresh + old).take(DICTATION_SET_SIZE).map { it.id }.toSet()
    return pool.filter { it.id in chosen }.distinctBy { it.id }
}

/** The first three rounds are the steps of one sentence; [REVIEW] goes through the whole set once more from the meanings. */
internal enum class DictationRound {
    LISTEN, HEAR, MEANING, REVIEW, DONE;

    val fromMeaning: Boolean get() = this == MEANING || this == REVIEW
}

@Serializable
internal data class DictationAnswer(val round: DictationRound, val sentence: String, val typed: String, val correct: Boolean)

/** Each sentence is heard with its text, written from hearing and written from its meaning. After the last one all are written from their meanings again. */
@Serializable
internal data class DictationSession(
    val sentences: List<DictationSentence>,
    val round: DictationRound = DictationRound.LISTEN,
    val index: Int = 0,
    val typed: String = "",
    /** A word was shown, so the sentence does not count as known. */
    val hinted: Boolean = false,
    val answers: List<DictationAnswer> = emptyList(),
    val pendingMeanings: Set<String> = emptySet(),
    /** The prepared lesson, or blank for a set picked from other sentences. */
    val lessonId: String = "",
) {
    val sentence: DictationSentence get() = sentences[index]
    val progress: Float
        get() = when (round) {
            DictationRound.DONE -> 1f
            DictationRound.REVIEW -> (3 * sentences.size + index).toFloat() / (4 * sentences.size)
            else -> (3 * index + round.ordinal).toFloat() / ((if (hasReview) 4 else 3) * sentences.size)
        }
    /** A single sentence was written from its meaning a moment ago. */
    val hasReview: Boolean get() = sentences.size > 1
    /** Sentences with a wrong answer in any round. */
    val missed: List<DictationSentence> get() = sentences.filter { s -> answers.any { it.sentence == s.id && !it.correct } }

    val waitingForMeaning: Boolean get() = round.fromMeaning && sentence.id in pendingMeanings
    val skippedMeanings: Boolean get() = round == DictationRound.DONE && answers.count { it.round == DictationRound.MEANING } < sentences.size

    fun resolveMeaning(id: String, text: String, locale: String): DictationSession {
        if (id !in pendingMeanings) return this
        val resolved = copy(
            sentences = sentences.map { if (it.id == id) it.copy(meaning = text, meaningLocale = locale) else it },
            pendingMeanings = pendingMeanings - id,
        )
        return if (waitingForMeaning && sentence.id == id && text.isBlank()) resolved.advance(answers) else resolved
    }

    fun next(correct: Boolean): DictationSession {
        if (waitingForMeaning) return this
        val recorded = if (round == DictationRound.LISTEN) answers
            else answers + DictationAnswer(round, sentence.id, typed.take(dictationInputLimit(sentence.text)).trim(), correct && !hinted)
        return advance(recorded)
    }

    private fun advance(recorded: List<DictationAnswer>): DictationSession {
        fun at(round: DictationRound, index: Int) = copy(round = round, index = index, typed = "", hinted = false, answers = recorded)
        fun hasMeaning(index: Int) = sentences[index].meaning.isNotBlank() || sentences[index].id in pendingMeanings
        if (round == DictationRound.LISTEN) return at(DictationRound.HEAR, index)
        if (round == DictationRound.HEAR && hasMeaning(index)) return at(DictationRound.MEANING, index)
        if (round != DictationRound.REVIEW && index < sentences.lastIndex) return at(DictationRound.LISTEN, index + 1)
        val from = if (round == DictationRound.REVIEW) index + 1 else 0
        val review = if (hasReview) (from..sentences.lastIndex).firstOrNull(::hasMeaning) else null
        return if (review != null) at(DictationRound.REVIEW, review) else at(DictationRound.DONE, 0)
    }

    /** Keeps the words that are right so far and writes the next one. */
    fun hint(language: LanguageSpec): DictationSession {
        val words = sentence.text.split(' ').filter { it.isNotBlank() }
        val typedWords = typed.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        val right = words.zip(typedWords).takeWhile { (word, entered) ->
            word == entered || matchesDictation(entered, word, language)
        }.size
        val hint = words.take(right + 1).joinToString(" ", postfix = if (right + 1 < words.size) " " else "")
        return copy(typed = hint.take(dictationInputLimit(sentence.text)), hinted = true)
    }
}

private const val LETTER_CLIPS = 32
/** The letters, two for the space bar and one for delete. */
internal const val KEY_CLIPS = LETTER_CLIPS + 3

/** Each letter keeps its own sound: the low five bits differ for all of a-z and for all of а-я. Null is the delete key. */
internal fun keyClip(char: Char?, even: Boolean = false): Int = when {
    char == null -> KEY_CLIPS - 1
    char.isWhitespace() -> LETTER_CLIPS + if (even) 1 else 0
    else -> char.lowercaseChar().code and LETTER_CLIPS - 1
}

internal enum class KeySound(private val files: String?) {
    OLD("old"), FINE("dry"), SOFT("key"), MECHANICAL("mechanical"), OFF(null);

    val clips: List<String> get() = files?.let { set -> List(KEY_CLIPS) { "typewriter-$set-$it" } }.orEmpty()
}

internal data class DictationOptions(val sound: KeySound = KeySound.MECHANICAL, val strictAccents: Boolean = false, val strictCase: Boolean = true, val writingSound: Boolean = true, val offline: Boolean = false, val writingKind: KeySound? = null, val strictCommas: Boolean = false) {
    /** Free writing has its own sound; until one is chosen it takes the one of dictation. */
    val writingKeys: KeySound get() = if (!writingSound) KeySound.OFF else writingKind ?: sound.takeIf { it != KeySound.OFF } ?: KeySound.MECHANICAL

    /** Lessons on words that sound alike, such as a and à, always count accents: often nothing else tells the words apart. */
    fun forLesson(id: String): DictationOptions = if (".trap." in id) copy(strictAccents = true) else this
}

internal class DictationPrefs(private val store: DataStore<Preferences>) {
    private val sound = stringPreferencesKey("dictation_key_sound")
    private val strict = booleanPreferencesKey("dictation_strict_accents")
    private val strictCase = booleanPreferencesKey("dictation_strict_case")
    private val strictCommas = booleanPreferencesKey("dictation_strict_commas")
    private val writingSound = booleanPreferencesKey("writing_key_sound")
    private val writingKind = stringPreferencesKey("writing_key_sound_kind")
    private val offline = booleanPreferencesKey("dictation_offline")
    private fun mistakesKey(language: String) = stringPreferencesKey("dictation_mistakes:$language")
    private fun resultsKey(language: String) = stringPreferencesKey("dictation_results:$language")
    private fun decodeResults(value: String?): Map<String, Int> =
        runCatching { Json.decodeFromString<Map<String, Int>>(value ?: "{}") }.getOrDefault(emptyMap())
    private fun decode(value: String?): List<DictationSentence> =
        runCatching { Json.decodeFromString<List<DictationSentence>>(value ?: "[]") }.getOrDefault(emptyList())

    val options: Flow<DictationOptions> = store.data.map { prefs ->
        DictationOptions(KeySound.entries.firstOrNull { it.name == prefs[sound] } ?: KeySound.MECHANICAL, prefs[strict] ?: false, prefs[strictCase] ?: true, prefs[writingSound] ?: true, prefs[offline] ?: false,
            KeySound.entries.firstOrNull { it.name == prefs[writingKind] }, prefs[strictCommas] ?: false)
    }.distinctUntilChanged()

    suspend fun setSound(value: KeySound) { store.edit { it[sound] = value.name } }
    suspend fun setStrictAccents(value: Boolean) { store.edit { it[strict] = value } }
    suspend fun setStrictCase(value: Boolean) { store.edit { it[strictCase] = value } }
    suspend fun setStrictCommas(value: Boolean) { store.edit { it[strictCommas] = value } }
    suspend fun setOffline(value: Boolean) { store.edit { it[offline] = value } }
    suspend fun setWritingKeys(value: KeySound) {
        store.edit {
            it[writingSound] = value != KeySound.OFF
            if (value != KeySound.OFF) it[writingKind] = value.name
        }
    }

    /** Newest first. */
    fun mistakes(language: String): Flow<List<DictationSentence>> =
        store.data.map { decode(it[mistakesKey(language)]) }.distinctUntilChanged()

    /** Best number of right sentences by lesson. */
    fun lessonResults(language: String): Flow<Map<String, Int>> = store.data.map { decodeResults(it[resultsKey(language)]) }.distinctUntilChanged()

    suspend fun saveLessonResult(language: String, lessonId: String, right: Int) {
        store.edit { prefs ->
            val saved = decodeResults(prefs[resultsKey(language)])
            prefs[resultsKey(language)] = Json.encodeToString(saved + (lessonId to maxOf(right, saved[lessonId] ?: 0)))
        }
    }

    suspend fun record(language: String, missed: List<DictationSentence>, known: List<DictationSentence> = emptyList()) {
        val touched = (missed + known).map { it.id }.toSet()
        store.edit { prefs ->
            val kept = missed + decode(prefs[mistakesKey(language)]).filter { it.id !in touched }
            prefs[mistakesKey(language)] = Json.encodeToString(kept.take(MAX_SAVED_MISTAKES))
        }
    }
}
