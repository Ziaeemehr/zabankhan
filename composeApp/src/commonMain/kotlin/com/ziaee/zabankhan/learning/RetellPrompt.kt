package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.lang.Languages

private fun lessonContext(lesson: DialoguePreviewLesson): String {
    val language = Languages.byCode(lesson.targetLanguage)?.englishName ?: lesson.targetLanguage
    val text = lesson.study?.readingText ?: lesson.turns.joinToString("\n") { "${it.speaker}: ${it.french}" }
    return """The lesson is "${lesson.titleFr}".
Learner level: ${lesson.level}. Target language: $language.
Lesson text:
$text"""
}

private const val TRANSCRIPT_NOTE = "The retelling may come from speech recognition: ignore punctuation and capital letters, " +
    "and when a word looks misheard, say so instead of counting it as a mistake."

/** The lesson for the assistant inside the app, which already has the correction rules and the learner's retelling. */
internal fun retellContext(lesson: DialoguePreviewLesson): String =
    "The learner is retelling a lesson from memory. ${lessonContext(lesson)}\n\n" +
        "$TRANSCRIPT_NOTE Also say whether the main idea and one detail of the lesson are there. Keep everything appropriate for level ${lesson.level}."

/** The message for a chat app: with a [retelling] it asks for corrections, without one it asks the tutor to start the exercise. */
internal fun retellPrompt(lesson: DialoguePreviewLesson, meaningLocale: String, retelling: String = ""): String {
    val language = Languages.byCode(lesson.targetLanguage)?.englishName ?: lesson.targetLanguage
    val explanations = if (meaningLocale.startsWith("fa")) "Persian" else "English"
    val reply = "corrections to grammar and vocabulary, a corrected version, 1-2 practical tips, then a follow-up question. " +
        "Keep everything appropriate for level ${lesson.level}. Give explanations in $explanations."
    val task = if (retelling.isBlank()) {
        "Ask the learner to retell the lesson: include its main idea, one detail, and rephrase it in their own words. " +
            "The learner will answer by voice or text in $language. Reply with $reply"
    } else {
        "My retelling of the lesson, in my own words and from memory:\n${retelling.trim()}\n\n$TRANSCRIPT_NOTE Reply with $reply"
    }
    return "You are a supportive language tutor. ${lessonContext(lesson)}\n\n$task"
}
