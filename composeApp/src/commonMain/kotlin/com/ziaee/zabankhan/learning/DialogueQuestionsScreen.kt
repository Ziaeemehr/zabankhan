package com.ziaee.zabankhan.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
    record: (Int) -> Unit,
    back: () -> Unit,
    meaningLocale: String,
    language: String,
    vm: AppViewModel,
    settings: AppSettings,
    next: (() -> Unit)? = null,
    nextLabel: StringResource = Res.string.learn_next_lesson,
) {
    val selected = rememberSaveable(key, saver = mapSaver) { mutableStateMapOf<String, String>() }
    var submitted by rememberSaveable(key) { mutableStateOf(false) }
    var dictionarySelection by remember { mutableStateOf<ReaderSelection?>(null) }
    fun lookup(word: String, context: String) {
        val start = context.indexOf(word).coerceAtLeast(0)
        dictionarySelection = ReaderSelection(word, context, start until (start + word.length), true)
    }
    val correct = scoreAnswers(questions, selected)
    Column(Modifier.fillMaxSize()) {
        EditorialTopAppBar(
            title, back,
            titleStyle = MaterialTheme.typography.titleMedium.merge(contentStyle(title)),
        )
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val grouped = questions.sortedBy { it.isGrammar }
            val firstGrammarId = grouped.firstOrNull { it.isGrammar }?.id
            items(grouped, key = { it.id }) { question ->
                if (question.id == firstGrammarId) {
                    Text(stringResource(Res.string.learn_grammar_practice), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                }
                question.reorder?.let { reorder ->
                    ReorderCard(reorder, selected[question.id].orEmpty(), submitted, meaningLocale, language, ::lookup) { selected[question.id] = it }
                    return@items
                }
                val exercise = question.choice
                val prompt = questionPrompt(language, exercise.prompt, meaningLocale)
                EditorialCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuestionText(exercise.stimulus, MaterialTheme.typography.titleMedium, ::lookup)
                        QuestionText(prompt, MaterialTheme.typography.bodyMedium, ::lookup)
                        Column(Modifier.selectableGroup()) {
                            exercise.options.forEach { (optionId, text) ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(
                                        selected[question.id] == optionId,
                                        { selected[question.id] = optionId },
                                        modifier = Modifier.semantics { contentDescription = text },
                                        enabled = !submitted,
                                    )
                                    QuestionText(text, MaterialTheme.typography.bodyLarge, ::lookup, Modifier.padding(start = 8.dp).weight(1f))
                                }
                            }
                        }
                        val result = selected[question.id]?.let { exercise.evaluate(it, meaningLocale) }
                        if (submitted && result != null) {
                            Text(
                                stringResource(if (result.isCorrect) Res.string.learn_answer_correct else Res.string.learn_answer_incorrect),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (result.isCorrect) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            )
                            val feedback = isolateLtrRuns(result.feedback)
                            Text(feedback, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(feedback)))
                        }
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (submitted) {
                        Text(
                            stringResource(Res.string.learn_questions_result, correct, questions.size),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        val perfect = correct == questions.size
                        if (next != null && perfect) {
                            Button(next, Modifier.fillMaxWidth()) { Text(stringResource(nextLabel)) }
                        }
                        if (!perfect || next == null) {
                            OutlinedButton({ selected.clear(); submitted = false }, Modifier.fillMaxWidth()) {
                                Text(stringResource(Res.string.learn_dialogue_retry))
                            }
                        }
                        if (next != null && !perfect) {
                            OutlinedButton(next, Modifier.fillMaxWidth()) { Text(stringResource(nextLabel)) }
                        }
                    } else {
                        Button(
                            { submitted = true; record(correct) },
                            Modifier.fillMaxWidth(),
                            enabled = questions.all { it.answered(selected[it.id]) },
                        ) { Text(stringResource(Res.string.learn_dialogue_check)) }
                    }
                }
            }
        }
    }
    dictionarySelection?.let { selection ->
        val context = selection.sentence
        val doc = remember(language, context) { TextDocument(lang = language, title = "", body = context, translationLang = settings.meaningLang) }
        DictionarySheet(vm, settings, doc, selection, emptyList<VocabEntry>(), emptyList<HighlightEntry>(), { dictionarySelection = null })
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
            if (submitted) {
                val correct = reorder.isCorrect(chosen)
                Text(
                    stringResource(if (correct) Res.string.learn_answer_correct else Res.string.learn_answer_incorrect),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (correct) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
                QuestionText(reorder.sentence, MaterialTheme.typography.bodyMedium, lookup)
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
