package com.ziaee.zabankhan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.data.TextDocument
import com.ziaee.zabankhan.learning.AlphabetHero
import com.ziaee.zabankhan.learning.AlphabetLesson
import com.ziaee.zabankhan.learning.LessonCoverImage
import com.ziaee.zabankhan.learning.alphabetNavy
import com.ziaee.zabankhan.learning.alphabetYellow
import com.ziaee.zabankhan.learning.loadDialogueBundle
import com.ziaee.zabankhan.plan.LESSON_MINUTES
import com.ziaee.zabankhan.plan.MinimizeButton
import com.ziaee.zabankhan.plan.NextStep
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import com.ziaee.zabankhan.ui.theme.editorialStyle
import com.ziaee.zabankhan.watch.RecentVideo
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource

/** The first card of the guide view: one thing to do now, with one large button. */
@Composable
internal fun NextStepCard(
    step: NextStep, language: String, level: String?, alphabet: AlphabetLesson?, text: TextDocument?, video: RecentVideo?,
    secondary: Pair<String, () -> Unit>?, minimize: (() -> Unit)?, start: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val yellow = step == NextStep.Alphabet
    val ink = if (yellow) alphabetNavy else colors.onPrimaryContainer
    EditorialCard(Modifier.tourTarget(TourTarget.NEXT), containerColor = if (yellow) alphabetYellow else colors.primaryContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(stringResource(Res.string.next_step), Modifier.semantics { heading() }, style = MaterialTheme.typography.labelLarge, color = ink.copy(alpha = .85f))
                    val title = nextTitle(step, text, video)
                    Text(title, Modifier.fillMaxWidth(), style = editorialStyle(title).merge(MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)).merge(contentStyle(title)),
                        color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(nextDetail(step, level), style = MaterialTheme.typography.bodyMedium, color = ink.copy(alpha = .9f))
                }
                if (minimize != null) MinimizeButton(minimize) else NextPicture(step, language, level, alphabet, ink)
            }
            Button(start, Modifier.fillMaxWidth().heightIn(min = 52.dp),
                colors = if (yellow) ButtonDefaults.buttonColors(containerColor = alphabetNavy, contentColor = Color.White) else ButtonDefaults.buttonColors()) {
                Icon(Icons.Default.PlayArrow, null, Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(nextAction(step), style = MaterialTheme.typography.titleSmall)
            }
            secondary?.let { (label, action) ->
                TextButton(action, Modifier.fillMaxWidth().heightIn(min = 48.dp), colors = ButtonDefaults.textButtonColors(contentColor = ink)) { Text(label) }
            }
        }
    }
}

@Composable
private fun nextTitle(step: NextStep, text: TextDocument?, video: RecentVideo?): String = when (step) {
    NextStep.ChooseLevel -> stringResource(Res.string.next_level_title)
    NextStep.Alphabet -> stringResource(Res.string.alphabet_title)
    is NextStep.Lesson -> step.lesson.title
    is NextStep.Reading -> text?.title ?: stringResource(Res.string.plan_reading_title)
    is NextStep.Video -> step.video?.title ?: stringResource(Res.string.plan_video_generic)
    is NextStep.Review -> stringResource(Res.string.home_section_daily_review)
    NextStep.ContinueText -> text?.title.orEmpty()
    NextStep.ContinueVideo -> video?.let { it.title.ifBlank { it.videoId } }.orEmpty()
    NextStep.Library -> stringResource(Res.string.next_library_title)
}

@Composable
private fun nextDetail(step: NextStep, level: String?): String = when (step) {
    NextStep.ChooseLevel -> stringResource(Res.string.plan_setup_text)
    NextStep.Alphabet -> stringResource(Res.string.next_alphabet_text)
    is NextStep.Lesson -> stringResource(Res.string.plan_lesson_meta, level.orEmpty(), formatReaderNumber(LESSON_MINUTES))
    is NextStep.Reading -> stringResource(Res.string.plan_reading_meta, formatReaderNumber(step.minutes))
    is NextStep.Video -> step.video?.channel ?: stringResource(Res.string.next_video_text)
    is NextStep.Review -> stringResource(Res.string.home_review_cards_short, formatReaderNumber(step.cards))
    NextStep.ContinueText -> stringResource(Res.string.home_continue_reading)
    NextStep.ContinueVideo -> stringResource(Res.string.home_continue_watching)
    NextStep.Library -> stringResource(Res.string.next_library_text)
}

@Composable
private fun nextAction(step: NextStep): String = stringResource(when (step) {
    NextStep.ChooseLevel -> Res.string.plan_setup_button
    NextStep.Alphabet, is NextStep.Lesson, is NextStep.Reading, is NextStep.Video -> Res.string.next_start
    is NextStep.Review -> Res.string.home_review_start
    NextStep.ContinueText, NextStep.ContinueVideo -> Res.string.next_continue
    NextStep.Library -> Res.string.next_library_button
})

@Composable
private fun NextPicture(step: NextStep, language: String, level: String?, alphabet: AlphabetLesson?, ink: Color) {
    val shape = RoundedCornerShape(16.dp)
    if (step == NextStep.Alphabet && alphabet != null) {
        AlphabetHero(alphabet, Modifier.size(width = 96.dp, height = 92.dp), count = 1)
        return
    }
    val icon: ImageVector = when (step) {
        NextStep.ChooseLevel -> Icons.Default.Tune
        NextStep.Alphabet, is NextStep.Lesson -> Icons.Default.School
        is NextStep.Reading, NextStep.ContinueText -> Icons.AutoMirrored.Filled.MenuBook
        is NextStep.Video, NextStep.ContinueVideo -> Icons.Default.PlayCircle
        is NextStep.Review -> Icons.Default.Style
        NextStep.Library -> Icons.AutoMirrored.Filled.LibraryBooks
    }
    val lesson = (step as? NextStep.Lesson)?.lesson
    val cover by produceState<String?>(null, language, level, lesson?.id) {
        value = if (lesson == null || level == null) null else try {
            loadDialogueBundle(language, level).lessons.firstOrNull { it.id == lesson.id }?.cover
        } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { null }
    }
    Box(Modifier.size(84.dp).clip(shape).background(ink.copy(alpha = .1f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(36.dp), tint = ink)
        if (cover != null) LessonCoverImage(cover, Modifier.fillMaxSize(), showPlaceholder = false)
    }
}
