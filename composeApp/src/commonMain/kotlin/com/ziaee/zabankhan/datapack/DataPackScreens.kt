package com.ziaee.zabankhan.datapack

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.assistant.TCF_GRADE_RULE
import com.ziaee.zabankhan.grammar.*
import com.ziaee.zabankhan.learning.WritingDraftFeedback
import com.ziaee.zabankhan.exams.*
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.*
import com.ziaee.zabankhan.ui.theme.*
import com.ziaee.zabankhan.data.ExamAttempt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.time.Clock

import org.jetbrains.compose.resources.stringResource

private const val TCF_EXAM_PREFIX = "tcf:"

/** The notes' inline Markdown supports emphasis and code, without displaying delimiters. */
@Composable private fun Markdown(text: String) {
    val annotated = remember(text) { buildAnnotatedString {
        val pattern = Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`")
        var cursor = 0
        for (match in pattern.findAll(text)) {
            append(text.substring(cursor, match.range.first))
            pushStyle(SpanStyle(fontWeight = FontWeight.Bold)); append(match.groupValues[1].ifEmpty { match.groupValues[2] }); pop()
            cursor = match.range.last + 1
        }
        append(text.substring(cursor))
    } }
    Text(annotated, modifier = Modifier.fillMaxWidth(), style = contentStyle(text))
}
/** Answers persist in exam_attempts (one row per question), so they survive restarts and are backed up. */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun TcfPracticeScreen(vm: AppViewModel, lang: String, attempts: com.ziaee.zabankhan.data.ExamAttemptDao, back: () -> Unit) {
    var pack by remember(lang) { mutableStateOf<LanguageDataPack?>(null) }
    var failed by remember(lang) { mutableStateOf(false) }
    LaunchedEffect(lang) { try { pack = LanguageDataPacks.load(lang) } catch (e: CancellationException) { throw e } catch (_: Exception) { failed = true } }
    var taskId by remember { mutableStateOf("") }
    var index by remember(taskId) { mutableStateOf(0) }
    val answers = remember { mutableStateMapOf<String, String>() }
    val saved = remember { mutableStateMapOf<String, ExamAttempt>() }
    var restored by remember(lang) { mutableStateOf(false) }
    LaunchedEffect(lang) {
        attempts.observeProgressExams().first().filter { it.lang == lang && it.examId.startsWith(TCF_EXAM_PREFIX) }.forEach { row ->
            saved[row.questionId] = row
            answers[row.questionId] = row.answer
        }
        restored = true
    }
    val tasks = pack?.questions?.tasks.orEmpty()
    val task = tasks.firstOrNull { it.id == taskId } ?: tasks.firstOrNull()
    val question = task?.items?.getOrNull(index)
    Page(topBar = { EditorialTopAppBar(stringResource(Res.string.pack_tcf), back) }) {
        if (failed) Text(stringResource(Res.string.error_save), color = MaterialTheme.colorScheme.error)
        else if (pack == null && LanguageDataPacks.available(lang)) CircularProgressIndicator()
        if (task != null) Choice(stringResource(Res.string.pack_task), task.id, tasks.map { it.id to "${it.skill} ${it.task} — ${it.titleFr}" }) { taskId = it }
        if (question != null) {
            EditorialProgressIndicator(index.toFloat() / task!!.items.size.coerceAtLeast(1), stringResource(Res.string.ed_review_progress, index + 1, task.items.size))
            EditorialSectionHeader(task.titleFr)
            EditorialCard {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    question.texts.forEach { Markdown(it.fr); if (it.fa.isNotBlank()) Markdown(it.fa) }
                }
            }
            val answer = answers[question.id].orEmpty()
            LaunchedEffect(question.id, answer, restored) {
                if (!restored) return@LaunchedEffect
                val previous = saved[question.id]
                if (previous == null && answer.isBlank()) return@LaunchedEffect
                if (previous != null && previous.answer == answer) return@LaunchedEffect
                delay(600)
                val now = Clock.System.now().toEpochMilliseconds()
                saved[question.id] = if (previous == null) {
                    val row = ExamAttempt(examId = TCF_EXAM_PREFIX + task.id, questionId = question.id,
                        question = question.texts.joinToString("\n") { it.fr }, answer = answer, score = null,
                        note = "", createdAtMs = now, updatedAtMs = now, lang = lang)
                    row.copy(id = attempts.insert(row))
                } else previous.copy(answer = answer, updatedAtMs = now).also { attempts.update(it) }
            }
            OutlinedTextField(
                value = answer,
                onValueChange = { answers[question.id] = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(Res.string.pack_response)) },
                shape = MaterialTheme.shapes.medium,
                minLines = 4,
                maxLines = 8,
                textStyle = MaterialTheme.typography.bodyLarge.merge(contentStyle(answer)),
            )
            key(question.id) {
                WritingDraftFeedback(
                    vm, vm.container.settings.learningPractice, "TCF Canada, ${task.skill} ${task.task}: ${task.titleFr}",
                    question.texts.joinToString("\n\n") { it.fr }, listOf(TCF_GRADE_RULE), answer, TCF_EXAM_PREFIX + question.id, graded = true,
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(enabled = index > 0, onClick = { index-- }) { Text(stringResource(Res.string.pack_previous)) }
                Button(enabled = index < task.items.lastIndex, onClick = { index++ }) { Text(stringResource(Res.string.pack_next)) }
            }
            Text(pack!!.questions.source.title + " — " + pack!!.questions.source.url, style = MaterialTheme.typography.bodySmall)
        }
    }
}
@Composable fun DataPackCredits() {
    Text(stringResource(Res.string.pack_credits), style = MaterialTheme.typography.bodySmall)
}
