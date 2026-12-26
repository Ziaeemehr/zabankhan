package com.ziaee.zabankhan.lang

// shortcut: fixed title list, not per-language; move into LanguageSpec if another language needs its own.
private val TITLE_ABBREVIATIONS = setOf("mr", "mrs", "ms", "dr", "prof", "sr", "jr", "st", "mt", "mme", "mlle")
private val germanAbbreviation = Regex(
    """(?<!\p{L})(?:hr|fr|dr|prof|bzw|usw|vgl|ca|nr|str|geb|sog|z\.\s*[bt]|u\.\s*a|d\.\s*h|i\.\s*d\.\s*r)\.""",
    RegexOption.IGNORE_CASE,
)
private val germanMonths = setOf(
    "januar", "jänner", "februar", "märz", "april", "mai", "juni", "juli", "august",
    "september", "oktober", "november", "dezember",
)

private val germanOrdinal = Regex("""(?<!\p{L})(?:am|im|der|die|das|den|dem|des|zum|zur|vom|beim)\s+\d{1,2}\.""", RegexOption.IGNORE_CASE)

internal fun germanPeriodContinues(text: String, dot: Int, nextText: String, nextStart: Int): Boolean {
    val before = text.substring(maxOf(0, dot - 12), dot + 1)
    val after = nextText.substring(nextStart, minOf(nextText.length, nextStart + 12))
    val month = after.takeWhile(Char::isLetter).lowercase()
    val day = before.dropLast(1).takeLastWhile(Char::isDigit).toIntOrNull()
    if (day != null && day in 1..31 && month in germanMonths) return true
    if (day != null && germanOrdinal.findAll(before).any { it.range.last == before.lastIndex }) return true
    return germanAbbreviation.findAll("$before $after").any { before.lastIndex in it.range }
}

internal fun languagePeriodContinues(
    text: String, dot: Int, nextText: String, nextStart: Int, lang: LanguageSpec,
): Boolean {
    if (lang.code == Languages.GERMAN.code) return germanPeriodContinues(text, dot, nextText, nextStart)
    val abbreviation = lang.sentenceAbbreviations ?: return false
    val before = text.substring(maxOf(0, dot - 12), dot + 1)
    val after = nextText.substring(nextStart, minOf(nextText.length, nextStart + 12))
    return abbreviation.findAll("$before $after").any { before.lastIndex in it.range }
}

private fun endsWithTitle(text: String, dot: Int): Boolean {
    var s = dot
    while (s > 0 && text[s - 1].isLetter()) s--
    return dot - s in 1..5 && (s == 0 || !text[s - 1].isLetterOrDigit()) &&
        text.substring(s, dot).lowercase() in TITLE_ABBREVIATIONS
}

/** Nonempty trimmed sentence ranges into the original text. */
fun splitSentences(text: String, lang: LanguageSpec): List<IntRange> = buildList {
    var start = 0
    fun emit(end: Int) {
        var first = start
        var last = end
        while (first < last && text[first].isWhitespace()) first++
        while (last > first && text[last - 1].isWhitespace()) last--
        if (first < last) add(first until last)
        start = end
    }
    var index = 0
    while (index < text.length) {
        if (text[index] == '\n' || text[index] == '\r') {
            var next = index + 1
            while (next < text.length && text[next].isWhitespace()) next++
            val breaks = text.substring(index, next).count { it == '\n' }
            if (breaks >= 2) { emit(index); start = next; index = next; continue }
        }
        if (text[index] in ".!?…؟۔") {
            var end = index + 1
            while (end < text.length && text[end] in ".!?…؟۔\"'»”’)]}") end++
            var next = end
            while (next < text.length && text[next].isWhitespace()) next++
            val nextChar = text.getOrNull(next)
            val canStart = nextChar == null || nextChar.isUpperCase() || nextChar.isDigit() ||
                nextChar in "\"'«“‘([{" || (lang.script == Script.ARABIC && nextChar.isLetter())
            val hasOpener = nextChar != null && nextChar in lang.sentenceOpeners
            if (next == text.length || hasOpener || (next > end && canStart)) {
                val continues = !hasOpener && next < text.length && text[index] == '.' && end == index + 1 &&
                    (languagePeriodContinues(text, index, text, next, lang) ||
                        (lang.code != Languages.GERMAN.code && endsWithTitle(text, index)))
                if (continues) { index++; continue }
                emit(end); start = next; index = next; continue
            }
        }
        index++
    }
    emit(text.length)
}
