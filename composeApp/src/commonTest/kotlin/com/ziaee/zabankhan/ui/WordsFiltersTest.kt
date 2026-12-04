package com.ziaee.zabankhan.ui

import com.ziaee.zabankhan.data.VocabEntry
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.srs.VocabStatus
import com.ziaee.zabankhan.srs.vocabularyLessonNumbers
import kotlin.test.Test
import kotlin.test.assertEquals

class WordsFiltersTest {
    @Test fun lessonLabelsMatchExactNumbersAndSupportCombinedSelections() {
        val language = Languages.FRENCH
        val words = listOf(
            VocabEntry(id = 1, lang = language.code, word = "a", meaning = "معنی — Leçon 1", listId = 7),
            VocabEntry(id = 2, lang = language.code, word = "b", meaning = "معنی — Leçon 13", listId = 7),
            VocabEntry(id = 3, lang = language.code, word = "c", meaning = "Leçon 16", listId = 7),
            VocabEntry(id = 4, lang = language.code, word = "d", meaning = "معنی — Leçon 130", listId = 7),
            VocabEntry(id = 5, lang = language.code, word = "e", meaning = "معنی — Leçon 14", listId = 8),
            VocabEntry(id = 6, lang = language.code, word = "f", meaning = "بدون برچسب", listId = 7),
        )
        val lessons = (13..16).toSet()
        val ids = words.filter { word -> vocabularyLessonNumbers(word, language).any { it in lessons } }
            .mapTo(mutableSetOf()) { it.id }
        assertEquals(listOf(2L, 3L), scopeReviewEntries(words, 7, ids).map { it.id })
        assertEquals(setOf(1, 21), vocabularyLessonNumbers(words.first().copy(meaning = "Leçon 1\nمعنی — Leçon 21"), language))
    }

    @Test fun autocompleteShowsDistinctPrefixCompletionsForTheFilteredWords() {
        val language = Languages.FRENCH
        val words = listOf(
            VocabEntry(lang = language.code, word = "école"),
            VocabEntry(lang = language.code, word = "école"),
            VocabEntry(lang = language.code, word = "écouter"),
            VocabEntry(lang = language.code, word = "éco"),
            VocabEntry(lang = language.code, word = "une école"),
            VocabEntry(lang = language.code, word = "écorce", learned = true),
        )
        val filtered = filterVocabulary(words, -1, "ECO", VocabStatus.NEW, language)
        assertEquals(listOf("école", "écouter"), vocabularyCompletions(filtered, "ECO", language))
        assertEquals(emptyList(), vocabularyCompletions(filtered, "", language))
    }

    @Test fun englishPreviewAudioUsesLearningLanguageScript() {
        assertEquals("book", flashcardWordAudioText(VocabEntry(lang = Languages.ENGLISH.code, word = "book")))
        assertEquals(null, flashcardWordAudioText(VocabEntry(lang = Languages.ENGLISH.code, word = "کتاب")))
    }

    @Test fun englishLearningLanguageMatchesMeaningAndSentence() {
        val words = listOf(
            VocabEntry(id = 1, lang = Languages.ENGLISH.code, word = "book", meaning = "کتاب", sentence = "I read every morning.", listId = 7),
            VocabEntry(id = 2, lang = Languages.ENGLISH.code, word = "walk", meaning = "راه رفتن", listId = 8),
        )
        assertEquals(listOf(1L), filterVocabulary(words, -1, "MORNING", null, Languages.ENGLISH).map { it.id })
        assertEquals(listOf(1L), filterVocabulary(words, 7, "کتاب", VocabStatus.NEW, Languages.ENGLISH).map { it.id })
        assertEquals(emptyList(), filterVocabulary(words, 8, "book", null, Languages.ENGLISH))
    }
    @Test fun statusAndUnfiledFiltersIntersect() {
        val words = listOf(
            VocabEntry(id = 1, lang = Languages.ENGLISH.code, word = "new"),
            VocabEntry(id = 2, lang = Languages.ENGLISH.code, word = "known", learned = true),
            VocabEntry(id = 3, lang = Languages.ENGLISH.code, word = "filed", learned = true, listId = 7),
        )
        assertEquals(listOf(2L), filterVocabulary(words, 0, "", VocabStatus.LEARNED, Languages.ENGLISH).map { it.id })
        assertEquals(listOf(1L), filterVocabulary(words, -1, "", VocabStatus.NEW, Languages.ENGLISH).map { it.id })
    }
}
