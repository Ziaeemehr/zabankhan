package com.ziaee.zabankhan.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.EditorialListRow
import com.ziaee.zabankhan.ui.contentStyle
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun StudyGuideRow() {
    var expanded by rememberSaveable { mutableStateOf(false) }
    EditorialListRow(
        stringResource(if (expanded) Res.string.learn_guide_hide else Res.string.learn_guide_title),
        Icons.AutoMirrored.Filled.HelpOutline,
        onClick = { expanded = !expanded },
        arrow = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
    )
    if (expanded) {
        val steps = listOf(
            Res.string.learn_guide_listen,
            Res.string.learn_guide_read,
            Res.string.learn_guide_practice,
            Res.string.learn_guide_review,
        )
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(Res.string.learn_naser_intro), style = MaterialTheme.typography.bodyMedium)
            steps.forEachIndexed { index, step ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        formatReaderNumber(index + 1),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(stringResource(step), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
internal fun SpeakingPracticeCard(task: LearningProductionTask, lessonId: String) {
    var showTranslation by rememberSaveable(lessonId) { mutableStateOf(false) }
    var showSample by rememberSaveable(lessonId) { mutableStateOf(false) }
    EditorialCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.learn_speaking_prompt), style = MaterialTheme.typography.titleMedium)
            Text(task.promptFr, style = MaterialTheme.typography.bodyLarge.merge(contentStyle(task.promptFr)))
            TextButton(onClick = { showTranslation = !showTranslation }) {
                Text(stringResource(if (showTranslation) Res.string.learn_hide_translation else Res.string.pdf_translate))
            }
            if (showTranslation) {
                Text(task.promptFa, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(task.promptFa)))
            }
            ProductionHint(task.hintFa, lessonId)
            Text(stringResource(Res.string.learn_speaking_first), style = MaterialTheme.typography.bodySmall)
            task.checklistFr.forEach { criterion ->
                Text("• $criterion", style = MaterialTheme.typography.bodyMedium.merge(contentStyle(criterion)))
            }
            TextButton(onClick = { showSample = !showSample }) {
                Text(stringResource(if (showSample) Res.string.learn_hide_model else Res.string.learn_model_answer))
            }
            if (showSample) {
                Text(task.sampleAnswer, style = MaterialTheme.typography.bodyLarge.merge(contentStyle(task.sampleAnswer)))
            }
        }
    }
}

@Composable
internal fun ProductionHint(hintFa: String?, lessonId: String) {
    if (hintFa == null) return
    var expanded by rememberSaveable(lessonId) { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) {
        Text(stringResource(if (expanded) Res.string.learn_hint_hide else Res.string.learn_hint_show))
    }
    if (expanded) {
        Text(hintFa, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(hintFa)))
    }
}
