package com.ziaee.zabankhan.datapack

import com.ziaee.zabankhan.lang.*
import com.ziaee.zabankhan.watch.*
import com.ziaee.zabankhan.grammar.*
import com.ziaee.zabankhan.exams.*
import com.ziaee.zabankhan.resources.Res
import kotlinx.serialization.json.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Shortcut: move to downloadable packs per language when a second language gets data. */
private val bundledPacks = mapOf(Languages.FRENCH.code to "files/fr")
data class LanguageDataPack(val lemmas: LemmaLexicon, val idioms: InMemoryIdiomLexicon,
    val grammar: List<GrammarNote>, val questions: ExamQuestionSet, val posters: List<GrammarPoster> = emptyList(), val grammarLabels: Map<String, String> = emptyMap(), val grammarIndex: List<GrammarIndexSection> = emptyList(), val grammarExercises: Map<String, List<GrammarExercise>> = emptyMap())
object LanguageDataPacks {
    private val mutex = Mutex()
    private val loaded = mutableMapOf<String, LanguageDataPack>()
    fun available(lang: String) = lang in bundledPacks || pilotNotes(lang) != null
    private fun pilotNotes(lang: String) = DebugPilot.read("pilot/grammar-$lang-notes.json")
    suspend fun load(lang: String): LanguageDataPack? = mutex.withLock {
        loaded[lang]?.let { return@withLock it }
        val spec = requireNotNull(Languages.byCode(lang))
        val root = bundledPacks[lang] ?: return@withLock pilotNotes(lang)?.let { notes ->
            // Debug pilot: grammar only, other parts empty.
            LanguageDataPack(loadLemmaLexicon("", "", spec), loadIdiomLexicon("", spec), parseGrammarNotes(notes.decodeToString(), spec),
                ExamQuestionSet("", ExamSource("pilot", "", ""), emptyList()),
                posters = DebugPilot.read("pilot/grammar-$lang-posters.json")?.let { parseGrammarPosters(it.decodeToString(), spec) }.orEmpty(),
                grammarLabels = DebugPilot.read("pilot/grammar-$lang-labels.json")?.let { l -> Json.parseToJsonElement(l.decodeToString()).jsonObject.mapValues { it.value.jsonPrimitive.content } }.orEmpty(),
                grammarIndex = DebugPilot.read("pilot/grammar-$lang-index.json")?.let { parseGrammarIndex(it.decodeToString(), spec, notes.let { n -> parseGrammarNotes(n.decodeToString(), spec) }) }.orEmpty(),
                grammarExercises = DebugPilot.read("pilot/grammar-$lang-exercises.json")?.let { parseGrammarExercises(it.decodeToString()) }.orEmpty()).also { loaded[lang] = it }
        }
        withContext(Dispatchers.IO) {
            suspend fun read(file: String) = Res.readBytes("$root/$file").decodeToString()
            val grammar = parseGrammarNotes(read("grammar/notes.json"), spec)
            val exercises = try { parseGrammarExercises(read("grammar/exercises.json")) } catch (_: Exception) { emptyMap() }
            LanguageDataPack(loadLemmaLexicon(read("lexicon/lemmas.tsv"), read("lexicon/common_lemmas.txt"), spec),
                loadIdiomLexicon(read("lexicon/idioms.tsv"), spec), grammar,
                parseExamQuestions(read("exams/tcf-questions.json")), parseGrammarPosters(read("grammar/posters.json"), spec),
                grammarIndex = parseGrammarIndex(read("grammar/index.json"), spec, grammar),
                grammarLabels = Json.parseToJsonElement(read("grammar/labels.json")).jsonObject.mapValues { it.value.jsonPrimitive.content }, grammarExercises = exercises).also { loaded[lang] = it }
        }
    }
}
