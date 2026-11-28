package com.ziaee.zabankhan.speech.tinyvoca

/** French tiny-voca frontend. Keep this inventory in the checkpoint's append-only order. */
object TinyVocaFrontend {
    const val PAD = "<pad>"; const val BOS = "<bos>"; const val EOS = "<eos>"; const val SP = "<sp>"; const val UNK = "<unk>"
    val punctuation = listOf(",", ".", "?", "!", ";", ":", "\"", "'", "(", ")", "—", "…")
    val consonants = listOf("p", "b", "t", "d", "k", "ɡ", "f", "v", "s", "z", "ʃ", "ʒ", "m", "n", "ɲ", "ŋ", "l", "ʁ", "j", "w")
    val vowels = listOf("i", "e", "ɛ", "a", "ɔ", "o", "u", "y", "ø", "œ", "ə", "ɑ̃", "ɔ̃", "ɛ̃", "œ̃")
    val symbols = listOf(PAD, BOS, EOS, SP, UNK) + punctuation + consonants + vowels
    private val ids = symbols.withIndex().associate { it.value to it.index }
    private val phones = (consonants + vowels).toSet()
    private val vowelSet = vowels.toSet()
    private val abbreviations = setOf("m", "mm", "mme", "mmes", "mlle", "mlles", "dr", "pr", "me", "st", "ste", "etc", "cf", "env", "av", "bd")
    private val fallback = mapOf(
        "aː" to listOf("a"), "ɑː" to listOf("a"), "ɑ" to listOf("a"), "ɒ" to listOf("ɔ"), "ɔː" to listOf("ɔ"), "oː" to listOf("o"), "iː" to listOf("i"), "yː" to listOf("y"),
        "uː" to listOf("u"), "ɛː" to listOf("ɛ"), "eː" to listOf("e"), "øː" to listOf("ø"), "ɪ" to listOf("i"), "ɪː" to listOf("i"), "ʊ" to listOf("u"), "ʌ" to listOf("œ"),
        "ɐ" to listOf("a"), "ɜː" to listOf("œ"), "ɜ" to listOf("œ"), "æ" to listOf("a"), "ɚ" to listOf("œ", "ʁ"), "əl" to listOf("ə", "l"), "ɥ" to listOf("y"),
        "eɪ" to listOf("e"), "aɪ" to listOf("a", "j"), "aɪə" to listOf("a", "j", "œ"), "ɔɪ" to listOf("ɔ", "j"), "aʊ" to listOf("a", "u"), "əʊ" to listOf("o"),
        "oʊ" to listOf("o"), "iə" to listOf("i", "œ"), "eə" to listOf("ɛ"), "ʊə" to listOf("u", "œ"), "ɪə" to listOf("i", "œ"),
        "θ" to listOf("s"), "ð" to listOf("z"), "ɹ" to listOf("ʁ"), "r" to listOf("ʁ"), "h" to emptyList(), "ʔ" to emptyList(), "x" to listOf("ʁ"),
        "tʃ" to listOf("t", "ʃ"), "dʒ" to listOf("d", "ʒ"), "ts" to listOf("t", "s"), "dz" to listOf("d", "z"), "ɾ" to listOf("t"), "ʎ" to listOf("l", "j"),
        "n̩" to listOf("ə", "n"), "l̩" to listOf("ə", "l"), "m̩" to listOf("ə", "m"))
    private val quoteMap = mapOf('‘' to '\'', '’' to '\'', '‚' to '\'', '‛' to '\'', '`' to '\'', '´' to '\'', '“' to '"', '”' to '"', '„' to '"', '‟' to '"', '«' to '"', '»' to '"', '–' to '—', '―' to '—', '[' to '(', '{' to '(', ']' to ')', '}' to ')', '\u00a0' to ' ', '\u202f' to ' ', '\u2007' to ' ')
    data class Phones(val symbols: List<String>, val ids: IntArray, val stress: IntArray, val unknown: List<String>)
    class NothingToPronounce : IllegalArgumentException("the text has nothing to pronounce")

    fun normalizeText(input: String): String {
        var text = buildString { input.forEach { append(quoteMap[it] ?: it) } }
        val titles = listOf("MM." to "Messieurs", "M." to "Monsieur", "Mmes" to "Mesdames", "Mme" to "Madame", "Mlles" to "Mesdemoiselles", "Mlle" to "Mademoiselle", "Dr" to "Docteur")
        titles.forEach { (from, to) -> text = replaceWordTitle(text, from, to) }
        text = replaceProf(text)
        val dots = StringBuilder(); var i = 0
        while (i < text.length) { if (text[i] == '.') { var j = i; while (j < text.length && text[j] == '.') j++; dots.append(if (j - i >= 3) "…" else ".".repeat(j-i)); i = j } else dots.append(text[i++]) }
        text = dots.toString()
        val normalized=StringBuilder(); var p=0
        while(p<text.length) { if(text[p]=='-' && p+1<text.length && text[p+1]=='-') { while(p<text.length&&text[p]=='-')p++; normalized.append('—') } else if(text[p].isWhitespace() && p+2<text.length && text[p+1]=='-' && text[p+2].isWhitespace()) { normalized.append('—'); p+=3 } else normalized.append(text[p++]) }
        return normalized.toString().split(Regex("\\s+")).filter(String::isNotEmpty).joinToString(" ")
    }
    private fun replaceWordTitle(s: String, from: String, to: String): String {
        val out = StringBuilder(); var i = 0
        while (i < s.length) {
            val end = i + from.length
            if (end <= s.length && s.substring(i,end).equals(from,true) && (i == 0 || !s[i-1].isLetter()) && (end == s.length || !s[end].isLetter()) && (from.endsWith('.') || end == s.length || s[end].isWhitespace() || s[end] == '.')) {
                out.append(to); i = end; if (!from.endsWith('.') && i < s.length && s[i] == '.') i++
            } else out.append(s[i++])
        }
        return out.toString()
    }
    private fun replaceProf(s: String): String {
        val out=StringBuilder(); var i=0
        while(i<s.length) { if ((i==0 || !s[i-1].isLetter()) && s.startsWith("Pr",i,true)) { var j=i+2; if(j<s.length && s[j]=='.') j++; if(j<s.length && s[j].isWhitespace()) { var k=j; while(k<s.length && s[k].isWhitespace()) k++; if(k<s.length && (s[k].isUpperCase() || s[k] in "ÉÈÊË")) { out.append("Professeur"); i=j; continue } } }; out.append(s[i++]) }
        return out.toString()
    }
    fun chunks(text: String): List<Pair<Boolean,String>> {
        val out=mutableListOf<Pair<Boolean,String>>(); var start=0
        for(i in text.indices) { val c=text[i]; if(c.toString() !in punctuation) continue
            val prev=text.getOrNull(i-1) ?: '\u0000'; val next=text.getOrNull(i+1) ?: '\u0000'
            if(c=='\'' && prev.isLetterOrDigit() && next.isLetterOrDigit()) continue
            if(c in ".,:" && prev.isDigit() && next.isDigit()) continue
            if(c=='.') { var j=i-1; while(j>=0 && text[j].isLetter()) j--; val word=text.substring(j+1,i); if(word.lowercase() in abbreviations || (prev.isLetter() && next.isLetter()) || (prev.isUpperCase() && (j<0 || text[j].isWhitespace()) && next.isWhitespace())) continue }
            val part=text.substring(start,i).trim(); if(part.isNotEmpty()) out += false to part
            out += true to c.toString(); start=i+1
        }
        text.substring(start).trim().takeIf(String::isNotEmpty)?.let { out += false to it }; return out
    }
    fun parseEspeak(output: String): List<List<Pair<String,Int>>> {
        val noTags=output.replace(Regex("\\((?:_?[a-z0-9]_?){2,3}(?:-(?:_?[a-z0-9]_?)+)*\\)"), "")
        return noTags.trim().split(Regex("\\s+")).filter(String::isNotEmpty).mapNotNull { word ->
            val units=word.split('_').mapNotNull { raw -> var stress=0; var unit=raw
                if('ˈ' in unit) stress=1 else if('ˌ' in unit) stress=2
                unit=unit.replace("ˈ", "").replace("ˌ", "").filter { it.category != CharCategory.FORMAT && it !in "()" }.replace("-", "")
                unit.takeIf(String::isNotEmpty)?.let { it to stress }
            }; if (units.isNotEmpty()) units else null
        }
    }
    private fun canonical(phone: String): List<String>? {
        if(phone in phones) return listOf(phone); fallback[phone]?.let { return it }
        val stripped=phone.filterNot { it in '\u0300'..'\u036f' }
        for(candidate in listOf(stripped, stripped.replace("ː", ""), stripped + "ː")) if(candidate!=phone) { if(candidate in phones) return listOf(candidate); fallback[candidate]?.let { return it } }
        return null
    }
    fun tokenize(pieces: List<Pair<Boolean, List<List<Pair<String, Int>>>>>): Phones {
        val out=mutableListOf(BOS); val stress=mutableListOf(0); val unknown=mutableListOf<String>()
        pieces.forEach { (punct, words) -> if(punct) { val mark=words.flatten().firstOrNull()?.first; if(mark!=null && out.last()!=mark) { out+=mark; stress+=0 } }
            else words.forEach { word -> if(out.last() in phones || out.last()==UNK) { out+=SP; stress+=0 }; word.forEach { (phone,level) -> val mapped=canonical(phone) ?: run { unknown+=phone; listOf(UNK) }; val carrier=mapped.indexOfFirst { it in vowelSet }.let { if(it<0) 0 else it }; mapped.forEachIndexed { index,item -> out+=item; stress+=if(index==carrier) level else 0 } } }
        }
        out+=EOS; stress+=0
        if(out.none { it in phones || it==UNK }) throw NothingToPronounce()
        return Phones(out, IntArray(out.size) { ids.getValue(out[it]) }, stress.toIntArray(), unknown)
    }
    suspend fun phonemize(text: String, espeak: suspend (String)->String): Phones {
        require(text.isNotBlank()); val pieces=chunks(normalizeText(text)).map { (punct,piece)-> if(punct) true to listOf(listOf(piece to 0)) else false to parseEspeak(espeak(piece)) }
        return tokenize(pieces)
    }
    fun sentences(text: String): List<String> {
        val normalized=buildString { var space=false; text.forEach { c -> if(c.isWhitespace() || c=='\uFEFF') { if(!space)append(' '); space=true } else { append(c); space=false } } }.trim(); if(normalized.isEmpty()) return emptyList()
        val out=mutableListOf<String>(); var start=0
        for(i in normalized.indices) if(normalized[i] in ".!?…") {
            var j=i+1; while(j<normalized.length && normalized[j] in "\"'”’)]»") j++
            if(j<normalized.length && normalized[j].isWhitespace()) { val current=normalized.substring(start,j).trim(); val ending=current.substringAfterLast(' ').removeSuffix(".").lowercase(); val initial=current.lastOrNull()?.isUpperCase()==true && current.length>=2 && current[current.length-2]=='.'; val abbrev=ending in abbreviations || initial; if(!abbrev) { out+=current; while(j<normalized.length&&normalized[j].isWhitespace())j++; start=j } }
        }
        normalized.substring(start).trim().takeIf(String::isNotEmpty)?.let(out::add)
        return out.filter { it.any(Char::isLetterOrDigit) }
    }
    fun finished(text:String):String { val body=text.trimEnd(); if(body.isEmpty())return text; val last=body.substringAfterLast(' '); val meaningful=last.any(Char::isLetterOrDigit); val tail=last.trimEnd('"','\'','”','’',')',']','»'); val marked=if(meaningful) tail.lastOrNull() in listOf('.','!','?', '…',',',';',':') else last.any { it in ".!?…" } || last in listOf(",",";",":"); return if(marked) text else "$body." }
    suspend fun fit(sentence:String, phonemize:suspend(String)->Phones, maxTokens:Int=512):List<Phones> {
        val result=try { phonemize(sentence) } catch (_:NothingToPronounce) { return emptyList() }
        if(result.ids.size<=maxTokens-12) return listOf(result)
        val clauses=Regex("(?<=[,;:—])\\s+").split(sentence)
        val parts=if(clauses.size>1) clauses else { val words=sentence.split(' '); if(words.size<2) emptyList() else { val half=(words.size+1)/2; listOf(words.take(half).joinToString(" "),words.drop(half).joinToString(" ")) } }
        require(parts.isNotEmpty()) { "one word is too long to speak: ${sentence.take(40)}" }
        return parts.flatMap { fit(it,phonemize,maxTokens) }
    }
    fun limitPeak(samples:FloatArray, peak:Float=.99f):FloatArray { val loudest=samples.maxOfOrNull { kotlin.math.abs(it) } ?: 0f; if(loudest>peak) { val scale=peak/loudest; samples.indices.forEach { samples[it]*=scale } }; return samples }
}
