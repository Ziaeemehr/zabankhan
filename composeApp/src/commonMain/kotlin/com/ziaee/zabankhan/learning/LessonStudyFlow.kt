package com.ziaee.zabankhan.learning

import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.datapack.LanguageDataPacks
import com.ziaee.zabankhan.grammar.GrammarNote
import com.ziaee.zabankhan.grammar.GrammarPoster
import com.ziaee.zabankhan.grammar.PosterImage
import com.ziaee.zabankhan.grammar.PosterViewer
import com.ziaee.zabankhan.grammar.PosterThumbnail
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.DictionarySearchScreen
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.EditorialTopAppBar
import com.ziaee.zabankhan.ui.MetadataBadge
import com.ziaee.zabankhan.ui.contentStyle
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import com.ziaee.zabankhan.ui.reader.lessonHeadingGap
import com.ziaee.zabankhan.ui.reader.lessonHeadingStyle
import com.ziaee.zabankhan.ui.reader.lessonIconSize
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.lang.normalizeVocabWord
import com.ziaee.zabankhan.ui.theme.appFontFamily
import com.ziaee.zabankhan.watch.VideoCatalog
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import com.ziaee.zabankhan.watch.YoutubeUrl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.ziaee.zabankhan.translate.llm.LlmError
import org.jetbrains.compose.resources.stringResource

/** Practice, vocabulary saving, and related grammar after the last block of a lesson. */
@Composable
internal fun LessonEndPanel(
    lesson: DialoguePreviewLesson,
    savedWords: Int,
    canFillExamples: Boolean,
    practice: (() -> Unit)?,
    saveWords: () -> Unit,
    openGrammarNote: ((String) -> Unit)?,
    openVideo: (String) -> Unit = {},
    listening: (() -> Unit)? = null,
    writing: (() -> Unit)? = null,
    meaningLocale: String = "fa",
    resumePractice: Boolean = false,
    aiFeedback: (suspend (String) -> String)? = null,
) {
    val total = lesson.vocabulary.size
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HorizontalDivider(Modifier.padding(bottom = 8.dp))
        if (practice != null) Button(practice, Modifier.fillMaxWidth()) {
            Text(stringResource(if (resumePractice) Res.string.learn_resume_questions else Res.string.learn_practice_questions))
        }
        if (lesson.study != null && listening != null) {
            OutlinedButton(listening, Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.learn_practice_listening))
            }
        }
        LessonProductionCard(lesson, meaningLocale, writing, aiFeedback)
        OutlinedButton(saveWords, Modifier.fillMaxWidth(), enabled = savedWords < total || canFillExamples) {
            Text(stringResource(when {
                savedWords < total -> Res.string.learn_add_lesson_words
                canFillExamples -> Res.string.learn_fill_card_examples
                else -> Res.string.learn_words_all_added
            }))
        }
        Text(
            stringResource(Res.string.learn_words_saved_count, formatReaderNumber(savedWords), formatReaderNumber(total)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (openGrammarNote != null) {
            val noteIds = lesson.suggestedGrammarNotes
            if (noteIds.isNotEmpty()) RelatedGrammarCard(lesson.targetLanguage, noteIds, openGrammarNote)
        }
        KeepLearningCard(lesson, openVideo = openVideo)
    }
}

@Composable
private fun LessonProductionCard(lesson: DialoguePreviewLesson, meaningLocale: String, writing: (() -> Unit)?, aiFeedback: (suspend (String) -> String)?) {
    val study = lesson.study
    val colors = MaterialTheme.colorScheme
    EditorialCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (study != null && writing != null) {
                val task = study.production
                Text(
                    stringResource(Res.string.learn_lesson_writing),
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    task.promptFr,
                    Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodyMedium.merge(contentStyle(task.promptFr)),
                )
                if (meaningLocale.substringBefore('-') == "fa") {
                    val support = "\u200F" + isolateLtrRuns(task.promptFa)
                    Text(
                        support,
                        Modifier.fillMaxWidth(),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall.merge(contentStyle(support)),
                    )
                }
                OutlinedButton(writing, Modifier.fillMaxWidth()) {
                    Text(stringResource(Res.string.learn_open_lesson_writing))
                }
                HorizontalDivider(color = colors.outlineVariant)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    stringResource(Res.string.learn_retell_title),
                    Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    stringResource(if (study?.readingText == null) Res.string.learn_retell_dialogue else Res.string.learn_retell_reading),
                    style = MaterialTheme.typography.bodyMedium,
                )
                listOf(Res.string.learn_retell_main_idea, Res.string.learn_retell_detail, Res.string.learn_retell_rephrase).forEach { step ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("•", Modifier.clearAndSetSemantics {}, color = colors.primary)
                        Text(stringResource(step), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                var guideOpen by remember { mutableStateOf(false) }
                var copied by remember { mutableStateOf(false) }
                var retelling by remember { mutableStateOf("") }
                var feedback by remember { mutableStateOf<String?>(null) }
                var feedbackError by remember { mutableStateOf<String?>(null) }
                var busy by remember { mutableStateOf(false) }
                val missingKeyText = stringResource(Res.string.learn_retell_missing_key)
                val errorText = stringResource(Res.string.learn_retell_error, "")
                val clipboard = LocalClipboardManager.current
                val scope = rememberCoroutineScope()
                TextButton(onClick = { guideOpen = !guideOpen }) {
                    Text(stringResource(if (guideOpen) Res.string.learn_retell_guide_hide else Res.string.learn_retell_guide_show))
                }
                if (guideOpen) Text(stringResource(Res.string.learn_retell_guide), style = MaterialTheme.typography.bodySmall)
                @Suppress("DEPRECATION")
                OutlinedButton(onClick = {
                    clipboard.setText(AnnotatedString(retellPrompt(lesson, meaningLocale)))
                    copied = true
                }) { Text(stringResource(if (copied) Res.string.learn_retell_copied else Res.string.learn_retell_copy_prompt)) }
                if (aiFeedback != null) {
                    OutlinedTextField(
                        retelling, { retelling = it }, Modifier.fillMaxWidth(),
                        label = { Text(stringResource(Res.string.learn_retell_your_answer)) },
                        textStyle = MaterialTheme.typography.bodyLarge.merge(contentStyle(retelling)),
                        minLines = 3,
                    )
                    Button(onClick = {
                        scope.launch {
                            busy = true
                            feedbackError = null
                            feedback = null
                            try { feedback = aiFeedback(retelling) }
                            catch (cancelled: CancellationException) { throw cancelled }
                            catch (error: LlmError) {
                                feedbackError = if (error.kind == LlmError.Kind.MISSING_KEY) missingKeyText
                                else errorText + error.kind.name
                            } catch (_: Exception) {
                                feedbackError = errorText + LlmError.Kind.BAD_RESPONSE.name
                            } finally { busy = false }
                        }
                    }, enabled = retelling.isNotBlank() && !busy) {
                        Text(stringResource(if (busy) Res.string.learn_retell_loading else Res.string.learn_retell_get_feedback))
                    }
                    feedback?.let { Text(it, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(it))) }
                    feedbackError?.let { Text(it, color = colors.error) }
                }
            }
        }
    }
}

@Composable
internal fun RelatedGrammarCard(language: String, noteIds: List<String>, openNote: (String) -> Unit, lessonColors: InteractiveLessonColors? = null) {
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
    androidx.compose.material3.Card(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = lessonColors?.card ?: colors.surfaceVariant),
    ) {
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
                color = lessonColors?.ink ?: colors.onSurface,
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

@Composable
internal fun KeepLearningCard(lesson: DialoguePreviewLesson, lessonColors: InteractiveLessonColors? = null, openVideo: (String) -> Unit) {
    val items by key(lesson.id) {
        produceState(emptyList<KeepCandidate>()) {
            value = try {
                suspend fun read(path: String) = Res.readBytes("files/learning/$path").decodeToString()
                val curated = (LocalLearningResources.fromJson(read("resources.json")).entries(lesson.targetLanguage) +
                    LocalLearningResources.fromJson(read("suggested-links.json")).entries(lesson.targetLanguage)).map { it.toItem() }
                val channel = Languages.byCode(lesson.targetLanguage)?.channelCatalogFile?.let { parseChannelCatalog(read(it)) } ?: emptyList()
                val keepItems = parseKeepItems(read("keep-items.json"), lesson.targetLanguage)
                keepLearning(lesson, (curated + channel).mapNotNull { it.toKeepCandidate() } + keepItems)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
    if (items.isEmpty()) return

    val colors = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    androidx.compose.material3.Card(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = lessonColors?.card ?: colors.surfaceVariant),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(lessonHeadingGap),
        ) {
            Box(
                Modifier.size(lessonIconSize).background(colors.primary.copy(alpha = 0.12f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.PlayCircle, null, Modifier.size(18.dp), tint = colors.primary)
            }
            Text(
                stringResource(Res.string.learn_keep_learning),
                Modifier.semantics { heading() },
                style = lessonHeadingStyle(1f),
                color = lessonColors?.ink ?: colors.onSurface,
            )
        }
        items.forEach { item ->
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant)
            val videoId = if (item.kind == KeepKind.VIDEO) YoutubeUrl.videoId(item.url) else null
            val why = item.whyFa ?: stringResource(keepWhyDefault(item.kind))
            val hint = if (item.showTelegramPdfHint) stringResource(Res.string.learn_keep_telegram_pdf_hint) else null
            val open = stringResource(Res.string.learn_keep_open, item.title)
            val description = if (hint == null) "$open. $why" else "$open. ${why.trimEnd('.')}. $hint"
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { if (videoId != null) openVideo(videoId) else runCatching { uriHandler.openUri(item.url) } }
                    .semantics { contentDescription = description }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(keepIcon(item.kind), null, Modifier.size(22.dp).clearAndSetSemantics {}, tint = colors.primary)
                Column(
                    Modifier.weight(1f).clearAndSetSemantics {},
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        item.title,
                        Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Start,
                        style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Ltr),
                    )
                    Text(
                        isolateLtrRuns(why),
                        Modifier.fillMaxWidth(),
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Start,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = appFontFamily(),
                            textDirection = TextDirection.Rtl,
                        ),
                    )
                    if (hint != null) {
                        Text(
                            hint,
                            Modifier.fillMaxWidth(),
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Start,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = appFontFamily(),
                                textDirection = TextDirection.Content,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (videoId != null) Icon(Icons.Default.PlayCircle, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                else Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
            }
        }
    }
}

private fun keepIcon(kind: KeepKind) = when (kind) {
    KeepKind.VIDEO -> Icons.Default.PlayCircle
    KeepKind.TELEGRAM -> Icons.AutoMirrored.Filled.Send
    KeepKind.WEBSITE -> Icons.Default.Language
    KeepKind.READING -> Icons.Default.MenuBook
    KeepKind.PODCAST -> Icons.Default.Headphones
}

private fun keepWhyDefault(kind: KeepKind): StringResource = when (kind) {
    KeepKind.VIDEO -> Res.string.learn_keep_why_video
    KeepKind.TELEGRAM -> Res.string.learn_keep_why_telegram
    KeepKind.WEBSITE -> Res.string.learn_keep_why_website
    KeepKind.READING -> Res.string.learn_keep_why_reading
    KeepKind.PODCAST -> Res.string.learn_keep_why_podcast
}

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
    vm: AppViewModel,
    settings: com.ziaee.zabankhan.data.AppSettings,
    back: () -> Unit,
    openLesson: (DialoguePreviewLesson) -> Unit,
    openRecap: (DialoguePreviewUnit) -> Unit,
    promptsOnly: Boolean = false,
    openGrammarNote: ((String) -> Unit)? = null,
    openLessonText: (DialoguePreviewLesson) -> Unit = openLesson,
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
    val access = learningAccess(vm, bundle, language, level)
    if (access != null && if (lesson != null) lesson.id !in access.lessons else unit.id !in access.recaps) {
        LockedLearningScreen(lesson?.titleFr ?: unit.titleFr, back)
        return
    }
    if (lesson != null) {
        val lessonAnswers = vm.container.settings.lessonAnswers
        val draft = if (promptsOnly) null else {
            val draftResult by produceState<Result<LessonQuestionDraft>?>(null, language, level, lesson.id, lessonAnswers) {
                value = try {
                    Result.success(lessonAnswers.readDraft(language, level, lesson.id))
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Result.failure(error)
                }
            }
            val restored = draftResult?.getOrNull()
            if (restored == null) {
                Column(Modifier.fillMaxSize()) {
                    EditorialTopAppBar(lesson.titleFr, back)
                    if (draftResult == null) CircularProgressIndicator() else Text(stringResource(Res.string.learn_dialogue_error))
                }
                return
            }
            restored
        }
        val following = inUnit.getOrNull(inUnit.indexOfFirst { it.id == lesson.id } + 1)
        val next = { if (following != null) openLesson(following) else openRecap(unit) }
        val nextLabel = if (following != null) Res.string.learn_next_lesson else Res.string.learn_unit_recap
        val requirePass = true
        if (draft != null && lesson.isInteractive()) {
            InteractiveLessonScreen(
                lesson = lesson,
                meaningLocale = meaningLocale,
                draft = draft,
                feedbackPrefs = vm.container.settings.lessonFeedback,
                speechRate = settings.speechRate,
                dictionary = { close -> DictionarySearchScreen(vm, settings, close, showClose = true) },
                runAction = vm::action,
                savePractice = { lessonAnswers.saveDraft(language, level, lesson.id, it) },
                finishPractice = { lessonAnswers.finishPractice(language, level, lesson.id, it) },
                back = back,
                openLessonText = { openLessonText(lesson) },
                next = next,
                nextLabel = nextLabel,
                requirePass = requirePass,
                retellPage = { close ->
                    RetellScreen(lesson, meaningLocale, close) { answer ->
                        val appSettings = vm.settings.value ?: throw LlmError(LlmError.Kind.MISSING_KEY)
                        vm.container.retellFeedback(appSettings, retellPrompt(lesson, meaningLocale), answer)
                    }
                },
                resourcesPage = { close -> InteractiveLessonResourcesPage(
                    lesson, vm, meaningLocale, interactiveLessonColors(),
                    openGrammarNote = openGrammarNote.takeIf { LanguageDataPacks.available(lesson.targetLanguage) },
                    back = close,
                ) },
            )
            return
        }
        DialogueQuestionsScreen(
            lesson.id, lesson.titleFr, lesson.questions,
            { lessonAnswers.finishPractice(language, level, lesson.id, it) },
            back, meaningLocale, language, vm, settings,
            next = next,
            nextLabel = nextLabel,
            practice = draft,
            savePractice = { lessonAnswers.saveDraft(language, level, lesson.id, it) },
            cover = lesson.cover,
            requirePass = requirePass,
            promptsOnly = promptsOnly,
        )
    } else {
        val following = nextLessonAfter(bundle.orderedLessons(language, level), inUnit.last().id)
        val units = bundle.unitsFor(language, level)
        val middleCount = levelAssessmentQuestions(bundle, language, level, midcourse = true).size
        val middleScore by vm.container.settings.recapAnswers.best.collectAsState(emptyMap())
        val options by vm.container.settings.lessonFeedback.options.collectAsState(LessonFeedbackOptions())
        val canContinue = options.unlockLessons || units.getOrNull((units.size + 1) / 2 - 1)?.id != unit.id ||
            (middleScore[levelAssessmentScoreKey(language, level, midcourse = true)] ?: 0) >= middleCount
        val questions = unitReviewQuestions(bundle, language, unit)
        val scoreKey = unitReviewScoreKey(language, unit.id)
        DialogueQuestionsScreen(
            scoreKey, unit.titleFr, questions, { vm.container.settings.recapAnswers.record(scoreKey, it) },
            back, meaningLocale, language, vm, settings,
            next = following?.takeIf { canContinue }?.let { target -> { openLesson(target) } },
            requirePass = true,
        )
    }
}

@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
private fun InteractiveLessonResourcesPage(
    lesson: DialoguePreviewLesson,
    vm: AppViewModel,
    meaningLocale: String,
    colors: InteractiveLessonColors,
    openGrammarNote: ((String) -> Unit)?,
    back: () -> Unit,
) {
    val language = requireNotNull(Languages.byCode(lesson.targetLanguage))
    val container = vm.container
    val savedWords by remember(container, language) { container.vocab.observeAll(language.code) }
        .collectAsState(emptyList())
    val savedByWord = remember(savedWords, language) {
        savedWords.groupBy { normalizeVocabWord(it.word, language) }
    }
    var selectedPoster by remember { mutableStateOf<GrammarPoster?>(null) }
    val posters by produceState(emptyList<GrammarPoster>(), lesson.targetLanguage, lesson.suggestedGrammarNotes) {
        value = LanguageDataPacks.load(lesson.targetLanguage)?.posters.orEmpty()
            .filter { poster -> poster.notes.any { it in lesson.suggestedGrammarNotes } }
            .filter { poster -> loadLearningImage(poster.file) != null }
    }
    androidx.compose.ui.backhandler.BackHandler(selectedPoster != null) { selectedPoster = null }
    selectedPoster?.let { poster ->
        PosterViewer(poster.file, if (meaningLocale.substringBefore('-') == "fa") poster.titleFa else poster.titleLearning) { selectedPoster = null }
        return
    }
    val uriHandler = LocalUriHandler.current
    Column(Modifier.fillMaxSize().background(colors.page)) {
        LessonSubpageTopBar(stringResource(Res.string.learn_resources_tile_title), back, colors)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            val savedCount = lesson.vocabulary.count { normalizeVocabWord(it.french, language) in savedByWord }
            val canFill = lesson.vocabulary.any { pair -> savedByWord[normalizeVocabWord(pair.french, language)]?.singleOrNull()?.canFillLessonExample(pair) == true }
            Button(onClick = { vm.action { saveLessonVocabulary(container.database, lesson, getString(Res.string.learn_vocabulary_deck_name, lesson.level)) } }, Modifier.fillMaxWidth().height(56.dp), enabled = savedCount < lesson.vocabulary.size || canFill, colors = ButtonDefaults.buttonColors(disabledContainerColor = colors.disabled, disabledContentColor = colors.ink)) {
                Text(stringResource(if (savedCount < lesson.vocabulary.size) Res.string.learn_add_lesson_words else if (canFill) Res.string.learn_fill_card_examples else Res.string.learn_words_all_added))
            }
            Text(stringResource(Res.string.learn_words_saved_count, formatReaderNumber(savedCount), formatReaderNumber(lesson.vocabulary.size)), color = colors.secondary, style = MaterialTheme.typography.bodySmall)
            openGrammarNote?.let { RelatedGrammarCard(lesson.targetLanguage, lesson.suggestedGrammarNotes, it, colors) }
            if (posters.isNotEmpty()) {
                Text(stringResource(Res.string.grammar_posters), color = colors.ink, style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    posters.forEach { poster ->
                        val posterTitle = if (meaningLocale.substringBefore('-') == "fa") poster.titleFa else poster.titleLearning
                        key(poster.id) {
                            Column(Modifier.fillMaxWidth(.48f).clip(RoundedCornerShape(14.dp)).background(colors.card).clickable { selectedPoster = poster }.padding(8.dp)) {
                                PosterThumbnail(poster.file, posterTitle, Modifier.clip(RoundedCornerShape(10.dp)))
                                Text(posterTitle, Modifier.padding(top = 6.dp), color = colors.ink, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
            KeepLearningCard(lesson, colors) { runCatching { uriHandler.openUri(YoutubeUrl.watchUrl(it)) } }
        }
    }
}

@Composable
internal fun DialogueAssessmentRoute(
    language: String,
    level: String,
    meaningLocale: String,
    vm: AppViewModel,
    settings: com.ziaee.zabankhan.data.AppSettings,
    record: suspend (String, Int) -> Unit,
    back: () -> Unit,
    midcourse: Boolean = false,
) {
    val result by produceState<Result<DialoguePreviewBundle>?>(null, language, level) {
        value = try { Result.success(loadDialogueBundle(language, level)) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { Result.failure(error) }
    }
    val bundle = result?.getOrNull()
    val questions = bundle?.let { levelAssessmentQuestions(it, language, level, midcourse) }.orEmpty()
    val access = learningAccess(vm, bundle, language, level)
    when {
        result == null -> Column(Modifier.fillMaxSize()) { EditorialTopAppBar(level, back); CircularProgressIndicator() }
        bundle == null || questions.isEmpty() -> Column(Modifier.fillMaxSize()) {
            EditorialTopAppBar(level, back)
            Text(stringResource(Res.string.learn_assessment_unavailable))
        }
        access != null && !(if (midcourse) access.midcourse else access.finalAssessment) -> LockedLearningScreen(level, back)
        else -> {
            val key = levelAssessmentScoreKey(language, level, midcourse)
            DialogueQuestionsScreen(
                key, "$level · ${stringResource(if (midcourse) Res.string.learn_midcourse_assessment else Res.string.learn_level_assessment)}", questions,
                { record(key, it) }, back, meaningLocale, language, vm, settings,
            )
        }
    }
}

@Composable
internal fun DialogueSkillsRoute(
    language: String,
    level: String,
    id: String,
    vm: AppViewModel,
    speechRate: Float,
    back: () -> Unit,
    writingOnly: Boolean = false,
) {
    val result by produceState<Result<DialoguePreviewBundle>?>(null, language, level) {
        value = try { Result.success(loadDialogueBundle(language, level)) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { Result.failure(error) }
    }
    val bundle = result?.getOrNull()
    val lesson = bundle?.forLanguage(language)?.firstOrNull { it.id == id }
    when {
        result == null -> Column(Modifier.fillMaxSize()) { EditorialTopAppBar("", back); CircularProgressIndicator() }
        lesson == null -> Column(Modifier.fillMaxSize()) { EditorialTopAppBar("", back); Text(stringResource(Res.string.learn_dialogue_error)) }
        else -> LessonSkillsScreen(
            lesson,
            lesson.study?.reviewOf.orEmpty().mapNotNull { previous -> requireNotNull(bundle).forLanguage(language).firstOrNull { it.id == previous }?.titleFr },
            vm,
            speechRate,
            back,
            writingOnly = writingOnly,
        )
    }
}


@Composable
private fun learningAccess(
    vm: AppViewModel,
    bundle: DialoguePreviewBundle?,
    language: String,
    level: String,
): LearningPathAccess? {
    val settings = vm.container.settings
    val options by settings.lessonFeedback.options.collectAsState(LessonFeedbackOptions())
    val lessons by settings.lessonAnswers.best.collectAsState(emptyMap())
    val exams by settings.recapAnswers.best.collectAsState(emptyMap())
    return if (options.unlockLessons) null else bundle?.pathAccess(language, level, lessons, exams)
}

@Composable
private fun LockedLearningScreen(title: String, back: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        EditorialTopAppBar(title, back)
        Text(stringResource(Res.string.learn_pass_to_unlock), Modifier.padding(16.dp))
    }
}
