package com.ziaee.zabankhan.learning

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.datapack.LanguageDataPacks
import com.ziaee.zabankhan.grammar.GrammarNote
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.EditorialTopAppBar
import com.ziaee.zabankhan.ui.MetadataBadge
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import com.ziaee.zabankhan.ui.reader.lessonHeadingGap
import com.ziaee.zabankhan.ui.reader.lessonHeadingStyle
import com.ziaee.zabankhan.ui.reader.lessonIconSize
import com.ziaee.zabankhan.ui.theme.appFontFamily
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource

/** Practice, vocabulary saving, and related grammar after the last block of a lesson. */
@Composable
internal fun LessonEndPanel(
    lesson: DialoguePreviewLesson,
    savedWords: Int,
    practice: () -> Unit,
    saveWords: () -> Unit,
    openGrammarNote: ((String) -> Unit)?,
) {
    val total = lesson.vocabulary.size
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider(Modifier.padding(bottom = 8.dp))
        Button(practice, Modifier.fillMaxWidth()) { Text(stringResource(Res.string.learn_practice_questions)) }
        OutlinedButton(saveWords, Modifier.fillMaxWidth(), enabled = savedWords < total) {
            Text(stringResource(if (savedWords < total) Res.string.learn_add_lesson_words else Res.string.learn_words_all_added))
        }
        Text(
            stringResource(Res.string.learn_words_saved_count, formatReaderNumber(savedWords), formatReaderNumber(total)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (openGrammarNote != null) {
            val noteIds = lesson.linkedGrammarNotes
            if (noteIds.isNotEmpty()) RelatedGrammarCard(lesson.targetLanguage, noteIds, openGrammarNote)
        }
    }
}

@Composable
private fun RelatedGrammarCard(language: String, noteIds: List<String>, openNote: (String) -> Unit) {
    val notes by key(language, noteIds) {
        produceState(emptyList<GrammarNote>()) {
            value = try {
                val catalog = LanguageDataPacks.load(language)?.grammar.orEmpty().associateBy { it.id }
                noteIds.mapNotNull(catalog::get)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
    if (notes.isEmpty()) return

    val colors = MaterialTheme.colorScheme
    EditorialCard(Modifier.padding(top = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(lessonHeadingGap),
        ) {
            Box(
                Modifier.size(lessonIconSize).background(colors.primary.copy(alpha = 0.12f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.School, null, Modifier.size(18.dp), tint = colors.primary)
            }
            Text(
                stringResource(Res.string.learn_related_grammar),
                Modifier.semantics { heading() },
                style = lessonHeadingStyle(1f),
            )
        }
        notes.forEach { note ->
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant)
            val description = stringResource(
                Res.string.learn_related_grammar_note_description, note.level, note.titleLearning, note.titleFa,
            )
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { openNote(note.id) }
                    .semantics { contentDescription = description }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MetadataBadge(note.level, Modifier.clearAndSetSemantics {})
                Column(
                    Modifier.weight(1f).clearAndSetSemantics {},
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        note.titleLearning,
                        Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Start,
                        style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Ltr),
                    )
                    Text(
                        isolateLtrRuns(note.titleFa),
                        Modifier.fillMaxWidth(),
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Start,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = appFontFamily(),
                            textDirection = TextDirection.Rtl,
                        ),
                    )
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
            }
        }
    }
}

/** Number of [lesson] words already present in the saved vocabulary [saved] (lower-cased words). */
internal fun savedLessonWords(lesson: DialoguePreviewLesson, saved: Set<String>) =
    lesson.vocabulary.count { it.french.lowercase() in saved }

/**
 * Questions of one lesson, or the recap of one unit when [recap] is set; [id] is the lesson or unit id.
 * "Next" walks the study order: lesson, next lesson, ..., unit recap, first lesson of the next unit.
 */
@Composable
internal fun DialogueQuestionsRoute(
    language: String,
    level: String,
    id: String,
    recap: Boolean,
    meaningLocale: String,
    record: (Int) -> Unit,
    back: () -> Unit,
    openLesson: (DialoguePreviewLesson) -> Unit,
    openRecap: (DialoguePreviewUnit) -> Unit,
) {
    val result by produceState<Result<DialoguePreviewBundle>?>(null, language, level) {
        value = try {
            Result.success(loadDialogueBundle(language, level))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        }
    }
    val bundle = result?.getOrNull()
    val lesson = if (recap) null else bundle?.forLanguage(language)?.firstOrNull { it.id == id }
    val unit = bundle?.units?.firstOrNull { it.id == if (recap) id else lesson?.unitId }
    val inUnit = if (unit == null) emptyList() else bundle?.lessonsIn(language, unit.id).orEmpty()
    if (bundle == null || unit == null || inUnit.isEmpty()) {
        Column(Modifier.fillMaxSize()) {
            EditorialTopAppBar("", back)
            if (result == null) CircularProgressIndicator() else Text(stringResource(Res.string.learn_dialogue_error))
        }
        return
    }
    if (lesson != null) {
        val following = inUnit.getOrNull(inUnit.indexOfFirst { it.id == lesson.id } + 1)
        DialogueQuestionsScreen(
            lesson.id, lesson.titleFr, lesson.questions, record, back, meaningLocale,
            next = { if (following != null) openLesson(following) else openRecap(unit) },
            nextLabel = if (following != null) Res.string.learn_next_lesson else Res.string.learn_unit_recap,
        )
    } else {
        val following = nextLessonAfter(bundle.orderedLessons(language, level), inUnit.last().id)
        DialogueQuestionsScreen(
            "recap:${unit.id}", unit.titleFr, inUnit.flatMap { it.questions }, record, back, meaningLocale,
            next = following?.let { target -> { openLesson(target) } },
        )
    }
}
