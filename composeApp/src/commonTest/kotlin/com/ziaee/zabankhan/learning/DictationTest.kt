package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.watch.SubtitleCue
import kotlinx.serialization.json.Json
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DictationTest {
    private val french = Languages.FRENCH
    private fun sentence(id: Int, meaning: String = "m$id") =
        DictationSentence("Phrase numéro $id", meaning, level = "A1", lessonId = "l", turnId = "$id")

    @Test fun accentsAreSeparateFromWrongLetters() {
        fun accents(typed: String, expected: String) = typingMarks(typed, expected, french).accents.map { typed[it] }.joinToString("")
        assertEquals("a", accents("J'habite a", "J’habite à Paris"))
        assertEquals("ee", accents("eleve", "Élève").take(2))
        assertEquals("", accents("ÉLÈVE", "Élève"))
        assertEquals("", accents("e\u0301lève", "Élève"))
        assertEquals("à", accents("il à", "Il a faim"))
        assertEquals("", accents("soeur", "sœur"))
        assertEquals(emptySet(), typingMarks("J'habite a", "J’habite à Paris", french).wrong)
        assertTrue(dictationCorrect("j'habite a paris", "J’habite à Paris.", french, strictAccents = false))
        assertFalse(dictationCorrect("j'habite a paris", "J’habite à Paris.", french, strictAccents = true))
        assertTrue(dictationCorrect("j'habite à paris", "J’habite à Paris.", french, strictAccents = true))
        assertFalse(dictationCorrect("j'habite à Paris", "J’habite à Paris.", french, strictAccents = false, strictCase = true))
        assertTrue(dictationCorrect("J'habite a Paris", "J’habite à Paris.", french, strictAccents = false, strictCase = true))
        assertEquals(setOf(0, 11), typingMarks("j'habite à paris", "J’habite à Paris.", french, strictCase = true).wrong)
        assertEquals(listOf(false, true, false), dictationDiff("j'habite à paris", "J’habite à Paris.", french, strictCase = true).map { it.matches })
        assertEquals(listOf(true, false, true), dictationDiff("j'habite a paris", "J’habite à Paris", french, true).map { it.matches })
    }

    @Test fun sessionGoesThroughThreeRoundsAndSkipsSentencesWithoutMeaning() {
        var session = DictationSession(listOf(sentence(1), sentence(2, meaning = "")))
        session = session.next(true).next(true)
        assertEquals(DictationRound.HEAR to 0, session.round to session.index)
        session = session.copy(typed = "x").next(false).next(true)
        assertEquals(DictationRound.MEANING to 0, session.round to session.index)
        session = session.next(true)
        assertEquals(DictationRound.DONE, session.round)
        assertEquals(listOf("l:1"), session.missed.map { it.id })
        assertEquals(1f, session.progress)
        val untranslated = DictationSession(listOf(sentence(1, ""))).next(true).next(true)
        assertEquals(DictationRound.DONE, untranslated.round)
    }

    @Test fun meaningWaitsForPendingTranslationsAndReportsPartialSkips() {
        val first = sentence(1)
        val pending = sentence(2, "")
        val last = sentence(3, "")
        var session = DictationSession(listOf(first, pending, last), pendingMeanings = setOf(pending.id, last.id))
        repeat(6) { session = session.next(true) }
        assertEquals(DictationRound.MEANING to 0, session.round to session.index)

        session = session.next(true)
        assertEquals(pending, session.sentence)
        assertTrue(session.waitingForMeaning)
        assertEquals(session, session.next(false))
        session = session.resolveMeaning(pending.id, "", Languages.ENGLISH.code)
        assertEquals(last, session.sentence)
        assertTrue(session.waitingForMeaning)
        session = session.resolveMeaning(last.id, "The translation", Languages.ENGLISH.code)
        assertFalse(session.waitingForMeaning)
        assertEquals("The translation", session.sentence.meaning)
        session = session.next(true)
        assertEquals(DictationRound.DONE, session.round)
        assertTrue(session.skippedMeanings)
        assertEquals(listOf(first.id, last.id), session.answers.filter { it.round == DictationRound.MEANING }.map { it.sentence })
    }

    @Test fun savedMistakeMeaningsRequireTheCurrentLocale() {
        val old = Json.decodeFromString<DictationSentence>("""{"text":"Une phrase","meaning":"A sentence"}""")
        assertEquals("A sentence", old.meaning)
        assertNull(old.meaningLocale)
        val english = Languages.ENGLISH.code
        val italian = Languages.ITALIAN.code
        assertEquals("", old.meaningFor(english))
        val tagged = old.copy(meaningLocale = english)
        val restored = Json.decodeFromString<DictationSentence>(Json.encodeToString(tagged))
        assertEquals("A sentence", restored.meaningFor(english))
        assertEquals("", restored.meaningFor(italian))
    }

    @Test fun numbersAndInternalPunctuationCountConsistently() {
        assertTrue(matchesDictation("Il a 12 pommes", "Il a 12 pommes.", french))
        assertFalse(matchesDictation("Il a 13 pommes", "Il a 12 pommes.", french))
        assertFalse(matchesDictation("Il a pommes", "Il a 12 pommes.", french))
        assertEquals(listOf("12"), dictationDiff("Il a pommes", "Il a 12 pommes.", french).filterNot { it.matches }.map { it.expected })
        val cases = listOf(
            Triple("I dont know", "I don't know", Languages.ENGLISH),
            Triple("Allez vous bien", "Allez-vous bien ?", french),
            Triple("jhabite", "j’habite", french),
            Triple("j habite", "j’habite", french),
        )
        for ((typed, expected, language) in cases) {
            assertTrue(dictationCorrect(typed, expected, language, strictAccents = true))
            assertTrue(dictationDiff(typed, expected, language, strictAccents = true).all { it.matches })
        }
        assertFalse(matchesDictation("j habite", "jhabite", french))
        assertEquals(listOf("ici"), dictationDiff("j habite ailleurs", "j’habite ici", french).filterNot { it.matches }.map { it.expected })
    }

    @Test fun optionalVowelAccentsPreserveDistinctLettersAndGermanMatching() {
        val italian = Languages.ITALIAN
        for (typed in listOf("citta", "cittá", "citta\u0301")) {
            assertTrue(dictationCorrect(typed, "città", italian, strictAccents = false))
            assertFalse(dictationCorrect(typed, "città", italian, strictAccents = true))
        }
        assertFalse(matchesDictation("ano", "año", Languages.SPANISH))
        assertFalse(matchesDictation("маи", "май", Languages.RUSSIAN))
        assertTrue(dictationCorrect("schon", "schön", Languages.GERMAN, strictAccents = false))
        assertFalse(dictationCorrect("schon", "schön", Languages.GERMAN, strictAccents = true))
    }

    @Test fun hintKeepsTheRightWordsAndCountsAsHelp() {
        val session = DictationSession(listOf(sentence(1)), DictationRound.HEAR)
        assertEquals("Phrase ", session.hint(french).typed)
        assertEquals("Phrase numéro ", session.copy(typed = "phrase nu").hint(french).typed)
        val helped = session.copy(typed = "phrase numero").hint(french)
        assertEquals("Phrase numéro 1", helped.typed)
        assertFalse(helped.next(true).answers.single().correct)
    }

    @Test fun newSentencesComeFirstAndKeepTheirOrder() {
        val pool = (1..8).map { sentence(it) }
        val first = pickDictation(pool, emptySet(), Random(1))
        assertEquals(DICTATION_SET_SIZE, first.size)
        assertEquals(first, first.sortedBy { it.turnId })
        val second = pickDictation(pool, first.map { it.id }.toSet(), Random(2))
        assertTrue((pool - first.toSet()).all { it in second })
        assertEquals(2, pickDictation(pool.take(2), first.map { it.id }.toSet()).size)
    }

    @Test fun videoSentencesAreShortAndWhole() {
        fun cue(at: Long, text: String) = SubtitleCue(at, at + 2_000, text)
        val cues = listOf(
            cue(0, "Je mange une pomme rouge."), cue(5_000, "Oui."), cue(10_000, "♪ La la la la. ♪"),
            cue(15_000, "Où est-ce que"), cue(17_000, "tu vas ?"), cue(25_000, "alors je vais au marché"),
            cue(35_000, "et puis je rentre."),
        )
        assertEquals(listOf("Je mange une pomme rouge.", "Où est-ce que tu vas ?"), videoDictation(cues, french, "abcdefghijk", "").map { it.text })
    }
}
