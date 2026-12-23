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

private val bundledPacks = mapOf(Languages.FRENCH.code to "files/fr", Languages.ENGLISH.code to "files/en", Languages.GERMAN.code to "files/de")
data class LanguageDataPack(val lemmas: LemmaLexicon, val idioms: InMemoryIdiomLexicon,
    val grammar: List<GrammarNote>, val questions: ExamQuestionSet, val posters: List<GrammarPoster> = emptyList(), val grammarLabels: Map<String, String> = emptyMap(), val grammarIndex: List<GrammarIndexSection> = emptyList(), val grammarExercises: Map<String, List<GrammarExercise>> = emptyMap())
object LanguageDataPacks {
    private val mutex = Mutex()
    private val loaded = mutableMapOf<String, LanguageDataPack>()
    fun available(lang: String) = lang in bundledPacks
    /** English and German have grammar only: no exam questions, idioms or lemma table yet. */
    fun hasExams(lang: String) = lang == Languages.FRENCH.code
    suspend fun load(lang: String): LanguageDataPack? = mutex.withLock {
        loaded[lang]?.let { return@withLock it }
        val spec = requireNotNull(Languages.byCode(lang))
        val root = bundledPacks[lang] ?: return@withLock null
        withContext(Dispatchers.IO) {
            suspend fun read(file: String) = Res.readBytes("$root/$file").decodeToString()
            val grammar = parseGrammarNotes(read("grammar/notes.json"), spec)
            val exercises = try { parseGrammarExercises(read("grammar/exercises.json")) } catch (_: Exception) { emptyMap() }
            val full = hasExams(lang)
            LanguageDataPack(if (full) loadLemmaLexicon(read("lexicon/lemmas.tsv"), read("lexicon/common_lemmas.txt"), spec) else loadLemmaLexicon("", "", spec),
                loadIdiomLexicon(if (full) read("lexicon/idioms.tsv") else "", spec), grammar,
                if (full) parseExamQuestions(read("exams/tcf-questions.json")) else ExamQuestionSet("", ExamSource("", "", ""), emptyList()),
                parseGrammarPosters(read("grammar/posters.json"), spec),
                grammarIndex = parseGrammarIndex(read("grammar/index.json"), spec, grammar),
                grammarLabels = Json.parseToJsonElement(read("grammar/labels.json")).jsonObject.mapValues { it.value.jsonPrimitive.content }, grammarExercises = exercises).also { loaded[lang] = it }
        }
    }
}
