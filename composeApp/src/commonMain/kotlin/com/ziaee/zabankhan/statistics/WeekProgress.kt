package com.ziaee.zabankhan.statistics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.plan.DoneColor
import com.ziaee.zabankhan.progress.PointKind
import com.ziaee.zabankhan.progress.ProgressSummary
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import kotlinx.datetime.*
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/** Whole minutes for Monday to Sunday; null marks days after today. */
internal data class WeekComparison(val current: List<Int?>, val previous: List<Int>) {
    val soFar = current.sumOf { it ?: 0 }
    /** The same weekdays only, so an unfinished week is not compared with a whole one. */
    val previousSoFar = previous.zip(current).sumOf { (before, now) -> if (now == null) 0 else before }
}

internal fun weekComparison(today: LocalDate, minutesOn: (LocalDate) -> Double): WeekComparison {
    val monday = today.minus(today.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)
    val days = (0..6).map { monday.plus(it, DateTimeUnit.DAY) }
    return WeekComparison(days.map { day -> if (day > today) null else minutesOn(day).roundToInt() },
        days.map { minutesOn(it.minus(7, DateTimeUnit.DAY)).roundToInt() })
}

@Composable
private fun weekdayNames() = listOf(Res.string.ed_mon, Res.string.ed_tue, Res.string.ed_wed, Res.string.ed_thu, Res.string.ed_fri, Res.string.ed_sat, Res.string.ed_sun).map { stringResource(it) }

@Composable
private fun weekdayShort() = listOf(Res.string.week_mon, Res.string.week_tue, Res.string.week_wed, Res.string.week_thu, Res.string.week_fri, Res.string.week_sat, Res.string.week_sun).map { stringResource(it) }

@Composable
internal fun WeekComparisonCard(week: WeekComparison, today: LocalDate) {
    val colors = MaterialTheme.colorScheme
    val before = colors.tertiary.copy(alpha = .38f)
    val more = week.soFar - week.previousSoFar
    EditorialCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // A weaker week is stated by its own total, never as a loss.
            Text(if (more > 0 && week.previousSoFar > 0) stringResource(Res.string.week_more, formatReaderNumber(more))
                else stringResource(Res.string.week_total, formatReaderNumber(week.soFar)),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(stringResource(Res.string.week_compare, formatReaderNumber(week.soFar), formatReaderNumber(week.previousSoFar)),
                style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            val top = (week.current.filterNotNull() + week.previous).max().coerceAtLeast(1)
            val names = weekdayNames()
            val short = weekdayShort()
            Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                week.current.forEachIndexed { index, now ->
                    val old = week.previous[index]
                    val label = stringResource(Res.string.week_day_description, names[index], formatReaderNumber(now ?: 0), formatReaderNumber(old))
                    Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = label }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.height(120.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            Bar(old, top, 10, before)
                            Column(Modifier.widthIn(min = 15.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                if (now != null) {
                                    Text(formatReaderNumber(now), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                    Bar(now, top, 14, colors.primary)
                                }
                            }
                        }
                        Text(short[index], style = MaterialTheme.typography.labelSmall, maxLines = 1,
                            fontWeight = if (index == today.dayOfWeek.isoDayNumber - 1) FontWeight.Bold else null,
                            color = if (index == today.dayOfWeek.isoDayNumber - 1) colors.onSurface else colors.onSurfaceVariant)
                    }
                }
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Legend(colors.primary, stringResource(Res.string.week_this)); Legend(before, stringResource(Res.string.week_last))
            }
        }
    }
}

@Composable
private fun Bar(value: Int, top: Int, width: Int, color: Color) {
    Box(Modifier.size(width.dp, (100f * value / top).coerceAtLeast(2f).dp).background(color, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
}

@Composable
private fun Legend(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(11.dp).background(color, RoundedCornerShape(3.dp)))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** [completed] holds the ISO dates of days whose plan was done. */
@Composable
internal fun FullDaysCard(completed: Set<String>, today: LocalDate) {
    val colors = MaterialTheme.colorScheme
    val monday = today.minus(today.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)
    val days = (0..6).map { monday.plus(it, DateTimeUnit.DAY) }
    val names = weekdayNames()
    val short = weekdayShort()
    EditorialCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.week_full_days), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(Res.string.week_full_days_count, formatReaderNumber(days.count { it.toString() in completed })),
                    style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth()) {
                days.forEachIndexed { index, day ->
                    val full = day.toString() in completed
                    val label = names[index] + if (full) " · " + stringResource(Res.string.plan_task_done) else ""
                    Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = label }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.size(34.dp).clip(CircleShape).then(if (full) Modifier.background(DoneColor)
                            else Modifier.border(BorderStroke(2.dp, colors.outline.copy(alpha = if (day > today) .3f else .7f)), CircleShape)), contentAlignment = Alignment.Center) {
                            if (full) Icon(Icons.Default.Check, null, Modifier.size(20.dp), tint = Color.White)
                        }
                        Text(short[index], style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
internal fun WeekPointsCard(summary: ProgressSummary, title: String = stringResource(Res.string.week_points)) {
    val colors = MaterialTheme.colorScheme
    EditorialCard {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(Res.string.week_points_of, formatReaderNumber(summary.weeklyPoints.toInt()), formatReaderNumber(summary.weeklyGoal)),
                    style = MaterialTheme.typography.titleSmall)
            }
            LinearProgressIndicator({ (summary.weeklyPoints.toFloat() / summary.weeklyGoal).coerceIn(0f, 1f) },
                Modifier.fillMaxWidth().padding(vertical = 10.dp).height(9.dp), color = DoneColor, trackColor = colors.surfaceVariant, drawStopIndicator = {})
            if (summary.weekSources.isEmpty()) Text(stringResource(Res.string.week_points_empty), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            val top = summary.weekSources.maxOfOrNull { it.points } ?: 1
            summary.weekSources.forEach { source ->
                val (icon, name, unit) = when (source.kind) {
                    PointKind.REVIEW -> Triple(Icons.Default.Style, Res.string.points_review, Res.string.points_cards)
                    PointKind.READING -> Triple(Icons.AutoMirrored.Filled.MenuBook, Res.string.points_reading, Res.string.plan_minutes)
                    PointKind.WATCHING -> Triple(Icons.Default.PlayCircle, Res.string.points_watching, Res.string.plan_minutes)
                    PointKind.LISTENING -> Triple(Icons.Default.Headphones, Res.string.points_listening, Res.string.plan_minutes)
                    PointKind.LESSON -> Triple(Icons.Default.School, Res.string.points_lesson, Res.string.points_lessons)
                    PointKind.PLAN -> Triple(Icons.Default.Check, Res.string.points_plan, Res.string.points_days)
                    PointKind.EXAM -> Triple(Icons.Default.Quiz, Res.string.points_exam, Res.string.points_times)
                    PointKind.STREAK -> Triple(Icons.Default.LocalFireDepartment, Res.string.points_streak, Res.string.points_days)
                }
                HorizontalDivider(color = colors.outlineVariant.copy(alpha = .6f))
                Row(Modifier.fillMaxWidth().heightIn(min = 46.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(icon, null, Modifier.size(20.dp), tint = colors.primary)
                    Text(stringResource(name), Modifier.weight(.8f), style = MaterialTheme.typography.bodyMedium)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(stringResource(unit, formatReaderNumber(source.amount.toInt())), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        Box(Modifier.fillMaxWidth((source.points.toFloat() / top).coerceAtLeast(.03f)).height(7.dp).background(colors.primary, CircleShape))
                    }
                    Text(formatReaderNumber(source.points.toInt()), Modifier.widthIn(min = 32.dp), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.End)
                }
            }
        }
    }
}
