package com.ziaee.zabankhan.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.EditorialTopAppBar
import com.ziaee.zabankhan.ui.contentStyle
import org.jetbrains.compose.resources.stringResource

private val mapSaver = androidx.compose.runtime.saveable.Saver<androidx.compose.runtime.snapshots.SnapshotStateMap<String, String>, Any>(
    save = { it.toList().map { (k, v) -> listOf(k, v) } },
    restore = { saved ->
        @Suppress("UNCHECKED_CAST")
        mutableStateMapOf<String, String>().also { map -> (saved as List<List<String>>).forEach { map[it[0]] = it[1] } }
    },
)

internal fun scoreAnswers(questions: List<DialogueQuestion>, selected: Map<String, String>): Int =
    questions.count { selected[it.id]?.let { option -> it.exercise.evaluate(option)?.isCorrect } == true }

@Composable
internal fun DialogueQuestionsScreen(
    key: String,
    title: String,
    questions: List<DialogueQuestion>,
    record: (Int) -> Unit,
    back: () -> Unit,
    next: (() -> Unit)? = null,
) {
    val selected = rememberSaveable(key, saver = mapSaver) { mutableStateMapOf<String, String>() }
    var submitted by rememberSaveable(key) { mutableStateOf(false) }
    val correct = scoreAnswers(questions, selected)
    Column(Modifier.fillMaxSize()) {
        EditorialTopAppBar(
            title, back,
            titleStyle = MaterialTheme.typography.titleMedium.merge(contentStyle(title)),
        )
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(questions, key = { it.id }) { question ->
                val exercise = question.exercise
                val language = Locale.current.language
                val prompt = exercise.prompt[language] ?: exercise.prompt["fa"] ?: exercise.prompt.values.first()
                EditorialCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(exercise.stimulus, style = MaterialTheme.typography.titleMedium.merge(contentStyle(exercise.stimulus)))
                        Text(prompt, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(prompt)))
                        Column(Modifier.selectableGroup()) {
                            exercise.options.forEach { (optionId, text) ->
                                Row(
                                    Modifier.fillMaxWidth()
                                        .selectable(selected[question.id] == optionId, enabled = !submitted, role = Role.RadioButton) {
                                            selected[question.id] = optionId
                                        }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    RadioButton(selected[question.id] == optionId, null, enabled = !submitted)
                                    Text(
                                        text,
                                        Modifier.padding(start = 8.dp),
                                        style = MaterialTheme.typography.bodyLarge.merge(contentStyle(text)),
                                    )
                                }
                            }
                        }
                        val result = selected[question.id]?.let { exercise.evaluate(it) }
                        if (submitted && result != null) {
                            Text(
                                stringResource(if (result.isCorrect) Res.string.learn_answer_correct else Res.string.learn_answer_incorrect),
                                style = MaterialTheme.typography.labelLarge,
                                color = if (result.isCorrect) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            )
                            Text(result.feedback, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(result.feedback)))
                        }
                    }
                }
            }
            item {
                if (submitted) {
                    Text(
                        stringResource(Res.string.learn_questions_result, correct, questions.size),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (next != null && correct == questions.size) {
                        Button(next, Modifier.fillMaxWidth()) { Text(stringResource(Res.string.learn_next_lesson)) }
                    }
                    OutlinedButton({ selected.clear(); submitted = false }, Modifier.fillMaxWidth()) {
                        Text(stringResource(Res.string.learn_dialogue_retry))
                    }
                } else {
                    Button(
                        { submitted = true; record(correct) },
                        Modifier.fillMaxWidth(),
                        enabled = questions.all { it.id in selected },
                    ) { Text(stringResource(Res.string.learn_dialogue_check)) }
                }
            }
        }
    }
}
