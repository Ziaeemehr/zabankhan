package com.ziaee.zabankhan.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.statistics.localToday
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.EditorialTopAppBar
import com.ziaee.zabankhan.ui.contentStyle
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.stringResource

private val writingLevels = listOf("A1", "A2", "B1")
private const val WEEK_DAYS = 7

@Serializable
internal data class DailyWritingEntry(val titleFr: String, val task: LearningProductionTask) {
    init { require(titleFr.isNotBlank()) }
}

@OptIn(ExperimentalResourceApi::class)
@Composable
internal fun DailyWritingScreen(practice: LearningPracticePrefs, back: () -> Unit) {
    val result by produceState<Result<Map<String, List<DailyWritingEntry>>>?>(null) {
        value = try {
            val text = Res.readBytes("files/learning/daily-writing-fr.json").decodeToString()
            val entries = strictJson.decodeFromString<Map<String, List<DailyWritingEntry>>>(text)
            require(entries.keys == writingLevels.toSet() && entries.values.all { it.size == WEEK_DAYS })
            Result.success(entries)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }
    val today = localToday()
    val todayIndex = today.dayOfWeek.ordinal
    val weekStart = today.toEpochDays().toLong() - todayIndex
    var level by rememberSaveable { mutableStateOf(writingLevels.first()) }
    var day by rememberSaveable(weekStart) { mutableStateOf(todayIndex) }
    val entry = result?.getOrNull()?.get(level)?.getOrNull(day)
    Column(Modifier.fillMaxSize()) {
        EditorialTopAppBar(stringResource(Res.string.learn_daily_writing), back)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text(stringResource(Res.string.learn_daily_intro), style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    writingLevels.forEach { option ->
                        FilterChip(selected = level == option, onClick = { level = option }, label = { Text(option) })
                    }
                }
            }
            item {
                if (result == null) CircularProgressIndicator()
                else if (entry == null) Text(stringResource(Res.string.learn_practice_load_error), color = MaterialTheme.colorScheme.error)
            }
            if (entry != null) {
                val practiceId = "daily-writing:$level:${weekStart + day}"
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { day-- }, enabled = day > 0) { Text(stringResource(Res.string.learn_daily_previous)) }
                        OutlinedButton(onClick = { day++ }, enabled = day < WEEK_DAYS - 1) { Text(stringResource(Res.string.learn_daily_next)) }
                    }
                    Text(
                        stringResource(
                            if (day == todayIndex) Res.string.learn_daily_today else Res.string.learn_daily_day,
                            formatReaderNumber(day + 1),
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                item { key(practiceId) { DailyWritingTaskCard(entry, level, practice, practiceId) } }
            }
        }
    }
}

@Composable
private fun DailyWritingTaskCard(entry: DailyWritingEntry, level: String, practice: LearningPracticePrefs, practiceId: String) {
    val task = entry.task
    val scope = rememberCoroutineScope()
    val state by remember(practiceId) { practice.observe(practiceId) }.collectAsState(initial = null)
    val completed = state?.completed == true
    var showTranslation by rememberSaveable { mutableStateOf(false) }
    var showAnswer by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf(false) }
    EditorialCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(entry.titleFr, style = MaterialTheme.typography.titleLarge.merge(contentStyle(entry.titleFr)))
            Text(task.promptFr, style = MaterialTheme.typography.bodyLarge.merge(contentStyle(task.promptFr)))
            TextButton(onClick = { showTranslation = !showTranslation }) {
                Text(stringResource(if (showTranslation) Res.string.learn_hide_translation else Res.string.pdf_translate))
            }
            if (showTranslation) Text(task.promptFa, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(task.promptFa)))
            ProductionHint(task.hintFa, practiceId)
            Text(stringResource(Res.string.learn_production_checklist), style = MaterialTheme.typography.titleSmall)
            task.checklistFr.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium.merge(contentStyle(it))) }
            TextButton(onClick = { showAnswer = !showAnswer }) {
                Text(stringResource(if (showAnswer) Res.string.learn_hide_model else Res.string.learn_model_answer))
            }
            if (showAnswer) Text(task.sampleAnswer, style = MaterialTheme.typography.bodyLarge.merge(contentStyle(task.sampleAnswer)))
            CopyWritingFeedbackButton(level, task, practiceId)
            if (completed) Text(stringResource(Res.string.learn_daily_done), color = MaterialTheme.colorScheme.primary)
            Button(
                enabled = state != null && !saving,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    saving = true
                    saveError = false
                    scope.launch {
                        try {
                            practice.setCompleted(practiceId, !completed)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            saveError = true
                        } finally {
                            saving = false
                        }
                    }
                },
            ) {
                Text(stringResource(if (completed) Res.string.learn_daily_undo else Res.string.learn_daily_mark_done))
            }
            if (saveError) Text(stringResource(Res.string.learn_daily_save_error), color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
internal fun CopyWritingFeedbackButton(level: String, task: LearningProductionTask, key: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(key) { mutableStateOf(false) }
    val prompt = stringResource(
        Res.string.learn_feedback_template,
        level,
        task.promptFr,
        task.checklistFr.joinToString("\n") { "• $it" },
    )
    TextButton(onClick = {
        clipboard.setText(AnnotatedString(prompt))
        copied = true
    }) {
        Text(stringResource(if (copied) Res.string.learn_feedback_copied else Res.string.learn_copy_feedback))
    }
}
