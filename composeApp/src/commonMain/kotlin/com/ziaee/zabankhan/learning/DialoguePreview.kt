package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.data.TextDocument
import com.ziaee.zabankhan.grammar.grammarIsRtlText
import com.ziaee.zabankhan.grammar.isolateGrammarText
import com.ziaee.zabankhan.ui.READ_MARK_FINISHED
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.ui.reader.BlockType
import com.ziaee.zabankhan.ui.reader.LESSON_TURN_SEPARATOR
import com.ziaee.zabankhan.ui.reader.LessonSection
import com.ziaee.zabankhan.ui.reader.Paragraph
import com.ziaee.zabankhan.ui.reader.READER_LESSON_COVER_PREFIX
import com.ziaee.zabankhan.ui.reader.READER_LESSON_IMAGE_PREFIX
import com.ziaee.zabankhan.ui.readingFraction
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json

internal val learningLevels = listOf("A1", "A2", "B1", "B2", "C1", "C2")

/** Lesson meanings are Persian-only for now; the *I18n maps hold other locales (e.g. "en") once that content exists. */
internal const val LESSON_MEANING_LOCALE = "fa"

internal fun meaningText(faValue: String, translations: Map<String, String>, locale: String): String =
    if (locale == "fa") faValue else translations[locale] ?: faValue

private val meaningLocale = Regex("[a-z]{2,3}(?:-[a-z0-9]{2,8})*")

internal fun validMeaningTranslations(translations: Map<String, String>): Boolean =
    translations.all { (locale, text) -> locale != "fa" && meaningLocale.matches(locale) && text.isNotBlank() }

private const val LATIN_LETTERS = "A-Za-zÀ-ÖØ-öø-ɏḀ-ỿ"
private const val RUN_SPACES = " \u00A0\u202F"
private val latinRun = Regex("(?:[0-9]+[$RUN_SPACES]*)?[$LATIN_LETTERS]" +
    "[$LATIN_LETTERS\u0300-\u036F0-9$RUN_SPACES’'?!.,;:\\-\u2011]*")

internal fun isolateLtrRuns(text: String): String {
    if (text.any { it in '\u2066'..'\u2069' }) return text
    val firstStrong = text.firstOrNull { it.isLetter() || it in "\u061C\u200E\u200F" } ?: return text
    if (firstStrong !in '\u0600'..'\u06FF' && firstStrong !in '\u0750'..'\u077F' &&
        firstStrong !in '\u0870'..'\u08FF' && firstStrong !in '\uFB50'..'\uFDFF' &&
        firstStrong !in '\uFE70'..'\uFEFC'
    ) return text

    return latinRun.replace(text) { match ->
        val run = match.value.trimEnd { it in RUN_SPACES }
        "\u2066$run\u2069" + match.value.substring(run.length)
    }
}

@Serializable
internal data class DialoguePreviewBundle(val units: List<DialoguePreviewUnit>, val lessons: List<DialoguePreviewLesson>) {
    init {
        require(lessons.map { it.id }.toSet().size == lessons.size)
        require(units.map { it.id }.toSet().size == units.size)
        val levelByUnit = units.associate { it.id to it.level }
        require(lessons.all { levelByUnit[it.unitId] == it.level })
        require(lessons.map { it.unitId to it.order }.toSet().size == lessons.size)
        require(units.all { unit -> lessons.any { it.unitId == unit.id } })
        require(lessons.map { it.questions.map(DialogueQuestion::id) }.flatten().let { ids -> ids.size == ids.toSet().size })
        val allUnitQuestions = units.flatMap { it.reviewQuestions + it.assessmentQuestions + it.midcourseQuestions }
        val allQuestions = allUnitQuestions + lessons.flatMap { it.questions }
        require(allQuestions.map(DialogueQuestion::id).toSet().size == allQuestions.size)
        units.forEach { unit ->
            val scoped = lessons.filter { it.unitId == unit.id }
            val questions = unit.reviewQuestions + unit.assessmentQuestions + unit.midcourseQuestions + scoped.flatMap { it.questions }
            require(scoped.map { it.targetLanguage }.toSet().size <= 1)
            require(questions.all { question ->
                val exercise = question.exercise
                exercise == null || scoped.all { it.targetLanguage == exercise.targetLanguage } &&
                    (scoped.firstOrNull()?.targetLanguage == exercise.targetLanguage)
            })
        }
        val lessonById = lessons.associateBy { it.id }
        val unitById = units.associateBy { it.id }
        fun isEarlier(a: DialoguePreviewLesson, b: DialoguePreviewLesson): Boolean {
            val levelOrder = learningLevels.indexOf(a.level).compareTo(learningLevels.indexOf(b.level))
            if (levelOrder != 0) return levelOrder < 0
            val unitOrder = (unitById[a.unitId]?.order ?: Int.MAX_VALUE).compareTo(unitById[b.unitId]?.order ?: Int.MAX_VALUE)
            return if (unitOrder != 0) unitOrder < 0 else a.order < b.order
        }
        lessons.forEach { lesson ->
            lesson.study?.listening?.turnIds?.forEach { turnId ->
                require(lesson.turns.any { it.id == turnId })
            }
            lesson.study?.reviewOf?.forEach { reference ->
                val earlier = lessonById[reference]
                require(earlier != null && earlier.targetLanguage == lesson.targetLanguage &&
                    isEarlier(earlier, lesson))
            }
        }
    }

    fun unitsFor(language: String, level: String) = forLanguage(language).map { it.unitId }.toSet().let { used ->
        units.filter { it.level == level && it.id in used }.sortedBy { it.order }
    }

    fun lessonsIn(language: String, unitId: String) = forLanguage(language).filter { it.unitId == unitId }.sortedBy { it.order }

    fun forLanguage(language: String) = lessons.filter { it.targetLanguage == language }

}

@Serializable
internal data class LearningStudy(
    val canDoFr: List<String>,
    val goals: List<String>,
    val reviewOf: List<String> = emptyList(),
    val readingText: String? = null,
    val production: LearningProductionTask,
    val listening: LearningListeningTask,
    val speaking: LearningProductionTask? = null,
) {
    init {
        require(canDoFr.isNotEmpty() && canDoFr.all(String::isNotBlank))
        require(goals.isNotEmpty() && goals.all(String::isNotBlank))
        require(reviewOf.all(String::isNotBlank))
        require(readingText == null || readingText.isNotBlank())
    }
}

@Serializable
internal data class LearningProductionTask(
    val promptFr: String,
    val promptFa: String,
    val sampleAnswer: String,
    val checklistFr: List<String>,
    val hintFa: String? = null,
) {
    init {
        require(promptFr.isNotBlank() && promptFa.isNotBlank() && sampleAnswer.isNotBlank())
        require(hintFa == null || hintFa.isNotBlank())
        require(checklistFr.size in 2..4 && checklistFr.all(String::isNotBlank))
    }
}

@Serializable
internal data class LearningListeningTask(
    val turnIds: List<String>,
    val promptFr: String,
    val options: Map<String, String>,
    val correctOptionId: String,
) {
    init {
        require(turnIds.isNotEmpty() && turnIds.all(String::isNotBlank) && turnIds.toSet().size == turnIds.size)
        require(promptFr.isNotBlank() && options.size >= 2 && options.keys.all(String::isNotBlank))
        require(options.values.all(String::isNotBlank) && options.values.toSet().size == options.size)
        require(correctOptionId in options)
    }
}

internal val strictJson = Json {
    ignoreUnknownKeys = false
    isLenient = false
}

/** `files/learning/index.json`: every unit with the file (relative to `files/learning/`) holding its lessons. */
@Serializable
internal data class DialoguePreviewIndex(val units: List<DialoguePreviewUnit>) {
    companion object {
        fun fromJson(text: String): DialoguePreviewIndex = strictJson.decodeFromString(text)
    }
}

@Serializable
internal data class DialogueUnitFile(val lessons: List<DialoguePreviewLesson>) {
    companion object {
        fun fromJson(text: String): DialogueUnitFile = strictJson.decodeFromString(text)
    }
}

/** Reads the index, then only the unit files accepted by [include]; [read] gets paths relative to `files/learning/`. */
internal suspend fun loadDialogueBundle(
    read: suspend (String) -> String,
    include: (DialoguePreviewUnit) -> Boolean = { true },
): DialoguePreviewBundle {
    val units = DialoguePreviewIndex.fromJson(read("index.json")).units.filter(include)
    return DialoguePreviewBundle(units, units.flatMap { DialogueUnitFile.fromJson(read(it.file)).lessons })
}

internal suspend fun loadDialogueBundle(language: String, level: String? = null): DialoguePreviewBundle {
    val supplements = strictJson.decodeFromString<Map<String, List<VocabularyPair>>>(
        Res.readBytes("files/learning/vocabulary-supplements.json").decodeToString()
    )
    if (level != null) readInstalledLearningPack(language, level)?.let {
        return LessonEditorialCorrections.applyTo(it.withVocabularySupplements(supplements))
    }

    val bundled = loadDialogueBundle(
        { Res.readBytes("files/learning/$it").decodeToString() },
        { level == null || it.level == level },
    )
    val lessons = bundled.forLanguage(language)
    val replacements = if (level == null) {
        learningLevels.mapNotNull { packLevel ->
            readInstalledLearningPack(language, packLevel)?.let { packLevel to it }
        }.toMap()
    } else emptyMap()
    val keptLessons = lessons.filterNot { it.level in replacements }
    val keptUnits = keptLessons.map { it.unitId }.toSet()
    return LessonEditorialCorrections.applyTo(DialoguePreviewBundle(
        bundled.units.filter { it.id in keptUnits } + replacements.values.flatMap { it.units },
        keptLessons + replacements.values.flatMap { it.lessons },
    ).withVocabularySupplements(supplements))
}

internal fun DialoguePreviewBundle.withVocabularySupplements(
    supplements: Map<String, List<VocabularyPair>>,
): DialoguePreviewBundle = copy(lessons = lessons.map { lesson ->
    val additions = supplements[lesson.id].orEmpty().filter { pair ->
        lesson.turns.any { it.french.contains(pair.french, ignoreCase = true) }
    }
    if (additions.isEmpty()) lesson
    else lesson.copy(vocabulary = (lesson.vocabulary + additions).distinctBy { it.french.lowercase() })
})

internal fun chooseDialogueBundle(installed: DialoguePreviewBundle?, bundled: DialoguePreviewBundle) = installed ?: bundled

@Serializable
internal data class DialoguePreviewUnit(
    val id: String,
    val level: String,
    val titleFr: String,
    val titleFa: String,
    val order: Int,
    val file: String,
    val cover: String? = null,
    val titleI18n: Map<String, String> = emptyMap(),
    val reviewQuestions: List<DialogueQuestion> = emptyList(),
    val assessmentQuestions: List<DialogueQuestion> = emptyList(),
    val midcourseQuestions: List<DialogueQuestion> = emptyList(),
) {
    init {
        require(level in learningLevels && order > 0)
        require(id.isNotBlank() && titleFr.isNotBlank() && titleFa.isNotBlank() && file.isNotBlank())
        require(cover == null || cover.isNotBlank())
        require(validMeaningTranslations(titleI18n))
        (reviewQuestions + assessmentQuestions + midcourseQuestions).forEach { question ->
            val exercise = requireNotNull(question.exercise) { "Unit questions must use reading exercises" }
            require(exercise.level == level)
        }
    }
}

@Serializable
internal data class DialoguePreviewLesson(
    val id: String,
    val targetLanguage: String,
    val titleFr: String,
    val objectiveFr: String,
    val turns: List<DialogueTurn>,
    val vocabulary: List<VocabularyPair>,
    val usageNoteFa: String,
    val questions: List<DialogueQuestion>,
    val generation: String,
    val status: String,
    val unitId: String,
    val order: Int,
    val level: String = "A1",
    val cover: String? = null,
    val grammarNoteId: String? = null,
    val grammarNoteIds: List<String> = emptyList(),
    val grammarTips: List<GrammarTip> = emptyList(),
    val usageNoteI18n: Map<String, String> = emptyMap(),
    /** Optional topics (e.g. "restaurant") that steer the end-of-lesson resource suggestions. */
    val resourceTags: List<String> = emptyList(),
    val study: LearningStudy? = null,
    val practiceMode: String? = null,
    val exerciseSpecs: List<LessonExerciseSpec> = emptyList(),
    @Transient val correctedBlocks: Map<String, String> = emptyMap(),
) {
    init {
        require(level in learningLevels && order > 0 && unitId.isNotBlank())
        require(id.isNotBlank() && targetLanguage.isNotBlank())
        require(titleFr.isNotBlank() && objectiveFr.isNotBlank())
        require(turns.size in 6..10 && turns.map { it.id }.toSet().size == turns.size)
        require(turns.all { it.speaker.isNotBlank() && it.french.isNotBlank() && it.persian.isNotBlank() })
        require(vocabulary.size >= 4 && vocabulary.all { it.french.isNotBlank() && it.persian.isNotBlank() })
        require(usageNoteFa.isNotBlank() && questions.size >= 2)
        require(validMeaningTranslations(usageNoteI18n))
        questions.forEach { question ->
            val sentence = question.reorder?.sentence ?: question.choice.blankFilled()
            require(sentence == null || turns.any { sentence in it.french })
        }
        require(generation == "llm" && status == "draft")
        require(grammarTips.size <= MAX_GRAMMAR_TIPS && grammarNoteIds.all { it.isNotBlank() } && grammarNoteId?.isNotBlank() != false)
        require(practiceMode == null || practiceMode.isNotBlank())
        require(exerciseSpecs.map { it.id }.toSet().size == exerciseSpecs.size)
        require(exerciseSpecs.all { spec -> spec.sourceTurnIds.all { sourceId -> turns.any { it.id == sourceId } } })
    }

    /** Grammar notes linked from the lesson: the list, the legacy single id and every tip's note, without duplicates. */
    val linkedGrammarNotes get() = (grammarNoteIds + listOfNotNull(grammarNoteId) + grammarTips.mapNotNull { it.noteId }).distinct()

    /** Primary grammar topics for the end-of-lesson suggestions, falling back to legacy links. */
    val suggestedGrammarNotes get() = (grammarTips.mapNotNull { it.noteId }.distinct().ifEmpty { linkedGrammarNotes }).take(3)

    val externalKey get() = "learning:dialogue:$id"

    fun asMarkdown(locale: String = "fa"): String = buildString {
        cover?.let {
            appendLine("![](epubimg:$READER_LESSON_COVER_PREFIX$it)")
            appendLine()
        }
        appendLine("# $titleFr")
        appendLine()
        appendLine(LessonSection.OBJECTIVE.markdownHeading())
        appendLine()
        appendLine("*$objectiveFr*")
        appendLine()
        appendLine(LessonSection.DIALOGUE.markdownHeading())
        appendLine()
        turns.forEach { turn ->
            appendLine(turn.markdown())
            appendLine()
            turn.image?.let {
                appendLine("![](epubimg:$READER_LESSON_IMAGE_PREFIX$it)")
                appendLine()
            }
        }
        appendLine(LessonSection.VOCABULARY.markdownHeading())
        appendLine()
        vocabulary.forEach { appendLine(it.markdown()) }
        appendLine()
        if (grammarTips.isNotEmpty()) {
            appendLine(LessonSection.GRAMMAR.markdownHeading(locale))
            appendLine()
            grammarTips.forEach { tip ->
                val explanation = meaningText(tip.tipFa, tip.tipI18n, locale)
                appendLine(lessonNoteMarkdown(explanation))
                appendLine()
                tip.examplesFr.forEach { appendLine("- $it") }
                appendLine()
            }
        }
        appendLine(LessonSection.TAKEAWAY.markdownHeading(locale))
        appendLine()
        val takeaway = meaningText(usageNoteFa, usageNoteI18n, locale)
        appendLine(lessonNoteMarkdown(takeaway))
    }

    /** Add new vocabulary to a saved body without shifting its highlight offsets. */
    fun appendMissingVocabulary(body: String): String {
        val existing = body.lineSequence().toSet()
        val missing = vocabulary.map { it.markdown() }.filterNot { it in existing }
        if (missing.isEmpty()) return body
        return buildString {
            append(body)
            append("\n\n")
            appendLine(LessonSection.VOCABULARY.markdownHeading())
            appendLine()
            missing.forEach { appendLine(it) }
        }
    }

    fun linesByBlock(locale: String = "fa"): Map<String, DialogueLine> = buildMap {
        turns.forEach {
            put(it.markdown(), DialogueLine(it.french, isolateLtrRuns(meaningText(it.persian, it.persianI18n, locale))))
        }
        vocabulary.forEach {
            put(it.markdown(), DialogueLine(it.french, isolateLtrRuns(meaningText(it.persian, it.persianI18n, locale))))
        }
    }

    fun turnIdsByParagraph(paragraphs: List<Paragraph>): Map<Int, String> {
        val heading = paragraphs.indexOfFirst { it.block.lessonHeading == LessonSection.DIALOGUE }
        if (heading < 0) return emptyMap()
        val idsByLine = turns.groupBy({ it.markdown() }, { it.id })
            .mapValues { (_, ids) -> ArrayDeque(ids) }
        return buildMap {
            for (index in heading + 1 until paragraphs.size) {
                val part = paragraphs[index]
                if (part.block.type == BlockType.HEADER && part.block.headerLevel <= 2) break
                idsByLine[part.text]?.removeFirstOrNull()?.let { put(index, it) }
            }
        }
    }

    private fun DialogueTurn.markdown() = "**$speaker**$LESSON_TURN_SEPARATOR$french"

    private fun VocabularyPair.markdown() = "- **$french**"
}

@Serializable
internal data class LessonExerciseSpec(
    val id: String,
    val type: String,
    val prompt: String,
    val skill: String? = null,
    val sourceTurnIds: List<String> = emptyList(),
    val options: List<String> = emptyList(),
    val acceptedAnswers: List<String> = emptyList(),
    val feedback: String? = null,
    val reviewOf: List<String> = emptyList(),
) {
    init {
        require(id.isNotBlank() && type.isNotBlank() && prompt.isNotBlank())
        require(skill == null || skill.isNotBlank())
        require(sourceTurnIds.all(String::isNotBlank) && reviewOf.all(String::isNotBlank))
        require(options.all(String::isNotBlank) && acceptedAnswers.all(String::isNotBlank))
        require(feedback == null || feedback.isNotBlank())
    }
}

/** Set paragraph direction even when a Persian note starts with a Latin term. */
internal fun lessonNoteMarkdown(text: String): String =
    if (grammarIsRtlText(text)) "\u200F" + isolateGrammarText(text, rtl = true).text else text

internal const val MAX_GRAMMAR_TIPS = 3

/** A short grammar tip with French examples. [noteId] links an existing grammar note. */
@Serializable
internal data class GrammarTip(
    val noteId: String? = null,
    val tipFa: String,
    val examplesFr: List<String>,
    val tipI18n: Map<String, String> = emptyMap(),
) {
    init {
        require(noteId == null || noteId.isNotBlank())
        require(tipFa.isNotBlank() && examplesFr.isNotEmpty() && examplesFr.all { it.isNotBlank() })
        require(validMeaningTranslations(tipI18n))
    }
}

internal data class DialogueLine(val spokenText: String, val translation: String)

@Serializable
internal data class DialogueTurn(
    val id: String,
    val speaker: String,
    val french: String,
    val persian: String,
    val image: String? = null,
    val persianI18n: Map<String, String> = emptyMap(),
) {
    init {
        require(image == null || image.isNotBlank())
        require(validMeaningTranslations(persianI18n))
    }
}

internal fun DialoguePreviewLesson.spokenParagraphs(): List<String> = turns.map { it.french } + vocabulary.map { it.french }

@Serializable
internal data class VocabularyPair(
    val french: String,
    val persian: String,
    val persianI18n: Map<String, String> = emptyMap(),
) {
    init { require(validMeaningTranslations(persianI18n)) }
}

/** Marks the gap in a fill-in-the-blank stimulus (a choice exercise whose options complete the line). */
internal const val BLANK_MARK = "___"

/** The stimulus with the correct option put in the gap, or null when this is not a fill-in-the-blank. */
internal fun LearningReadingExercise?.blankFilled(): String? {
    if (this == null || BLANK_MARK !in stimulus) return null
    val answer = options.entries.first { evaluate(it.key)?.isCorrect == true }.value
    return stimulus.replace(BLANK_MARK, answer)
}

internal const val SKILL_COMPREHENSION = "comprehension"
internal const val SKILL_GRAMMAR = "grammar"

/** Exactly one of [exercise] (multiple choice or fill-in-the-blank) and [reorder] is set. */
@Serializable
internal data class DialogueQuestion(
    val id: String,
    val exercise: LearningReadingExercise? = null,
    val reorder: ReorderExercise? = null,
    val skill: String = SKILL_COMPREHENSION,
    /** Grammar note this question practises; only choice questions with [SKILL_GRAMMAR] may set it. */
    val noteId: String? = null,
) {
    init {
        require(id.isNotBlank() && (exercise == null) != (reorder == null) && id == (exercise?.id ?: reorder?.id))
        require(skill == SKILL_COMPREHENSION || skill == SKILL_GRAMMAR)
        require(noteId == null || noteId.isNotBlank() && skill == SKILL_GRAMMAR && exercise != null)
    }

    val isGrammar get() = skill == SKILL_GRAMMAR

    val choice get() = requireNotNull(exercise)

    /** True when [selected] (option id, or comma-separated token positions for reorder) answers this question completely. */
    fun answered(selected: String?) = selected != null && (reorder == null || reorder.chosen(selected).size == reorder.tokens.size)

    fun isCorrect(selected: String?): Boolean = selected != null &&
        (reorder?.isCorrect(reorder.chosen(selected)) ?: (choice.evaluate(selected)?.isCorrect == true))
}

/** Put the shuffled [tokens] back into [sentence], a line quoted from the dialogue. */
@Serializable
internal data class ReorderExercise(
    val id: String,
    val sentence: String,
    val tokens: List<String>,
    val prompt: Map<String, String>,
) {
    init {
        require(id.isNotBlank() && !prompt["fa"].isNullOrBlank())
        require(tokens.size >= 3 && tokens.all { it.isNotBlank() && ' ' !in it })
        require(tokens.sorted() == sentence.split(' ').sorted() && tokens.joinToString(" ") != sentence)
    }

    /** Token positions from a stored answer such as "2,0,1". */
    fun chosen(selected: String): List<Int> = selected.split(',').mapNotNull { it.toIntOrNull()?.takeIf { i -> i in tokens.indices } }

    fun isCorrect(chosen: List<Int>) = matchesLearningAnswer(chosen.joinToString(" ") { tokens[it] }, setOf(sentence))
}


internal fun dialogueReadingPercent(document: TextDocument?): Int = when {
    document == null -> 0
    document.readMark == READ_MARK_FINISHED -> 100
    else -> (readingFraction(document) * 100).toInt()
}
