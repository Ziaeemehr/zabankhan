package com.ziaee.zabankhan.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.datapack.LanguageDataPacks
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialTopAppBar
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource

/** Shown after the last block of an open lesson: two equal full-width actions, stacked. */
@Composable
internal fun LessonEndPanel(
    lesson: DialoguePreviewLesson,
    savedWords: Int,
    practice: () -> Unit,
    saveWords: () -> Unit,
    openGrammarNote: ((String) -> Unit)?,
) {
    val notes = if (openGrammarNote == null) emptyList() else lesson.linkedGrammarNotes
    val titles by produceState(emptyMap<String, String>(), lesson.targetLanguage) {
        value = LanguageDataPacks.load(lesson.targetLanguage)?.grammar.orEmpty().associate { it.id to it.titleLearning }
    }
    val total = lesson.vocabulary.size
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider(Modifier.padding(bottom = 8.dp))
        Button(practice, Modifier.fillMaxWidth()) { Text(stringResource(Res.string.learn_practice_questions)) }
        OutlinedButton(saveWords, Modifier.fillMaxWidth(), enabled = savedWords < total) {
            Text(stringResource(if (savedWords < total) Res.string.learn_add_lesson_words else Res.string.learn_words_all_added))
        }
        notes.forEach { noteId ->
            OutlinedButton({ openGrammarNote?.invoke(noteId) }, Modifier.fillMaxWidth()) {
                val title = titles[noteId]
                Text(stringResource(Res.string.learn_related_grammar) + if (notes.size > 1 && title != null) ": $title" else "")
            }
        }
        Text(
            stringResource(Res.string.learn_words_saved_count, formatReaderNumber(savedWords), formatReaderNumber(total)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
