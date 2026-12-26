package com.ziaee.zabankhan.ui

import com.ziaee.zabankhan.data.VocabEntry
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.lang.normalizeForMatch
import com.ziaee.zabankhan.srs.VocabStatus
import com.ziaee.zabankhan.srs.status

/** Scope, status and text filters are intersected; counts stay scoped to the selected deck. */
fun filterVocabulary(words: List<VocabEntry>, deck: Long, query: String, status: VocabStatus?, language: LanguageSpec): List<VocabEntry> {
    val needle = normalizeForMatch(query, language)
    return words.filter { entry ->
        (deck == -1L || (entry.listId ?: 0L) == deck) &&
            (status == null || entry.srsState().status() == status) &&
            normalizeForMatch(entry.word + " " + entry.meaning.orEmpty() + " " + entry.sentence, language).contains(needle)
    }
}

internal fun vocabularyCompletions(words: List<VocabEntry>, query: String, language: LanguageSpec, lexiconWords: Set<String> = emptySet()): List<String> {
    val prefix = normalizeForMatch(query.trim(), language)
    if (prefix.isBlank()) return emptyList()
    return (words.asSequence().map { it.word } + lexiconWords.asSequence()).distinct().filter { word ->
        val normalized = normalizeForMatch(word, language)
        normalized.startsWith(prefix) && normalized.length > prefix.length
    }.take(8).toList()
}

/** Spreadsheet examples follow the active pack's language, including English learning screens. */
internal fun wordsCsvSample(language: String): String = when (language) {
    Languages.ITALIAN.code -> """word,meaning,sentence,deck
amico,friend,L’amico arriva oggi,Italiano
acqua,water,Bevo dell’acqua,Italiano
parlare,to speak,Mi piace parlare italiano,Italiano
"""
    Languages.RUSSIAN.code -> """word,meaning,sentence,deck
друг,friend,Мой друг приходит сегодня.,Русский
вода,water,"Дайте, пожалуйста, воды.",Русский
говорить,to speak,Я люблю говорить по-русски.,Русский
"""
    Languages.SPANISH.code -> """word,meaning,sentence,deck
hola,hello / سلام,"Hola, ¿cómo estás?",Básico
gracias,thank you / ممنون,¡Muchas gracias!,Básico
la estación,station / ایستگاه,Voy a la estación.,Viajes
"""
    Languages.GERMAN.code -> """word,meaning,sentence,deck
Hallo,hello / سلام,"Hallo, wie geht es dir?",Grundlagen
danke,thank you / مرسی,Vielen Dank!,Grundlagen
der Bahnhof,train station / ایستگاه قطار,Ich gehe zum Bahnhof.,Reisen
"""
    Languages.FRENCH.code -> """word,meaning,sentence,deck
bonjour,hello / سلام,"Bonjour, comment ça va ?",Basics
merci,thank you / مرسی,Merci beaucoup !,Basics
la gare,train station / ایستگاه قطار,Je vais à la gare.,Voyage
"""
    Languages.ENGLISH.code -> """word,meaning,sentence,deck
hello,سلام,"Hello, how are you?",Basics
thank you,متشکرم,Thank you very much!,Basics
the station,ایستگاه,I am going to the station.,Travel
"""
    else -> "word,meaning,sentence,deck\n"
}
