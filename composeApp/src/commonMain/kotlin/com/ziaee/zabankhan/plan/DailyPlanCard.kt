package com.ziaee.zabankhan.plan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ziaee.zabankhan.learning.LessonDownloadAction
import com.ziaee.zabankhan.learning.LessonDownloadsState
import com.ziaee.zabankhan.learning.formatResourceSize
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import com.ziaee.zabankhan.ui.theme.editorialStyle
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

internal class PlanActions(
    val lesson: (PlanLesson) -> Unit, val read: () -> Unit, val video: (PlanVideo?) -> Unit,
    val swapLesson: () -> Unit, val swapVideo: () -> Unit,
    val changeLevel: () -> Unit, val minimize: () -> Unit, val hide: () -> Unit,
)

/** The plan as one line, so that the rest of Home fits on the screen. */
@Composable
internal fun PlanMiniCard(targets: PlanTargets?, status: PlanStatus?, onExpand: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    EditorialCard(onClick = onExpand) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(if (status?.complete == true) Res.string.plan_done_title else Res.string.plan_title),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(if (targets != null && status != null && !status.complete) planSummary(targets, status) else "", Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.ExpandMore, stringResource(Res.string.plan_expand), tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun MinimizeButton(onClick: () -> Unit) = IconButton(onClick) {
    Icon(Icons.Default.ExpandLess, stringResource(Res.string.plan_minimize), tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun planSummary(targets: PlanTargets, status: PlanStatus): String {
    val left = listOf(
        if (targets.lesson && !status.lesson) LESSON_MINUTES else 0,
        if (status.reading) 0 else targets.readingMinutes,
        if (status.video) 0 else targets.videoMinutes,
    ).sum()
    return when {
        status.complete -> stringResource(Res.string.plan_done_text, formatReaderNumber(PLAN_BONUS_POINTS.toInt()))
        status.done == 0 -> stringResource(Res.string.plan_start_text, formatReaderNumber(status.total), formatReaderNumber(left))
        else -> stringResource(Res.string.plan_left_text, formatReaderNumber(status.done), formatReaderNumber(status.total), formatReaderNumber(left))
    }
}

/** Invites a learner without a chosen level; the rest of Home works without it. */
@Composable
internal fun PlanSetupCard(onStart: () -> Unit, onMinimize: () -> Unit, onHide: () -> Unit) {
    EditorialCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.plan_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                MinimizeButton(onMinimize)
            }
            Text(stringResource(Res.string.plan_setup_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onStart, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(Res.string.plan_setup_button)) }
            TextButton(onHide, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(Res.string.plan_hide)) }
        }
    }
}

@Composable
internal fun DailyPlanCard(targets: PlanTargets, status: PlanStatus, picks: PlanPicks?, level: String, actions: PlanActions, lessonDownload: @Composable () -> Unit = {}) {
    val colors = MaterialTheme.colorScheme
    EditorialCard {
        Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 11.dp, bottom = 3.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(if (status.complete) Res.string.plan_done_title else Res.string.plan_title),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(planSummary(targets, status), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(status.total) { index ->
                        Box(Modifier.size(width = 22.dp, height = 7.dp).background(if (index < status.done) DoneColor else colors.surfaceVariant, CircleShape))
                    }
                }
                Row {
                    MinimizeButton(actions.minimize)
                    Box {
                        var menuOpen by remember { mutableStateOf(false) }
                        IconButton({ menuOpen = true }) { Icon(Icons.Default.MoreVert, stringResource(Res.string.plan_options), tint = colors.onSurfaceVariant) }
                        DropdownMenu(menuOpen, { menuOpen = false }) {
                            DropdownMenuItem({ Text(stringResource(Res.string.plan_change_level)) }, { menuOpen = false; actions.changeLevel() })
                            DropdownMenuItem({ Text(stringResource(Res.string.plan_hide)) }, { menuOpen = false; actions.hide() })
                        }
                    }
                }
            }
            if (targets.lesson) {
                val lesson = picks?.lesson
                PlanRow(Icons.Default.School, lesson?.title ?: stringResource(Res.string.plan_lesson_generic),
                    stringResource(Res.string.plan_lesson_meta, level, formatReaderNumber(LESSON_MINUTES)), LESSON_POINTS.toInt(), status.lesson,
                    { lesson?.let(actions.lesson) }, actions.swapLesson.takeIf { (picks?.lessons?.size ?: 0) > 1 })
            }
            if (targets.readingMinutes > 0) PlanRow(
                Icons.AutoMirrored.Filled.MenuBook, stringResource(Res.string.plan_reading_title),
                stringResource(Res.string.plan_reading_meta, formatReaderNumber(targets.readingMinutes)), targets.readingMinutes, status.reading, actions.read)
            if (picks != null && picks.lessons.isEmpty()) lessonDownload()
            if (targets.videoMinutes > 0) {
                val video = picks?.video
                PlanRow(Icons.Default.PlayCircle, video?.title ?: stringResource(Res.string.plan_video_generic),
                    stringResource(Res.string.plan_video_meta, level, formatReaderNumber(targets.videoMinutes)), targets.videoMinutes, status.video,
                    { actions.video(video) }, actions.swapVideo.takeIf { (picks?.videos?.size ?: 0) > 1 })
            }
        }
    }
}

/** Offers the lessons of a level that the app does not carry; shows nothing when there is no such pack or it is already here. */
@Composable
internal fun PlanLessonDownload(language: String, level: String, downloads: LessonDownloadsState) {
    LaunchedEffect(language, level) {
        launch { downloads.loadInstallations(language) }
        downloads.loadCatalog(language)
    }
    val pack = language to level
    val entry = downloads.catalogResult?.getOrNull()?.newestFor(language, level) ?: return
    val installations = downloads.installations[language]?.getOrNull() ?: return
    if (installations[level] != null) return
    val progress = downloads.operations[pack]?.progress
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        if (downloads.failures[pack] != null) Text(stringResource(Res.string.learn_level_download_error),
            style = MaterialTheme.typography.bodySmall, color = colors.error)
        FilledTonalButton({ downloads.changeInstallation(language, level, LessonDownloadAction.Download) },
            Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = pack !in downloads.operations) {
            if (progress == null) Icon(Icons.Default.Download, null, Modifier.size(18.dp))
            else CircularProgressIndicator({ progress }, Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Text(if (progress == null) stringResource(Res.string.plan_download_lessons, level, formatResourceSize(entry.bytes + entry.audioBytes))
                else stringResource(Res.string.plan_downloading_lessons, level, formatReaderNumber((progress * 100).roundToInt())))
        }
    }
}

@Composable
private fun PlanRow(icon: ImageVector, title: String, meta: String, points: Int, done: Boolean, open: () -> Unit, swap: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    val doneLabel = stringResource(Res.string.plan_task_done)
    HorizontalDivider(color = colors.outlineVariant.copy(alpha = .6f))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = open)
            .semantics { if (done) stateDescription = doneLabel }.heightIn(min = 58.dp).padding(top = 6.dp, bottom = 6.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(if (done) DoneColor else colors.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(if (done) Icons.Default.Check else icon, null, Modifier.size(21.dp), tint = if (done) androidx.compose.ui.graphics.Color.White else colors.primary)
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = editorialStyle(title).copy(fontSize = 15.sp, lineHeight = 22.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(meta, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(stringResource(Res.string.plan_points, formatReaderNumber(points)), style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold, color = colors.onSurfaceVariant)
        }
        if (swap != null && !done) IconButton(swap) {
            Icon(Icons.Default.SwapHoriz, stringResource(Res.string.plan_swap), tint = colors.onSurfaceVariant)
        } else Spacer(Modifier.width(48.dp)) // keeps the points of all rows in one column
    }
}
