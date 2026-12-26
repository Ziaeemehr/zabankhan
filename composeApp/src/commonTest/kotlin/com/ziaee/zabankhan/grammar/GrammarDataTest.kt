package com.ziaee.zabankhan.grammar

import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.translate.InMemoryKeyValueCache
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class GrammarDataTest {
    private fun note(id: String, title: String, aliases: List<String> = emptyList(), prose: String = "") = GrammarNote(
        id, "basics", "A1", title, "عنوان", emptyList(), aliases, emptyList(),
        listOf(GrammarBlock.Prose("summary", listOf(GrammarParagraph("p", prose))))
    )

    private val indexJson = """{"version":1,"sections":[{"id":"moods","titleEn":"Moods","titleFa":"وجه‌ها","children":[{"id":"subjunctive","titleEn":"Subjunctive","titleFa":"التزامی","aliases":["subjonctif","sibjunctif","التزامی"],"notes":["start","next"]}]}]}"""

    @Test fun indexPreservesBranchesAndReviewOrder() {
        val notes = listOf(note("next", "Next"), note("start", "Start"))
        val sections = parseGrammarIndex(indexJson, Languages.ENGLISH, notes)
        assertEquals("Moods", sections.single().titleLearning)
        assertEquals("Subjunctive", sections.single().children.single().titleLearning)
        assertEquals(listOf("start", "next"), sections.single().noteIds())
        for (query in listOf("subjonctif", " SIBJUNCTIF ", "التزامی")) {
            assertEquals(listOf("start", "next"), grammarReviewPath(sections, notes, query, Languages.ENGLISH).map { it.id })
        }
        for (query in listOf("", " ", "present", "subjonctif passé")) {
            assertTrue(grammarReviewPath(sections, notes, query, Languages.ENGLISH).isEmpty())
        }
        assertTrue(grammarReviewPath(emptyList(), notes, "subjonctif", Languages.ENGLISH).isEmpty())
    }

    @Test fun treeRowsKeepStableKeysAndOnlyShowExpandedDescendants() {
        val notes = listOf(note("start", "Start"), note("next", "Next"))
        val sections = parseGrammarIndex(indexJson, Languages.ENGLISH, notes)
        val closed = grammarTreeRows(sections, emptySet())
        assertEquals(listOf("section:moods"), closed.map { it.key })
        val branch = grammarTreeRows(sections, setOf("moods"))
        assertEquals(listOf("section:moods", "section:subjunctive"), branch.map { it.key })
        val expanded = grammarTreeRows(sections, setOf("moods", "subjunctive"))
        assertEquals(listOf("section:moods", "section:subjunctive", "note:start", "note:next"), expanded.map { it.key })
        assertEquals(listOf(0, 1, 2, 2), expanded.map { it.depth })
        assertEquals(branch.map { it.key }, expanded.take(2).map { it.key })
        assertEquals(closed, grammarTreeRows(sections, setOf("subjunctive")))
    }

    @Test fun previousAndNextFollowTheRoadmapAcrossBranchesWithoutWrapping() {
        val notes = listOf(note("last", "Last"), note("next", "Next"), note("start", "Start"))
        val json = indexJson.replace("}]}]}", "},{\"id\":\"last-section\",\"titleEn\":\"Last\",\"titleFa\":\"آخر\",\"notes\":[\"last\"]}]}]}")
        val sections = parseGrammarIndex(json, Languages.ENGLISH, notes)
        assertEquals(listOf("start", "next", "last"), sections.flatMap { it.noteIds() })
        assertEquals(null to "next", grammarNoteNeighbors(sections, notes, "start").let { it.first?.id to it.second?.id })
        assertEquals("start" to "last", grammarNoteNeighbors(sections, notes, "next").let { it.first?.id to it.second?.id })
        assertEquals("next" to null, grammarNoteNeighbors(sections, notes, "last").let { it.first?.id to it.second?.id })
        assertEquals(null to null, grammarNoteNeighbors(sections, notes, "missing"))
        assertEquals(null to null, grammarNoteNeighbors(emptyList(), notes, "start"))
    }

    @Test fun invalidIndexDoesNotProduceBrokenOrMissingLinks() {
        val notes = listOf(note("start", "Start"), note("next", "Next"))
        for (json in listOf("", "bad", indexJson.replace("next", "missing"),
            indexJson.replace("next", "start"), indexJson.replace(",\"next\"", ""),
            indexJson.replace("subjunctive", "moods"))) {
            assertTrue(parseGrammarIndex(json, Languages.ENGLISH, notes).isEmpty(), json)
        }
    }

    @Test fun aliasTitleMatchRanksBeforeBodyMatchAndPersianCompoundsMatch() {
        val index = GrammarSearchIndex(listOf(
            note("body", "Other", prose = "صفت ملکی"),
            note("alias", "Possessives", listOf("صفت ملکی", "نقل‌قول")),
        ), Languages.FRENCH)
        assertEquals(listOf("alias", "body"), index.search("صفت ملكي").map { it.note.id })
        assertEquals("alias", index.search("نقل قول").single().note.id)
    }

    @Test fun accentFoldRetainsSnippetOffsets() {
        val result = GrammarSearchIndex(listOf(note("body", "Other", prose = "Le cafe\u0301 est délicieux.")), Languages.FRENCH)
            .search("café").single()
        val snippet = assertNotNull(result.snippet)
        val range = snippet.highlights.single()
        assertEquals("cafe\u0301", snippet.text.substring(range.start, range.end))
    }

    @Test fun mostRecentOpenMovesToFrontAndHistoryIsBounded() {
        val original = (1..25).map { GrammarRecent("$it", it.toLong()) }
        assertEquals((25 downTo 6).map(Int::toString), normalizeGrammarRecents(original).map { it.id })
        val opened = openGrammarRecent(original, "10", 100)
        assertEquals("10", opened.first().id)
        assertEquals(20, opened.size)
        assertEquals(1, opened.count { it.id == "10" })
        val state = GrammarPrefsState(setOf("a/b + فارسی"), opened)
        assertEquals(state, decodeGrammarPrefs(encodeGrammarPrefs(state)))
        assertEquals(GrammarPrefsState(), decodeGrammarPrefs("broken"))
    }

    @Test fun preferencesPersistAndStaySeparateForLearningLanguages() = runTest {
        val cache = InMemoryKeyValueCache()
        val first = GrammarPrefs(cache, Languages.FRENCH.code)
        first.opened("articles")
        first.toggleFavourite("articles")
        val restored = GrammarPrefs(cache, Languages.FRENCH.code)
        restored.load()
        assertEquals("articles", restored.state.value.recents.single().id)
        assertEquals(setOf("articles"), restored.state.value.favourites)
        val english = GrammarPrefs(cache, Languages.ENGLISH.code)
        english.load()
        assertEquals(GrammarPrefsState(), english.state.value)
    }

    @Test fun englishAlternativeTitlesUseEnglishStopWords() {
        val index = GrammarSearchIndex(listOf(note("choice", "Affect or effect")), Languages.ENGLISH)
        assertEquals("choice", index.search("affect and effect").single().note.id)
    }

    @Test fun postersReadLearningLanguageAndSkipMalformedEntries() {
        val posters = parseGrammarPosters("""{"version":1,"posters":[{"id":"tenses","titleEn":"Tenses","titleFa":"زمان‌ها","file":"tenses.pdf","notes":["present"]},{"id":"broken"}]}""", Languages.ENGLISH)
        assertEquals("Tenses", posters.single().titleLearning)
        assertEquals("Tenses", posters.single().titleEnglish)
        assertEquals(listOf("present"), posters.single().notes)
        assertTrue(parseGrammarPosters("bad", Languages.ENGLISH).isEmpty())
    }

    @Test fun postersUseEnglishTranslationWhenPresentAndLearningTitleAsFallback() {
        val json = """{"version":1,"posters":[{"id":"translated","titleFr":"Les temps","titleEn":"Tenses","titleFa":"زمان‌ها","file":"t.pdf"},{"id":"fallback","titleFr":"Les articles","titleFa":"حرف تعریف","file":"a.pdf"}]}"""
        val posters = parseGrammarPosters(json, Languages.FRENCH)
        assertEquals(listOf("Tenses", "Les articles"), posters.map { it.titleEnglish })
    }

    @Test fun ligaturesFollowLearningLanguageNormalization() {
        assertEquals("coeur ae", foldForGrammarSearch("cœur Æ", Languages.FRENCH))
    }

    @Test fun englishGrammarReadsEnglishFields() {
        val json = """{"version":1,"notes":[{"id":"articles","group":"basics","level":"A1","titleEn":"Articles","titleFa":"حرف تعریف","aliasesEn":["a an the"],"aliasesFa":[],"related":[],"blocks":[{"type":"summary","markdown":[]},{"type":"usage","markdown":[]},{"type":"structure","patterns":[],"text":[]},{"type":"examples","items":[{"id":"one","en":"An apple","fa":"یک سیب","highlights":[[0,2]]}]}]}]}"""
        val parsed = parseGrammarNotes(json, Languages.ENGLISH).single()
        assertEquals("Articles", parsed.titleLearning)
        assertEquals("Articles", parsed.titleEnglish)
        assertEquals(listOf("a an the"), parsed.aliasesLearning)
        assertEquals("An apple", (parsed.blocks.last() as GrammarBlock.Examples).items.single().learning.text)
    }

    @Test fun germanGrammarReadsDeSuffixedPackFields() {
        val noteJson = """{"version":1,"notes":[{"id":"articles","group":"basics","level":"A1","titleDe":"Artikel","titleFa":"حرف تعریف","aliasesDe":["der die das"],"aliasesFa":[],"related":[],"blocks":[{"type":"summary","markdown":[]},{"type":"usage","markdown":[]},{"type":"structure","patterns":[],"text":[]},{"type":"examples","items":[{"id":"one","de":"Das Haus","fa":"خانه","highlights":[[0,3]]}]}]}]}"""
        val note = parseGrammarNotes(noteJson, Languages.GERMAN).single()
        assertEquals("Artikel", note.titleLearning)
        assertEquals(listOf("der die das"), note.aliasesLearning)
        assertEquals("Das Haus", (note.blocks.last() as GrammarBlock.Examples).items.single().learning.text)

        val index = """{"version":1,"sections":[{"id":"basics","titleDe":"Grundlagen","titleFa":"پایه","notes":["articles"],"aliases":[]}]}"""
        assertEquals("Grundlagen", parseGrammarIndex(index, Languages.GERMAN, listOf(note)).single().titleLearning)
        val posters = parseGrammarPosters("""{"version":1,"posters":[{"id":"articles","titleDe":"Artikel","titleFa":"حرف تعریف","file":"articles.webp","notes":["articles"]}]}""", Languages.GERMAN)
        assertEquals("Artikel", posters.single().titleLearning)
    }

    @Test fun spanishGrammarReadsEsSuffixedPackFields() {
        val noteJson = """{"version":1,"notes":[{"id":"articles","group":"basics","level":"A1","titleEs":"Artículos","titleFa":"حرف تعریف","aliasesEs":["el la los las"],"aliasesFa":[],"related":[],"blocks":[{"type":"summary","markdown":[]},{"type":"usage","markdown":[]},{"type":"structure","patterns":[],"text":[]},{"type":"examples","items":[{"id":"one","es":"La casa","fa":"خانه","highlights":[[0,2]]}]}]}]}"""
        val note = parseGrammarNotes(noteJson, Languages.SPANISH).single()
        assertEquals("Artículos", note.titleLearning)
        assertEquals(listOf("el la los las"), note.aliasesLearning)
        assertEquals("La casa", (note.blocks.last() as GrammarBlock.Examples).items.single().learning.text)

        val index = """{"version":1,"sections":[{"id":"basics","titleEs":"Conceptos básicos","titleFa":"پایه","notes":["articles"],"aliases":[]}]}"""
        assertEquals("Conceptos básicos", parseGrammarIndex(index, Languages.SPANISH, listOf(note)).single().titleLearning)
        val posters = parseGrammarPosters("""{"version":1,"posters":[{"id":"articles","titleEs":"Artículos","titleFa":"حرف تعریف","file":"articles.webp","notes":["articles"]}]}""", Languages.SPANISH)
        assertEquals("Artículos", posters.single().titleLearning)
    }

    @Test fun russianGrammarReadsRuSuffixedPackFields() {
        val index = """{"version":1,"sections":[{"id":"basics","titleRu":"Основы","titleFa":"پایه","notes":["cases"],"aliases":[]}]}"""
        val noteJson = """{"version":1,"notes":[{"id":"cases","group":"basics","level":"A1","titleRu":"Падежи","titleFa":"حالت‌ها","aliasesRu":[],"aliasesFa":[],"related":[],"blocks":[{"type":"summary","markdown":[]},{"type":"usage","markdown":[]},{"type":"structure","patterns":[],"text":[]},{"type":"examples","items":[{"id":"one","ru":"Это дом","fa":"این خانه است","highlights":[]}]}]}]}"""
        val note = parseGrammarNotes(noteJson, Languages.RUSSIAN).single()
        assertEquals("Падежи", note.titleLearning)
        assertEquals("Основы", parseGrammarIndex(index, Languages.RUSSIAN, listOf(note)).single().titleLearning)
    }

    @Test fun italianGrammarReadsItSuffixedPackFields() {
        val noteJson = """{"version":1,"notes":[{"id":"articles","group":"basics","level":"A1","titleIt":"Articoli","titleFa":"حرف تعریف","aliasesIt":["il lo la i gli le"],"aliasesFa":[],"related":[],"blocks":[{"type":"summary","markdown":[]},{"type":"usage","markdown":[]},{"type":"structure","patterns":[],"text":[]},{"type":"examples","items":[{"id":"one","it":"La casa","fa":"خانه","highlights":[[0,2]]}]}]}]}"""
        val note = parseGrammarNotes(noteJson, Languages.ITALIAN).single()
        assertEquals("Articoli", note.titleLearning)
        assertEquals(listOf("il lo la i gli le"), note.aliasesLearning)
        assertEquals("La casa", (note.blocks.last() as GrammarBlock.Examples).items.single().learning.text)

        val index = """{"version":1,"sections":[{"id":"basics","titleIt":"Concetti di base","titleFa":"پایه","notes":["articles"],"aliases":[]}]}"""
        assertEquals("Concetti di base", parseGrammarIndex(index, Languages.ITALIAN, listOf(note)).single().titleLearning)
        val posters = parseGrammarPosters("""{"version":1,"posters":[{"id":"articles","titleIt":"Articoli","titleFa":"حرف تعریف","file":"articles.webp","notes":["articles"]}]}""", Languages.ITALIAN)
        assertEquals("Articoli", posters.single().titleLearning)
    }
}
