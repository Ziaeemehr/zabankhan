package com.ziaee.zabankhan.speech

/** Newer iOS versions start the transcription again after a pause; this keeps what was said before it. */
internal class UtteranceJoiner {
    private var done = ""
    private var current = ""
    val text get() = listOf(done, current).filter { it.isNotEmpty() }.joinToString(" ")

    /** [ended]: the recognizer closed this utterance, so the next result may start from nothing. */
    fun add(result: String, ended: Boolean) {
        val new = result.trim()
        if (new.isEmpty()) return
        val restarted = words(new) * 2 < words(current)
        if (restarted) { done = text; current = "" }
        when {
            // Older versions repeat everything said so far.
            letters(new).startsWith(letters(done)) -> { done = ""; current = new }
            // The final result can repeat the last utterance.
            current.isEmpty() && letters(done).endsWith(letters(new)) -> Unit
            else -> current = new
        }
        if (ended) { done = text; current = "" }
    }

    private fun words(text: String) = text.split(' ').count { it.isNotEmpty() }
    private fun letters(text: String) = text.lowercase().filter { it.isLetterOrDigit() }
}
