package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.resources.Res
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

@Serializable
internal data class LessonTextCorrection(val before: String, val after: String, val examples: List<String>? = null)

@Serializable
internal data class LessonEditorialCorrection(
    val tips: List<LessonTextCorrection> = emptyList(),
    val takeaway: LessonTextCorrection? = null,
    val sampleAnswer: LessonTextCorrection? = null,
) {
    fun applyTo(lesson: DialoguePreviewLesson): DialoguePreviewLesson {
        val replacements = mutableMapOf<String, String>()
        fun rememberNote(before: String, after: String) {
            replacements[lessonNoteMarkdown(before)] = lessonNoteMarkdown(after)
            replacements[before] = lessonNoteMarkdown(after)
        }
        val revisedTips = lesson.grammarTips.map { tip ->
            val edit = tips.firstOrNull { it.before == tip.tipFa } ?: return@map tip
            rememberNote(tip.tipFa, edit.after)
            edit.examples?.let { revised ->
                require(revised.size == tip.examplesFr.size)
                tip.examplesFr.zip(revised).forEach { (before, after) ->
                    if (before != after) replacements["- $before"] = "- $after"
                }
            }
            tip.copy(tipFa = edit.after, examplesFr = edit.examples ?: tip.examplesFr)
        }
        val revisedTakeaway = takeaway?.takeIf { it.before == lesson.usageNoteFa }?.let {
            rememberNote(it.before, it.after)
            it.after
        } ?: lesson.usageNoteFa
        val revisedStudy = lesson.study?.let { study ->
            val edit = sampleAnswer?.takeIf { it.before == study.production.sampleAnswer }
            if (edit == null) study else study.copy(production = study.production.copy(sampleAnswer = edit.after))
        }
        return lesson.copy(grammarTips = revisedTips, usageNoteFa = revisedTakeaway,
            study = revisedStudy, correctedBlocks = replacements)
    }
}

internal object LessonEditorialCorrections {
    private val lock = Mutex()
    private var corrections: Map<String, LessonEditorialCorrection>? = null

    suspend fun applyTo(bundle: DialoguePreviewBundle): DialoguePreviewBundle {
        val edits = lock.withLock {
            corrections ?: strictJson.decodeFromString<Map<String, LessonEditorialCorrection>>(
                Res.readBytes("files/learning/editorial-corrections.json").decodeToString(),
            ).also { corrections = it }
        }
        return bundle.copy(lessons = bundle.lessons.map { edits[it.id]?.applyTo(it) ?: it })
    }
}
