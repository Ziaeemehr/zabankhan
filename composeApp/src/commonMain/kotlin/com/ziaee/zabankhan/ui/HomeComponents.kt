package com.ziaee.zabankhan.ui

import okio.Path.Companion.toPath
import kotlinx.coroutines.IO
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ziaee.zabankhan.data.TextDocument
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.ui.theme.editorialStyle
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import com.ziaee.zabankhan.watch.RecentVideo
import com.ziaee.zabankhan.watch.VideoThumbnail
import com.ziaee.zabankhan.watch.VideoThumbnailLoader
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.ui.FilledIconButton
import com.ziaee.zabankhan.ui.Icon

// Ported from French Reader's ui/home/HomeComponents.kt.

internal fun homeLibraryColors(base: ColorScheme): ColorScheme {
    val light = base.surface.luminance() > 0.5f
    fun ink(day: Long, night: Long) = Color(if (light) day else night)
    return base.copy(
        background = ink(0xFFF7F1E6, 0xFF242421),
        onBackground = ink(0xFF21344A, 0xFFF8F2E7),
        surface = ink(0xFFFFFAF0, 0xFF2C2D2B),
        onSurface = ink(0xFF21344A, 0xFFF8F2E7),
        surfaceVariant = ink(0xFFEDE5D7, 0xFF403B35),
        onSurfaceVariant = ink(0xFF655849, 0xFFC5BBAC),
        outlineVariant = ink(0xFFE2D7C6, 0xFF574F45),
        primary = ink(0xFF29466C, 0xFFBED4F1),
        onPrimary = ink(0xFFFFFFFF, 0xFF18324E),
        primaryContainer = ink(0xFFE8EDF5, 0xFF344A65),
        onPrimaryContainer = ink(0xFF213C5D, 0xFFEBF2FC),
        secondaryContainer = ink(0xFFF1E5CF, 0xFF42382B),
        onSecondaryContainer = ink(0xFF4F3A25, 0xFFF2DFC2),
    )
}

data class HomeProgress(val streakDays: Int, val weekNewWords: Int, val learnedWords: Int, val todayMinutes: Int)

@Composable
fun ProgressCard(state: HomeProgress, onOpen: () -> Unit, onSavedWords: () -> Unit, modifier: Modifier = Modifier,
    motivation: com.ziaee.zabankhan.progress.ProgressSummary? = null, openLeague: (() -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    EditorialCard(modifier, onClick = onOpen, containerColor = colors.secondaryContainer) {
        Column(Modifier.drawBehind {
            val edge = Offset(if (layoutDirection == LayoutDirection.Rtl) 0f else size.width, 0f)
            for (radius in listOf(68.dp, 86.dp, 104.dp)) {
                drawCircle(colors.onSecondaryContainer.copy(alpha = .045f), radius.toPx(), edge, style = Stroke(12.dp.toPx()))
            }
        }.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 6.dp)) {
            Row(Modifier.fillMaxWidth().padding(end = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ProgressStat(Icons.Default.LocalFireDepartment, Color(0xFFF2994A), formatReaderNumber(state.streakDays),
                    pluralStringResource(Res.plurals.home_streak_days, state.streakDays), Modifier.weight(1f))
                ProgressStat(Icons.Default.Timer, colors.primary, formatReaderNumber(state.todayMinutes),
                    stringResource(Res.string.home_today_minutes_short), Modifier.weight(1f))
                // Learned words only: saving is one tap, learning is the progress that matters.
                ProgressStat(Icons.Default.School, colors.tertiary, formatReaderNumber(state.learnedWords),
                    stringResource(Res.string.home_learned_short),
                    Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(onClick = onSavedWords))
            }
            motivation?.let { summary ->
                val progress = (summary.weeklyPoints.toFloat() / summary.weeklyGoal).coerceIn(0f, 1f)
                Column(Modifier.fillMaxWidth().padding(end = 8.dp, top = 6.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(Res.string.progress_weekly, formatReaderNumber(summary.weeklyPoints.toInt()), formatReaderNumber(summary.weeklyGoal)),
                            Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = colors.onSecondaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(Res.string.home_progress_details), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = colors.primary)
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(16.dp), tint = colors.primary)
                    }
                    Box(Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(50)).background(colors.onSurface.copy(alpha = 0.08f))) {
                        if (progress > 0f) Box(Modifier.fillMaxWidth(progress.coerceAtLeast(0.03f)).fillMaxHeight()
                            .clip(RoundedCornerShape(50)).background(colors.primary))
                    }
                }
            }
            openLeague?.let { com.ziaee.zabankhan.league.LeagueEntryRow(motivation?.weekStart, it, Modifier.padding(end = 8.dp, top = 4.dp, bottom = 8.dp)) }
        }
    }
}

/** A softly tinted icon badge, a bold value, and a caption that can wrap. */
@Composable
private fun ProgressStat(icon: ImageVector, accent: Color, value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(28.dp).clip(CircleShape).background(accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
fun DailyReviewCard(dueCount: Int, onStart: () -> Unit, modifier: Modifier = Modifier) {
    val due = dueCount > 0
    val colors = MaterialTheme.colorScheme
    EditorialCard(modifier, onClick = onStart.takeIf { due }) {
        val backdrop = if (due) Modifier.background(Brush.horizontalGradient(
            listOf(Color(0xFF203950), Color(0xFF345981)),
        )) else Modifier
        val ink = if (due) Color(0xFFF8F2E7) else colors.onSurface
        Row(Modifier.fillMaxWidth().then(backdrop).padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(11.dp)).background(ink.copy(alpha = .12f)),
                contentAlignment = Alignment.Center) {
                Icon(if (due) Icons.Default.Bookmark else Icons.Default.CheckCircle, null, tint = ink)
            }
            Column(Modifier.weight(1f)) {
                Text(stringResource(Res.string.home_section_daily_review), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, color = ink)
                Text(if (due) stringResource(Res.string.home_review_cards_short, formatReaderNumber(dueCount)) else stringResource(Res.string.home_review_complete),
                    style = MaterialTheme.typography.bodySmall, color = ink.copy(alpha = .90f))
            }
            if (due) {
                FilledIconButton(onClick = onStart, modifier = Modifier.size(48.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color(0xFFFDF4E6), contentColor = Color(0xFF264566))) {
                    Icon(Icons.Default.PlayArrow, stringResource(Res.string.home_review_start))
                }
            }
        }
    }
}

@Composable
internal fun HomeEntryDivider() {
    HorizontalDivider(Modifier.padding(start = 68.dp, end = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

private enum class ShortcutGroup(val title: StringResource) {
    WATCH(Res.string.home_group_watch), READ(Res.string.home_group_read), PRACTICE(Res.string.home_group_practice),
}

private data class HomeShortcut(
    val icon: ImageVector,
    val label: String,
    val tint: Color,
    val details: String,
    val hint: StringResource,
    val group: ShortcutGroup,
    val onClick: () -> Unit,
)

@Composable
private fun homeShortcuts(
    language: LanguageSpec, headlineCount: Int, watch: () -> Unit, shadow: () -> Unit,
    news: () -> Unit, grammar: () -> Unit, resources: () -> Unit, exams: () -> Unit,
): List<HomeShortcut> {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .5f
    fun tone(day: Long, night: Long) = Color(if (dark) night else day)
    val languageLabel = languageName(language)
    return buildList {
        add(HomeShortcut(Icons.Default.PlayCircle, stringResource(Res.string.home_shortcut_videos),
            tone(0xFF365D9D, 0xFFBDD3FF), stringResource(Res.string.videos_home_support), Res.string.home_hint_videos, ShortcutGroup.WATCH, watch))
        add(HomeShortcut(Icons.Default.Mic, stringResource(Res.string.home_shortcut_shadow),
            tone(0xFF7248A5, 0xFFDEC4FF), stringResource(Res.string.shadow_home_support), Res.string.home_hint_shadow, ShortcutGroup.WATCH, shadow))
        add(HomeShortcut(Icons.Default.Newspaper, stringResource(Res.string.home_shortcut_news),
            tone(0xFF914D19, 0xFFFFD093),
            if (headlineCount > 0) pluralStringResource(Res.plurals.home_news_headlines, headlineCount, headlineCount.toString())
            else stringResource(Res.string.home_news_description, languageLabel), Res.string.home_hint_news, ShortcutGroup.READ, news))
        add(HomeShortcut(Icons.Default.Spellcheck, stringResource(Res.string.home_shortcut_grammar),
            colors.primary, stringResource(Res.string.grammar_entry_description, languageLabel), Res.string.home_hint_grammar, ShortcutGroup.PRACTICE, grammar))
        add(HomeShortcut(Icons.Default.CollectionsBookmark, stringResource(Res.string.resources_title),
            tone(0xFF80552D, 0xFFEDC698), stringResource(Res.string.resources_home_support), Res.string.home_hint_resources, ShortcutGroup.READ, resources))
        if (com.ziaee.zabankhan.datapack.LanguageDataPacks.hasExams(language.code)) {
            add(HomeShortcut(Icons.Default.School, stringResource(Res.string.exams_title),
                tone(0xFF963F60, 0xFFFFC0D9), stringResource(Res.string.exams_entry_description), Res.string.home_hint_exams, ShortcutGroup.PRACTICE, exams))
        }
    }
}

@Composable
internal fun HomeShortcuts(
    language: LanguageSpec, headlineCount: Int, watch: () -> Unit, shadow: () -> Unit,
    news: () -> Unit, grammar: () -> Unit, resources: () -> Unit, exams: () -> Unit,
) {
    val shortcuts = homeShortcuts(language, headlineCount, watch, shadow, news, grammar, resources, exams)
    Column(Modifier.tourTarget(TourTarget.EXPLORE), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        shortcuts.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                row.forEach { entry ->
                    EditorialCard(Modifier.weight(1f).fillMaxHeight(), onClick = entry.onClick) {
                        Column(Modifier.fillMaxWidth().heightIn(min = 60.dp).semantics {
                            contentDescription = entry.details
                        }.padding(horizontal = 4.dp, vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                            Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(entry.tint.copy(alpha = .13f)),
                                contentAlignment = Alignment.Center) {
                                Icon(entry.icon, null, Modifier.size(19.dp), tint = entry.tint)
                            }
                            Text(entry.label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

/** The same shortcuts for the guide view: grouped by what the learner wants to do, each with a line that says what it opens. */
@Composable
internal fun HomeShortcutGroups(
    language: LanguageSpec, headlineCount: Int, watch: () -> Unit, shadow: () -> Unit,
    news: () -> Unit, grammar: () -> Unit, resources: () -> Unit, exams: () -> Unit,
) {
    val groups = homeShortcuts(language, headlineCount, watch, shadow, news, grammar, resources, exams).groupBy { it.group }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ShortcutGroup.entries.forEach { group ->
            Column(if (group == ShortcutGroup.WATCH) Modifier.tourTarget(TourTarget.EXPLORE) else Modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(group.title), Modifier.padding(top = 6.dp, start = 4.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    groups[group].orEmpty().forEach { entry ->
                        EditorialCard(Modifier.weight(1f).fillMaxHeight(), onClick = entry.onClick) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(entry.tint.copy(alpha = .13f)), contentAlignment = Alignment.Center) {
                                    Icon(entry.icon, null, Modifier.size(20.dp), tint = entry.tint)
                                }
                                Text(entry.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(stringResource(entry.hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Copied from French Reader's ui/home/HomeComponents.kt; local images decode on both platforms. */
@Composable
internal fun DocumentThumbnail(doc: TextDocument, modifier: Modifier = Modifier, fallback: DrawableResource? = null) {
    val image by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, doc.imagePath) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            doc.imagePath?.let { saved ->
                runCatching {
                    val path = saved.toPath()
                    val local = if (path.isAbsolute) path else com.ziaee.zabankhan.pdf.AppFiles.filesDir.toPath() / path
                    loadImportImage(local.toString())
                }.getOrNull()
            }
        }
    }
    val shape = RoundedCornerShape(8.dp)
    Box(modifier = modifier.clip(shape), contentAlignment = Alignment.Center) {
        if (image != null) {
            androidx.compose.foundation.Image(
                bitmap = requireNotNull(image),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else if (fallback != null && doc.pdfPath == null) {
            Image(painterResource(fallback), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Box(
                modifier = Modifier.fillMaxSize().background(
                    if (doc.pdfPath != null) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
                ),
                contentAlignment = Alignment.Center
            ) {
                if (doc.pdfPath != null) {
                    Icon(Icons.Default.PictureAsPdf, contentDescription = null,
                        tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(26.dp))
                } else {
                    Box(
                        modifier = Modifier.size(width = 32.dp, height = 38.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(MaterialTheme.colorScheme.surface),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(4.dp)
                            .background(MaterialTheme.colorScheme.primary))
                        Icon(Icons.AutoMirrored.Filled.Article, contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(23.dp))
                    }
                }
            }
        }
        if (doc.pdfPath != null) {
            Text(
                text = "PDF",
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(MaterialTheme.colorScheme.error),
                color = MaterialTheme.colorScheme.onError,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
fun TextLevelBadge(level: String?, modifier: Modifier = Modifier) {
    MetadataBadge(
        text = level ?: stringResource(Res.string.text_level_unspecified), modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant.let { if (level == null) it.copy(alpha = 0.65f) else it },
    )
}

@Composable
internal fun HomeResumeCard(
    doc: TextDocument?, video: RecentVideo?, thumbnails: VideoThumbnailLoader,
    openText: (TextDocument) -> Unit, openVideo: (RecentVideo) -> Unit,
    pdfPageCount: suspend (TextDocument) -> Int,
) {
    val colors = MaterialTheme.colorScheme
    EditorialCard {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(4.dp).fillMaxHeight().background(
                if (colors.surface.luminance() > .5f) Color(0xFFA64C4F) else Color(0xFFCA8886),
            ))
            Column(Modifier.weight(1f)) {
                if (doc != null) {
                    val pages by produceState(0, doc.id, doc.pdfPath, doc.lastAccessedAtMs) {
                        value = if (doc.pdfPath == null) 0 else pdfPageCount(doc)
                    }
                    ContinueReadingRow(doc, pages) { openText(doc) }
                }
                if (doc != null && video != null) HorizontalDivider(color = colors.outlineVariant)
                if (video != null) ContinueWatchingRow(video, thumbnails) { openVideo(video) }
            }
        }
    }
}

@Composable
private fun ContinueReadingRow(doc: TextDocument, pdfPageCount: Int, onClick: () -> Unit) {
    val metrics = remember(doc.id, doc.body, doc.pdfPath, doc.lastOffset, pdfPageCount) {
        homeReadingMetrics(doc, pdfPageCount = pdfPageCount)
    }
    HomeResumeRow(stringResource(Res.string.home_continue_reading), onClick, thumbnail = {
        DocumentThumbnail(doc, Modifier.size(width = 59.dp, height = 48.dp),
            fallback = Res.drawable.lesson_pilot_a2_bibliotheque.takeIf { doc.lang == Languages.FRENCH.code })
    }) {
        HomeResumeTitle(
            stringResource(Res.string.home_resume_reading_short),
            doc.title,
            stringResource(Res.string.home_resume_percent, formatReaderNumber(metrics.progressPercent)),
        )
    }
}

internal fun videoResumeTime(positionMs: Long): String {
    val seconds = positionMs.coerceAtLeast(0) / 1000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

@Composable
private fun ContinueWatchingRow(video: RecentVideo, thumbnails: VideoThumbnailLoader, onClick: () -> Unit) {
    HomeResumeRow(stringResource(Res.string.home_continue_watching), onClick, thumbnail = {
        VideoThumbnail(Modifier.width(59.dp), thumbnails, video.videoId)
    }) {
        HomeResumeTitle(
            stringResource(Res.string.home_resume_watching_short),
            video.title.ifBlank { video.videoId },
            videoResumeTime(video.positionMs),
        )
    }
}

@Composable
private fun HomeResumeRow(
    label: String, onClick: () -> Unit, thumbnail: @Composable () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        thumbnail()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun HomeResumeTitle(label: String, title: String, status: String) {
    val caption = MaterialTheme.typography.labelSmall
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), style = caption, color = muted)
        Text(status, style = caption.merge(contentStyle(status)), color = muted, maxLines = 1)
    }
    Text(title, Modifier.fillMaxWidth(), style = editorialStyle(title).copy(fontSize = 15.sp, lineHeight = 20.sp),
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun NewsStatus(hasPartialError: Boolean, isEmptyError: Boolean, onRetry: () -> Unit) {
    if (hasPartialError || isEmptyError) {
        Text(stringResource(if (isEmptyError) Res.string.home_news_empty_error else Res.string.home_news_partial_error),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        TextButton(onClick = onRetry) { Text(stringResource(Res.string.retry)) }
    }
}

/** French Reader adds a 56dp article image when the feed has one; without a network image loader the row is text-only. */
@Composable
internal fun NewsHeadlineRow(headline: Headline, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Text(headline.source.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(headline.item.title, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium.merge(contentStyle(headline.item.title)),
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun NewsCardImage(image: androidx.compose.ui.graphics.ImageBitmap?, modifier: Modifier = Modifier) {
    Box(modifier.background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
        if (image != null) androidx.compose.foundation.Image(image, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
        else Icon(Icons.AutoMirrored.Filled.Article, contentDescription = stringResource(Res.string.home_news_image_unavailable),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
