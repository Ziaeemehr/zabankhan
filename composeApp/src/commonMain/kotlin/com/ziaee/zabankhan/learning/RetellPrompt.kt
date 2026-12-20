package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.lang.Languages

internal fun retellPrompt(lesson: DialoguePreviewLesson, meaningLocale: String): String {
    val language = Languages.byCode(lesson.targetLanguage)?.englishName ?: lesson.targetLanguage
    val text = lesson.study?.readingText ?: lesson.turns.joinToString("\n") { "${it.speaker}: ${it.french}" }
    val explanations = if (meaningLocale.startsWith("fa")) "Persian" else "English"
    return """You are a supportive language tutor. The lesson is "${lesson.titleFr}".
Learner level: ${lesson.level}. Target language: $language.
Lesson text:
$text

Ask the learner to retell the lesson: include its main idea, one detail, and rephrase it in their own words. The learner will answer by voice or text in $language. Reply with corrections to grammar and vocabulary, a corrected version, 1-2 practical tips, then a follow-up question. Keep everything appropriate for level ${lesson.level}. Give explanations in $explanations."""
}
