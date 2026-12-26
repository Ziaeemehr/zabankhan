package com.ziaee.zabankhan.dictionary

import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.resources.*
import org.jetbrains.compose.resources.StringResource

/** One grammar fact shown at the top of an entry. [auxiliary] is the helper verb a participle takes. */
internal data class KeyFact(val label: StringResource, val value: String, val note: String = "", val auxiliary: String = "")

/** [shownForms] are the form keys the facts show in full, so the forms section does not repeat them. */
internal data class KeyFacts(val facts: List<KeyFact>, val shownForms: Set<String>)

/** The forms a learner checks first. Only what the pack holds is shown; nothing is guessed. */
internal fun entryKeyFacts(entry: Entry, lang: LanguageSpec): KeyFacts {
    val facts = mutableListOf<KeyFact>()
    val shown = mutableSetOf<String>()
    fun values(key: String) = entry.forms[key].orEmpty().filter(String::isNotBlank).distinct()
    fun form(key: String, label: StringResource, transform: (String) -> String = { it }) {
        val found = values(key)
        if (found.isEmpty()) return
        facts += KeyFact(label, found.joinToString(" / ", transform = transform))
        shown += key
    }
    /** First singular of a tense with its pronoun, plus the first plural of the present. The conjugation table has the rest. */
    fun tense(key: String, label: StringResource) {
        val forms = entry.forms[key].orEmpty()
        val pronouns = dictionaryTensePronouns(key, lang)
        fun person(index: Int) = forms.getOrNull(index)?.takeIf(String::isNotBlank)
            ?.let { withPronoun(pronouns.getOrElse(index) { "" }, it, lang) }.orEmpty()
        if (person(0).isNotEmpty()) facts += KeyFact(label, person(0), if (key == "pres") person(3) else "")
    }
    fun participle() {
        val found = values("pp")
        if (found.isEmpty()) return
        facts += KeyFact(Res.string.own_form_pp, found.joinToString(" / "), auxiliary = values("aux").joinToString(" / "))
        shown += setOf("pp", "aux")
    }
    when (entry.pos) {
        "verb" -> when (lang.code) {
            Languages.FRENCH.code -> {
                participle()
                values("ppr").firstOrNull()?.let { facts += KeyFact(Res.string.own_es_gerund, "en $it") }
                tense("pres", Res.string.own_form_pres)
                tense("fut", Res.string.own_form_fut)
            }
            Languages.GERMAN.code -> {
                form("third_person", Res.string.own_form_pres) { "er/sie/es $it" }
                form("past", Res.string.own_de_preterite)
                participle()
                form("zu_infinitive", Res.string.own_de_zu_infinitive)
            }
            Languages.RUSSIAN.code -> {
                form("aspect_partner", Res.string.own_ru_aspect_partner)
                if (values("pres").isNotEmpty()) tense("pres", Res.string.own_form_pres) else tense("fut", Res.string.own_form_fut)
                values("past").takeIf { it.isNotEmpty() }?.let { facts += KeyFact(Res.string.own_form_past, it.first(), it.getOrElse(1) { "" }) }
                form("imperative", Res.string.own_form_imp)
            }
            Languages.SPANISH.code, Languages.ITALIAN.code -> {
                participle()
                form("gerund", Res.string.own_es_gerund)
                tense("pres", Res.string.own_form_pres)
                if (lang.code == Languages.SPANISH.code) tense("preterite", Res.string.own_es_preterite)
                else tense("past_historic", Res.string.own_it_past_historic)
                tense("fut", Res.string.own_form_fut)
            }
            else -> {
                form("past", Res.string.own_form_past)
                participle()
                form("third_person", Res.string.own_form_3s)
                form("ppr", Res.string.own_form_ppr)
            }
        }
        "noun" -> if (lang.code == Languages.RUSSIAN.code) {
            entry.forms["genitive"]?.firstOrNull()?.takeIf(String::isNotBlank)?.let { facts += KeyFact(Res.string.own_ru_genitive, it) }
            entry.forms["nominative"]?.getOrNull(1)?.takeIf(String::isNotBlank)?.let { facts += KeyFact(Res.string.own_form_pl, it) }
        } else {
            form("plural", Res.string.own_form_pl) { withPluralArticle(it, entry.gender, lang) }
            form("feminine", Res.string.own_form_f) { entry.copy(word = it, gender = "f").wordFamilyArticle(lang).orEmpty() + it }
            form("plural_feminine", Res.string.own_form_f_pl) { withPluralArticle(it, "f", lang) }
            form("genitive", Res.string.own_de_genitive)
        }
        "adjective" -> {
            if (lang.code == Languages.RUSSIAN.code) entry.forms["nominative"]?.takeIf { it.size == 4 }?.let { cells ->
                listOf(Res.string.own_form_m, Res.string.own_de_neuter, Res.string.own_form_f, Res.string.own_form_pl)
                    .zip(cells).filter { it.second.isNotBlank() }.forEach { (label, value) -> facts += KeyFact(label, value) }
            } else {
                if (values("masculine").isNotEmpty()) form("masculine", Res.string.own_form_m)
                else if (values("feminine").isNotEmpty()) facts += KeyFact(Res.string.own_form_m, entry.word)
                form("feminine", Res.string.own_form_f)
                form("masculine_plural", if (values("feminine_plural").isNotEmpty()) Res.string.own_form_m_pl else Res.string.own_form_pl)
                form("plural", Res.string.own_form_pl)
                form("feminine_plural", Res.string.own_form_f_pl)
                form("plural_feminine", Res.string.own_form_f_pl)
            }
            form("comparative", Res.string.own_de_comparative)
            form("superlative", Res.string.own_de_superlative)
        }
        "adverb" -> entry.wordFamily.filter { it.pos == "adjective" }
            .maxByOrNull { it.word.commonPrefixWith(entry.word, ignoreCase = true).length }
            ?.takeIf { it.word.commonPrefixWith(entry.word, ignoreCase = true).length >= 3 }
            ?.let { facts += KeyFact(Res.string.own_from_adjective, it.word) }
    }
    return KeyFacts(facts, shown)
}

/** French conjugation group (1, 2 or 3), or null when the pack has no conjugation to tell. */
internal fun frenchVerbGroup(entry: Entry, lang: LanguageSpec): Int? {
    if (lang.code != Languages.FRENCH.code || entry.pos != "verb") return null
    val infinitive = entry.forms["inf"]?.firstOrNull() ?: return null
    val participle = entry.forms["ppr"]?.firstOrNull()?.takeIf(String::isNotBlank) ?: return null
    return when {
        infinitive == "aller" -> 3
        infinitive.endsWith("er") -> 1
        (infinitive.endsWith("ir") || infinitive.endsWith("ïr")) && (participle.endsWith("issant") || participle.endsWith("ïssant")) -> 2
        else -> 3
    }
}

internal fun withPluralArticle(plural: String, gender: String, lang: LanguageSpec): String {
    val article = dictionaryPluralArticle(plural, gender, lang) ?: lang.dictionaryNounArticles["p"] ?: return plural
    return if (plural.substringBefore(' ').lowercase() in lang.dictionaryLeadingArticles) plural else "$article $plural"
}

private fun withPronoun(pronoun: String, form: String, lang: LanguageSpec): String {
    if (pronoun.isEmpty()) return form
    val initial = form.first().lowercaseChar()
    if (lang.code == Languages.FRENCH.code && pronoun == "je") {
        if (initial in lang.dictionaryElidingInitials) return "j'$form"
        // Spelling does not tell whether h blocks elision (j'habite, je hais).
        if (initial in lang.dictionaryAmbiguousArticleInitials) return form
    }
    return "$pronoun $form"
}
