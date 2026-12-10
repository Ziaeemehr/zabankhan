package com.ziaee.zabankhan.learning

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import org.jetbrains.compose.resources.painterResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import com.ziaee.zabankhan.ui.EditorialProgressIndicator
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.EditorialTopAppBar
import com.ziaee.zabankhan.ui.contentStyle
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.data.TextDocument
import com.ziaee.zabankhan.ui.reader.ReaderSelection
import com.ziaee.zabankhan.ui.reader.DictionarySheet
import com.ziaee.zabankhan.data.VocabEntry
import com.ziaee.zabankhan.data.HighlightEntry
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val mapSaver = androidx.compose.runtime.saveable.Saver<androidx.compose.runtime.snapshots.SnapshotStateMap<String, String>, Any>(
    save = { it.toList().map { (k, v) -> listOf(k, v) } },
    restore = { saved ->
        @Suppress("UNCHECKED_CAST")
        mutableStateMapOf<String, String>().also { map -> (saved as List<List<String>>).forEach { map[it[0]] = it[1] } }
    },
)

internal fun scoreAnswers(questions: List<DialogueQuestion>, selected: Map<String, String>): Int =
    questions.count { it.isCorrect(selected[it.id]) }

internal fun questionPrompt(targetLanguage: String, prompt: Map<String, String>, meaningLocale: String): String =
    prompt[targetLanguage]?.takeIf { it.isNotBlank() }
        ?: prompt[meaningLocale]?.takeIf { it.isNotBlank() }
        ?: prompt.values.firstOrNull { it.isNotBlank() }.orEmpty()

@Composable
internal fun DialogueQuestionsScreen(
    key: String,
    title: String,
    questions: List<DialogueQuestion>,
    record: suspend (Int) -> Unit,
    back: () -> Unit,
    meaningLocale: String,
    language: String,
    vm: AppViewModel,
    settings: AppSettings,
    next: (() -> Unit)? = null,
    nextLabel: StringResource = Res.string.learn_next_lesson,
    practice: LessonQuestionDraft? = null,
    savePractice: (suspend (LessonQuestionDraft) -> Unit)? = null,
    cover: String? = null,
    requirePass: Boolean = false,
) {
    var dictionarySelection by remember(key) { mutableStateOf<ReaderSelection?>(null) }
    fun lookup(word: String, context: String) {
        val start = context.indexOf(word).coerceAtLeast(0)
        dictionarySelection = ReaderSelection(word, context, start until (start + word.length), true)
    }

    DialogueQuestionsContent(
        key, title, questions, record, back, meaningLocale, language,
        feedbackPrefs = vm.container.settings.lessonFeedback,
        runAction = vm::action,
        lookup = ::lookup,
        next = next,
        nextLabel = nextLabel,
        practice = practice,
        savePractice = savePractice,
        cover = cover,
        requirePass = requirePass,
    )
    dictionarySelection?.let { selection ->
        val context = selection.sentence
        val doc = remember(language, context) { TextDocument(lang = language, title = "", body = context, translationLang = settings.meaningLang) }
        DictionarySheet(vm, settings, doc, selection, emptyList<VocabEntry>(), emptyList<HighlightEntry>(), { dictionarySelection = null })
    }
}

@Composable
internal fun DialogueQuestionsContent(
    key: String,
    title: String,
    questions: List<DialogueQuestion>,
    record: suspend (Int) -> Unit,
    back: () -> Unit,
    meaningLocale: String,
    language: String,
    feedbackPrefs: LessonFeedbackPrefs,
    runAction: (suspend () -> Unit) -> Unit,
    lookup: (String, String) -> Unit,
    next: (() -> Unit)? = null,
    nextLabel: StringResource = Res.string.learn_next_lesson,
    practice: LessonQuestionDraft? = null,
    savePractice: (suspend (LessonQuestionDraft) -> Unit)? = null,
    cover: String? = null,
    requirePass: Boolean = false,
) {
    val ordered = remember(questions) { questions.sortedBy { it.isGrammar } }
    val restored = remember(ordered, practice) { practice?.restoredFor(ordered) }
    val selected = rememberSaveable(key, saver = mapSaver) {
        mutableStateMapOf<String, String>().apply { putAll(restored?.answers.orEmpty()) }
    }
    var page by rememberSaveable(key) {
        mutableStateOf(ordered.indexOfFirst { it.id == restored?.questionId }.coerceAtLeast(0))
    }
    var checked by rememberSaveable(key) { mutableStateOf(restored?.checked == true) }
    var submitted by rememberSaveable(key) { mutableStateOf(false) }
    var celebrate by remember(key) { mutableStateOf(false) }
    var submitting by remember(key) { mutableStateOf(false) }
    var reviewing by rememberSaveable(key) { mutableStateOf(false) }
    val feedback by feedbackPrefs.options.collectAsState(LessonFeedbackOptions())
    val question = ordered.getOrNull(page)
    val answer = question?.let { selected[it.id] }
    val correctAnswer = question?.isCorrect(answer) == true
    val correct = scoreAnswers(ordered, selected)
    val reveal = reviewing || (practice != null && checked)
    val effects = rememberLessonResponseEffects(feedback, key)
    fun persistPractice() {
        if (savePractice == null || submitted || submitting) return
        val draft = LessonQuestionDraft(ordered.getOrNull(page)?.id, selected.toMap(), checked)
        runAction { savePractice(draft) }
    }
    fun goTo(index: Int, revealPrevious: Boolean = false) {
        effects.stop()
        page = index
        checked = revealPrevious && ordered[index].answered(selected[ordered[index].id])
        persistPractice()
    }
    fun submit() {
        if (submitted || submitting) return
        effects.stop()
        submitting = true
        val score = scoreAnswers(ordered, selected)
        runAction {
            try {
                record(score)
                celebrate = practice != null && score == ordered.size && feedback.motion
                submitted = true
            } finally {
                submitting = false
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        EditorialTopAppBar(
            title, back,
            titleStyle = MaterialTheme.typography.titleMedium.merge(contentStyle(title)),
            actions = {
                if (practice != null) {
                    LessonFeedbackMenu(
                        feedbackPrefs, feedback,
                        onMotionDisabled = effects::stopMotion,
                        onSoundDisabled = effects::stopSound,
                    )
                }
            },
        )
        key(question?.id, submitted, reviewing) {
            Column(
                Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when {
                    ordered.isEmpty() -> {
                        Text(stringResource(Res.string.learn_assessment_unavailable))
                        next?.let { Button(it, Modifier.fillMaxWidth()) { Text(stringResource(nextLabel)) } }
                    }
                    submitted && !reviewing -> {
                        EditorialCard {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    stringResource(Res.string.learn_questions_result, formatReaderNumber(correct), formatReaderNumber(ordered.size)),
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                OutlinedButton({ celebrate = false; goTo(0); reviewing = true }, Modifier.fillMaxWidth()) {
                                    Text(stringResource(Res.string.learn_review_answers))
                                }
                                if (correct != ordered.size || next == null) {
                                    OutlinedButton({
                                        celebrate = false
                                        selected.clear()
                                        submitted = false
                                        goTo(0)
                                    }, Modifier.fillMaxWidth()) { Text(stringResource(Res.string.learn_dialogue_retry)) }
                                }
                                if (celebrate && feedback.motion) {
                                    val progress = remember { Animatable(0f) }
                                    LaunchedEffect(Unit) {
                                        progress.animateTo(1f, tween(2400))
                                        celebrate = false
                                    }
                                    Image(
                                        painterResource(Res.drawable.agha_naser),
                                        contentDescription = stringResource(Res.string.learn_naser_complete),
                                        modifier = Modifier.align(Alignment.CenterHorizontally).size(112.dp)
                                            .clip(MaterialTheme.shapes.large).graphicsLayer {
                                                val phase = progress.value
                                                val lift = feedbackLift(phase)
                                                alpha = minOf(phase * 9f, (1f - phase) * 8f, 1f)
                                                scaleX = .87f + lift * .21f
                                                scaleY = scaleX
                                                rotationZ = 8f * kotlin.math.sin(phase * 4f * kotlin.math.PI).toFloat() * lift
                                            },
                                    )
                                }
                                if (!requirePass || feedback.unlockLessons || correct == ordered.size) {
                                    next?.let { Button(it, Modifier.fillMaxWidth()) { Text(stringResource(nextLabel)) } }
                                } else {
                                    Text(stringResource(Res.string.learn_pass_to_unlock))
                                }
                            }
                        }
                    }
                    question != null -> {
                        EditorialProgressIndicator(
                            (page + 1).toFloat() / ordered.size,
                            stringResource(Res.string.learn_question_step, formatReaderNumber(page + 1), formatReaderNumber(ordered.size)),
                        )
                        if (practice != null && cover != null) {
                            LessonCoverImage(cover,
                                Modifier.fillMaxWidth().height(132.dp).clip(MaterialTheme.shapes.large).graphicsLayer {
                                    val lift = if (correctAnswer) feedbackLift(effects.progress) else 0f
                                    scaleX = 1f + .065f * lift
                                    scaleY = scaleX
                                },
                            )
                        }
                        if (question.isGrammar) {
                            Text(stringResource(Res.string.learn_grammar_practice), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        val change: (String) -> Unit = {
                            if (!submitting && !submitted) {
                                selected[question.id] = it
                                persistPractice()
                            }
                        }
                        val reorder = question.reorder
                        if (reorder != null) {
                            ReorderCard(reorder, answer.orEmpty(), reveal, meaningLocale, language, lookup, change)
                        } else {
                            ChoiceCard(question.choice, answer, reveal, correctAnswer, meaningLocale, language, lookup, change)
                        }
                        if (reveal) {
                            val explanation = question.exercise?.evaluate(answer.orEmpty(), meaningLocale)?.feedback
                                ?: reorder?.sentence.orEmpty()
                            if (explanation.isNotBlank()) {
                                val text = isolateLtrRuns(explanation)
                                Text(text, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(text)))
                            }
                        }
                        val last = page == ordered.lastIndex
                        when {
                            reviewing -> {
                                Button(
                                    { if (last) reviewing = false else goTo(page + 1) },
                                    Modifier.fillMaxWidth(),
                                ) { Text(stringResource(if (last) Res.string.learn_review_result else Res.string.learn_next_question)) }
                            }
                            practice != null && !checked -> {
                                Button({
                                    checked = true
                                    persistPractice()
                                    effects.start(question.isCorrect(selected[question.id]), feedback)
                                }, Modifier.fillMaxWidth(), enabled = question.answered(answer)) {
                                    Text(stringResource(Res.string.learn_dialogue_check))
                                }
                            }
                            else -> {
                                Button(
                                    { if (last) submit() else goTo(page + 1) },
                                    Modifier.fillMaxWidth(),
                                    enabled = !submitting && if (last) ordered.all { it.answered(selected[it.id]) } else question.answered(answer),
                                ) { Text(stringResource(if (last) Res.string.learn_submit_questions else Res.string.learn_next_question)) }
                                if (practice != null && !correctAnswer) {
                                    OutlinedButton({
                                        effects.stop()
                                        selected.remove(question.id)
                                        checked = false
                                        persistPractice()
                                    }, Modifier.fillMaxWidth(), enabled = !submitting) { Text(stringResource(Res.string.learn_dialogue_retry)) }
                                }
                            }
                        }
                        if (page > 0) {
                            TextButton(
                                { goTo(page - 1, revealPrevious = practice != null) },
                                enabled = !submitting,
                            ) { Text(stringResource(Res.string.learn_previous_question)) }
                        }
                    }
                }
            }
        }
        if (question != null && reveal && (!submitted || reviewing)) {
            LessonAnswerFeedback(correctAnswer, effects, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun ChoiceCard(
    exercise: LearningReadingExercise,
    answer: String?,
    reveal: Boolean,
    correct: Boolean,
    meaningLocale: String,
    language: String,
    lookup: (String, String) -> Unit,
    change: (String) -> Unit,
) {
    val prompt = questionPrompt(language, exercise.prompt, meaningLocale)
    val pickedText = exercise.options[answer]
    var translating by remember(answer) { mutableStateOf(false) }
    EditorialCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (exercise.stimulus.isNotBlank()) {
                QuestionText(exercise.stimulus, MaterialTheme.typography.titleMedium, lookup)
            }
            QuestionText(prompt, MaterialTheme.typography.bodyMedium, lookup)
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                exercise.options.forEach { (optionId, text) ->
                    val picked = answer == optionId
                    LessonChoiceOption(text, picked, if (picked && reveal) correct else null, enabled = !reveal) {
                        change(optionId)
                    }
                }
            }
            if (pickedText != null) {
                TextButton({ translating = true }) { Text(stringResource(Res.string.learn_translate_option)) }
            }
        }
    }
    if (translating && pickedText != null) {
        AlertDialog(
            onDismissRequest = { translating = false },
            title = { Text(stringResource(Res.string.learn_translate_option)) },
            text = {
                QuestionText(pickedText, MaterialTheme.typography.bodyLarge, { word, context ->
                    translating = false
                    lookup(word, context)
                })
            },
            confirmButton = {
                TextButton({ translating = false }) { Text(stringResource(Res.string.close)) }
            },
        )
    }
}

/** Tokens are tapped from the pool into the answer line; a tapped answer token goes back. Chips wrap, nothing scrolls sideways. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReorderCard(
    reorder: ReorderExercise,
    selected: String,
    submitted: Boolean,
    meaningLocale: String,
    language: String,
    lookup: (String, String) -> Unit,
    change: (String) -> Unit,
) {
    val chosen = reorder.chosen(selected)
    val prompt = questionPrompt(language, reorder.prompt, meaningLocale)
    EditorialCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            QuestionText(prompt, MaterialTheme.typography.bodyMedium, lookup)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                chosen.forEach { index ->
                    AssistChip({ change((chosen - index).joinToString(",")) }, { Text(reorder.tokens[index], style = contentStyle(reorder.tokens[index])) }, enabled = !submitted)
                }
            }
            HorizontalDivider()
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                reorder.tokens.indices.filter { it !in chosen }.forEach { index ->
                    OutlinedButton({ change((chosen + index).joinToString(",")) }, enabled = !submitted) {
                        Text(reorder.tokens[index], style = contentStyle(reorder.tokens[index]))
                    }
                }
            }
        }
    }
}

/** Keep text selection independent from the adjacent answer controls. */
@Composable
private fun QuestionText(
    text: String,
    style: TextStyle,
    lookup: (String, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var value by remember(text) { mutableStateOf(TextFieldValue(text)) }
    Column(modifier) {
        BasicTextField(
            value = value,
            onValueChange = { value = value.copy(selection = it.selection) },
            readOnly = true,
            textStyle = style.merge(contentStyle(text)).copy(color = MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.fillMaxWidth(),
        )
        if (!value.selection.collapsed) {
            TextButton(onClick = {
                lookup(text.substring(value.selection.min, value.selection.max), text)
                value = TextFieldValue(text)
            }) { Text(stringResource(Res.string.pdf_translate)) }
        }
    }
}
