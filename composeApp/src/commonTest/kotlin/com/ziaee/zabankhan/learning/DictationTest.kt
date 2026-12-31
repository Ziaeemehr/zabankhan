package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.data.VocabEntry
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

    @Test fun flashcardExampleUsesAllThreeRoundsAndItsSentenceTranslation() {
        val card = VocabEntry(id = 7, lang = french.code, word = "chat", sentence = "Le chat\ndort.", meaning = "cat")
        val example = flashcardDictation(card, "The cat is sleeping.", Languages.ENGLISH.code)
        var session = DictationSession(listOf(example))
        assertEquals(DictationRound.LISTEN, session.round)
        assertEquals("Le chat dort.", session.sentence.text)
        session = session.next(true)
        assertEquals(DictationRound.HEAR, session.round)
        session = session.copy(typed = example.text).next(true)
        assertEquals(DictationRound.MEANING, session.round)
        assertEquals("The cat is sleeping.", session.sentence.meaningFor(Languages.ENGLISH.code))
        session = session.copy(typed = example.text).next(true)
        assertEquals(DictationRound.DONE, session.round)
        assertTrue(session.missed.isEmpty())
        assertEquals(":card-7", example.id)
    }

    @Test fun longFlashcardExamplesCanBeEnteredAndSavedInFull() {
        val text = "Le chat dort. ".repeat(24).trim()
        val card = VocabEntry(lang = french.code, word = "chat", sentence = text)
        val example = flashcardDictation(card, null, Languages.ENGLISH.code)
        val session = DictationSession(listOf(example), round = DictationRound.HEAR, typed = text)
        assertTrue(dictationCorrect(text, example.text, french, strictAccents = true, strictCase = true))
        assertEquals(text, session.next(true).answers.single().typed)
        assertEquals("", example.meaning)
    }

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

    @Test fun eachSentenceTakesItsStepsBeforeTheNextAndAllComeBackAtTheEnd() {
        var session = DictationSession(listOf(sentence(1), sentence(2, meaning = ""), sentence(3)))
        val steps = mutableListOf<Pair<DictationRound, Int>>()
        var progress = -1f
        while (session.round != DictationRound.DONE) {
            steps += session.round to session.index
            assertTrue(session.progress > progress)
            progress = session.progress
            session = session.copy(typed = "x").next(correct = steps.size != 2)
        }
        assertEquals(
            listOf(
                DictationRound.LISTEN to 0, DictationRound.HEAR to 0, DictationRound.MEANING to 0,
                DictationRound.LISTEN to 1, DictationRound.HEAR to 1, // no meaning to write from
                DictationRound.LISTEN to 2, DictationRound.HEAR to 2, DictationRound.MEANING to 2,
                DictationRound.REVIEW to 0, DictationRound.REVIEW to 2,
            ),
            steps,
        )
        assertEquals(listOf("l:1"), session.missed.map { it.id })
        assertEquals(1f, session.progress)
        assertTrue(session.skippedMeanings)
        val untranslated = DictationSession(listOf(sentence(1, ""), sentence(2, ""))).next(true).next(true).next(true).next(true)
        assertEquals(DictationRound.DONE, untranslated.round)
    }

    @Test fun meaningWaitsForPendingTranslationsAndReportsPartialSkips() {
        val lost = sentence(1, "")
        val late = sentence(2, "")
        var session = DictationSession(listOf(lost, late), pendingMeanings = setOf(lost.id, late.id)).next(true).next(true)
        assertEquals(DictationRound.MEANING to 0, session.round to session.index)
        assertTrue(session.waitingForMeaning)
        assertEquals(session, session.next(false))
        session = session.resolveMeaning(lost.id, "", Languages.ENGLISH.code)
        assertEquals(DictationRound.LISTEN to 1, session.round to session.index)

        session = session.next(true).next(true)
        assertTrue(session.waitingForMeaning)
        session = session.resolveMeaning(late.id, "The translation", Languages.ENGLISH.code)
        assertFalse(session.waitingForMeaning)
        assertEquals("The translation", session.sentence.meaning)
        session = session.next(true)
        assertEquals(DictationRound.REVIEW to 1, session.round to session.index)
        session = session.next(true)
        assertEquals(DictationRound.DONE, session.round)
        assertTrue(session.skippedMeanings)
        assertEquals(listOf(late.id), session.answers.filter { it.round == DictationRound.MEANING }.map { it.sentence })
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
            Triple("Allez vous bien", "Allez-vous bien ?", french),
            Triple("Allez-vous bien", "Allez vous bien ?", french),
            Triple("Je dis 'oui", "Je dis ‘oui’", french),
        )
        for ((typed, expected, language) in cases) {
            assertTrue(dictationCorrect(typed, expected, language, strictAccents = true))
            assertTrue(dictationDiff(typed, expected, language, strictAccents = true).all { it.matches })
        }
        for (typed in listOf("tappelles", "t appelles", "t-appelles")) assertFalse(matchesDictation(typed, "t’appelles", french), typed)
        for (typed in listOf("t'appelles", "t’appelles", "tʼappelles")) assertTrue(matchesDictation(typed, "t’appelles", french), typed)
        assertFalse(matchesDictation("I dont know", "I don't know", Languages.ENGLISH))
        assertEquals(listOf("t’appelles"), dictationDiff("Tu tappelles Paul", "Tu t’appelles Paul", french).filterNot { it.matches }.map { it.expected })
    }

    @Test fun commasCountOnlyWhenTheLearnerWantsIt() {
        val text = "Non, j’habite à Lyon."
        fun correct(typed: String, strict: Boolean) = dictationCorrect(typed, text, french, strictAccents = true, strictCommas = strict)
        for (typed in listOf("Non j'habite à Lyon", "Non, j'habite, à Lyon")) {
            assertTrue(correct(typed, strict = false))
            assertFalse(correct(typed, strict = true))
        }
        assertTrue(correct("Non, j'habite à Lyon", strict = true))
        assertTrue(correct("Non , j'habite à Lyon", strict = true))
        assertEquals(
            listOf("Non" to "Non,"),
            dictationDiff("Non j'habite à Lyon", text, french, strictCommas = true).filterNot { it.matches }.map { it.entered to it.expected },
        )
        assertTrue(dictationDiff("Non j'habite à Lyon", text, french).all { it.matches })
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
