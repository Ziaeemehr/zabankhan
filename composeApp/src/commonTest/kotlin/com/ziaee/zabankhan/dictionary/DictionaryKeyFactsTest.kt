package com.ziaee.zabankhan.dictionary

import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.resources.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DictionaryKeyFactsTest {
    private fun entry(word: String, pos: String, gender: String = "", family: List<DictionaryHeadword> = emptyList(), vararg forms: Pair<String, List<String>>) =
        Entry(1, word, pos, 5, "", gender, "", emptyList(), mapOf(*forms), emptyList(), emptyList(), wordFamily = family)

    private fun values(entry: Entry, lang: LanguageSpec) = entryKeyFacts(entry, lang).facts.map { it.value }

    private val prendre = entry("prendre", "verb", forms = arrayOf(
        "inf" to listOf("prendre"), "aux" to listOf("avoir"), "ppr" to listOf("prenant"), "pp" to listOf("pris"),
        "pres" to listOf("prends", "prends", "prend", "prenons", "prenez", "prennent"),
        "fut" to listOf("prendrai", "prendras", "prendra", "prendrons", "prendrez", "prendront"),
    ))

    @Test fun frenchVerbLeadsWithParticipleGerundAndPersons() {
        val result = entryKeyFacts(prendre, Languages.FRENCH)
        assertEquals(listOf("pris", "en prenant", "je prends", "je prendrai"), result.facts.map { it.value })
        assertEquals("avoir", result.facts.first().auxiliary)
        assertEquals("nous prenons", result.facts[2].note)
        // The tables stay available, so only the fully shown forms are hidden from them.
        assertEquals(setOf("pp", "aux"), result.shownForms)
        assertEquals(3, dictionaryFormCount(prendre, Languages.FRENCH, result.shownForms)) // two tenses and the present participle
    }

    @Test fun frenchPronounElidesOnlyWhereSpellingTells() {
        fun present(form: String) = values(entry("x", "verb", forms = arrayOf("pres" to listOf(form))), Languages.FRENCH).single()
        assertEquals("j'aime", present("aime"))
        assertEquals("habite", present("habite"))
        assertEquals("je vais", present("vais"))
    }

    @Test fun frenchVerbGroups() {
        fun group(infinitive: String, participle: String) =
            frenchVerbGroup(entry(infinitive, "verb", forms = arrayOf("inf" to listOf(infinitive), "ppr" to listOf(participle))), Languages.FRENCH)
        assertEquals(1, group("manger", "mangeant"))
        assertEquals(2, group("finir", "finissant"))
        assertEquals(3, group("partir", "partant"))
        assertEquals(3, group("aller", "allant"))
        assertEquals(3, frenchVerbGroup(prendre, Languages.FRENCH))
        assertEquals(null, frenchVerbGroup(entry("se lever", "verb", forms = arrayOf("inf" to listOf("se lever"))), Languages.FRENCH))
    }

    @Test fun adjectiveShowsEveryAgreementForm() {
        val beau = entry("beau", "adjective", forms = arrayOf("masculine" to listOf("beau"), "feminine" to listOf("belle"),
            "masculine_plural" to listOf("beaux"), "feminine_plural" to listOf("belles")))
        assertEquals(listOf("beau", "belle", "beaux", "belles"), values(beau, Languages.FRENCH))
        assertEquals(0, dictionaryFormCount(beau, Languages.FRENCH, entryKeyFacts(beau, Languages.FRENCH).shownForms))
        val bueno = entry("bueno", "adjective", forms = arrayOf("feminine" to listOf("buena"), "plural" to listOf("buenos", "buenas")))
        assertEquals(listOf("bueno", "buena", "buenos / buenas"), values(bueno, Languages.SPANISH))
    }

    @Test fun nounShowsArticlesOfTheLanguage() {
        val acteur = entry("acteur", "noun", "m", forms = arrayOf("plural" to listOf("acteurs"), "feminine" to listOf("actrice")))
        assertEquals("l'acteur", acteur.displayDictionaryHeadword(Languages.FRENCH))
        assertEquals(listOf("les acteurs", "l'actrice"), values(acteur, Languages.FRENCH))
        val haus = entry("Haus", "noun", "n", forms = arrayOf("genitive" to listOf("Hauses"), "plural" to listOf("Häuser")))
        assertEquals(listOf("die Häuser", "Hauses"), values(haus, Languages.GERMAN))
        assertEquals(listOf("children"), values(entry("child", "noun", forms = arrayOf("plural" to listOf("children"))), Languages.ENGLISH))
    }

    @Test fun otherLanguagesShowTheirOwnVerbForms() {
        val go = entry("go", "verb", forms = arrayOf("third_person" to listOf("goes"), "ppr" to listOf("going"), "past" to listOf("went"), "pp" to listOf("gone")))
        assertEquals(listOf("went", "gone", "goes", "going"), values(go, Languages.ENGLISH))
        val take = entry("брать", "verb", forms = arrayOf("aspect_partner" to listOf("взять"), "pres" to listOf("беру", "берёшь", "берёт", "берём"),
            "past" to listOf("брал", "брала"), "imperative" to listOf("бери", "берите")))
        assertEquals(listOf("взять", "я беру", "брал", "бери / берите"), values(take, Languages.RUSSIAN))
    }

    @Test fun adverbNamesTheAdjectiveItComesFrom() {
        val family = listOf(DictionaryHeadword("bonheur", "noun"), DictionaryHeadword("heureux", "adjective"))
        assertEquals(listOf("heureux"), values(entry("heureusement", "adverb", family = family), Languages.FRENCH))
        assertTrue(values(entry("devant", "adverb", family = listOf(DictionaryHeadword("avant", "adjective"))), Languages.FRENCH).isEmpty())
    }

    @Test fun familyWordsShowWhatWasAddedToTheBase() {
        assertEquals(Triple("re", "prendre", ""), familyWordParts("reprendre", "prendre"))
        assertEquals(Triple("", "pren", "able"), familyWordParts("prenable", "prendre"))
        assertEquals(Triple("", "prise", ""), familyWordParts("prise", "prendre"))
        assertEquals(Triple("", "prendre", ""), familyWordParts("prendre", "prendre"))
    }

    @Test fun relatedWordsPreferTheLearnerLayerAndLimitEachSense() {
        fun sense(vararg synonyms: String) = Sense("x", "", emptyList(), emptyList(), synonyms.toList())
        val pack = Entry(1, "chaud", "adjective", 1, "", "", "", listOf(sense("chaud", "a", "b", "c"), sense("a", "d")), emptyMap(), emptyList(), emptyList())
        assertEquals(listOf("a", "b", "d"), pack.relatedWords({ it.synonyms }, { it.synonyms }))
        val learner = LearnerEntry("chaud", "adjective", listOf(LearnerSense("def", synonyms = listOf("motivé"))), emptyList(), emptyList(), "", "", emptyList())
        assertEquals(listOf("motivé"), pack.copy(learner = learner).relatedWords({ it.synonyms }, { it.synonyms }))
    }
}
