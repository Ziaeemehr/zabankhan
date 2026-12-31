package com.ziaee.zabankhan.assistant

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.resources.*
import org.jetbrains.compose.resources.stringResource

internal const val TCF_GRADE_RULE = "The very first line of your answer is only the estimated TCF grade, a level and a mark out of 20 in Latin digits, exactly in this form: GRADE: B1 8/20. " +
    "Marks 2-5 are A2, 6-9 are B1, 10-13 are B2, 14-17 are C1, 18-20 are C2. Grade strictly, for this one task. The feedback starts on the next line."

/** The mark a model gives to an exam answer, and its [feedback] without the line of the mark. */
internal data class ExamGrade(val level: String, val mark: Int, val feedback: String)

private val gradeLine = Regex("""GRADE\W*([ABC][12])\W+(\d{1,2})\s*/\s*20""", RegexOption.IGNORE_CASE)

/** Null when the model did not begin with a grade; its answer then stays as it is. */
internal fun examGrade(answer: String): ExamGrade? {
    val lines = answer.trimStart().lines()
    val match = gradeLine.find(lines.first()) ?: return null
    val mark = match.groupValues[2].toInt().takeIf { it <= 20 } ?: return null
    return ExamGrade(match.groupValues[1].uppercase(), mark, lines.drop(1).joinToString("\n").trimStart())
}

@Composable
internal fun ExamGradeCard(grade: ExamGrade) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), color = colors.primaryContainer, contentColor = colors.onPrimaryContainer, shape = MaterialTheme.shapes.large) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(60.dp).background(colors.primary, CircleShape), contentAlignment = Alignment.Center) {
                Text(grade.level, color = colors.onPrimary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(Res.string.pack_grade_estimate), style = MaterialTheme.typography.labelLarge)
                // The isolate keeps "8 / 20" in reading order inside a right-to-left screen.
                Text("\u2066${grade.mark} / 20\u2069", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                LinearProgressIndicator(
                    { grade.mark / 20f }, Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                    color = colors.primary, trackColor = colors.surface, gapSize = 0.dp, drawStopIndicator = {},
                )
            }
        }
    }
}
