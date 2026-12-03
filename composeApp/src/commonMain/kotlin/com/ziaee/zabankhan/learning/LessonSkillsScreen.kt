package com.ziaee.zabankhan.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.pdf_translate
import com.ziaee.zabankhan.resources.learn_dialogue_error
import com.ziaee.zabankhan.resources.learn_copy_feedback
import com.ziaee.zabankhan.resources.learn_feedback_copied
import com.ziaee.zabankhan.resources.learn_feedback_template
import com.ziaee.zabankhan.resources.learn_hide_model
import com.ziaee.zabankhan.resources.learn_practice_load_error
import com.ziaee.zabankhan.resources.learn_listening_voice_note
import com.ziaee.zabankhan.resources.learn_answer_correct
import com.ziaee.zabankhan.resources.learn_answer_incorrect
import com.ziaee.zabankhan.resources.learn_listening_check
import com.ziaee.zabankhan.resources.learn_listening_error
import com.ziaee.zabankhan.resources.learn_listening_play
import com.ziaee.zabankhan.resources.learn_listening_prompt
import com.ziaee.zabankhan.resources.learn_listening_retry
import com.ziaee.zabankhan.resources.learn_model_answer
import com.ziaee.zabankhan.resources.learn_oral_rehearsal
import com.ziaee.zabankhan.resources.learn_personal_draft
import com.ziaee.zabankhan.resources.learn_production_checklist
import com.ziaee.zabankhan.resources.learn_writing_prompt
import com.ziaee.zabankhan.resources.learn_production_prompt
import com.ziaee.zabankhan.resources.learn_review_of
import com.ziaee.zabankhan.resources.learn_self_review
import com.ziaee.zabankhan.resources.learn_study_can_do
import com.ziaee.zabankhan.resources.learn_study_goals
import com.ziaee.zabankhan.resources.learn_study_reading
import com.ziaee.zabankhan.resources.learn_study_title
import com.ziaee.zabankhan.speech.Tts
import com.ziaee.zabankhan.speech.createAudioPlayer
import com.ziaee.zabankhan.speech.createTts
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.EditorialTopAppBar
import com.ziaee.zabankhan.ui.contentStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.collect
import org.jetbrains.compose.resources.stringResource
import kotlin.coroutines.resume

@Composable
internal fun LessonSkillsScreen(
    lesson: DialoguePreviewLesson,
    earlierLessonTitles: List<String>,
    vm: com.ziaee.zabankhan.app.AppViewModel,
    speechRate: Float,
    back: () -> Unit,
) {
    val study = lesson.study
    if (study == null) {
        Column(Modifier.fillMaxSize()) { EditorialTopAppBar(lesson.titleFr, back); Text(stringResource(Res.string.learn_dialogue_error)) }
        return
    }
    val currentAudio = remember { createAudioPlayer() }
    val tts = remember { createTts() }
    val practiceId = "${lesson.targetLanguage}:${lesson.id}"
    val recordedAudio by produceState(false, lesson.id) {
        value = withContext(Dispatchers.IO) { study.listening.turnIds.all { lessonTurnAudioPath(lesson, it) != null } }
    }
    DisposableEffect(lesson.id) {
        onDispose { currentAudio.stop(); tts.stop() }
    }
    val scope = rememberCoroutineScope()
    val practice = vm.container.settings.learningPractice
    var loaded by remember(practiceId) { mutableStateOf(false) }
    var draft by remember(practiceId) { mutableStateOf("") }
    var checks by remember(practiceId) { mutableStateOf(emptySet<Int>()) }
    var loadError by remember(practiceId) { mutableStateOf(false) }
    LaunchedEffect(practiceId) {
        try {
            val initial = practice.observe(practiceId).first()
            draft = initial.draft
            checks = initial.checkedItems
            loaded = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            loadError = true
        }
    }
    var selected by remember(lesson.id) { mutableStateOf<String?>(null) }
    var playbackComplete by remember(lesson.id) { mutableStateOf(false) }
    var checked by remember(lesson.id) { mutableStateOf(false) }
    var playing by remember(lesson.id) { mutableStateOf(false) }
    var audioError by remember(lesson.id) { mutableStateOf(false) }
    var showModel by remember(lesson.id) { mutableStateOf(false) }
    var showReading by remember(lesson.id) { mutableStateOf(false) }
    var showSupport by remember(lesson.id) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    var feedbackCopied by remember(lesson.id) { mutableStateOf(false) }
    val feedbackPrompt = stringResource(
        Res.string.learn_feedback_template,
        lesson.level,
        study.production.promptFr,
        study.production.checklistFr.joinToString("\n") { "• $it" },
    )
    val listening = study.listening
    val transcript = listening.turnIds.mapNotNull { id -> lesson.turns.firstOrNull { it.id == id } }
    suspend fun playListening() {
        playing = true
        playbackComplete = false
        checked = false
        audioError = false
        try {
            playStudyTurns(
                lesson, listening.turnIds,
                resolveClip = { turn -> withContext(Dispatchers.IO) { lessonTurnAudioPath(lesson, turn.id) } },
                playClip = currentAudio::play,
                speak = { text, language -> ttsSpeak(tts, text, language, speechRate) },
            )
            playbackComplete = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            audioError = true
        } finally {
            playing = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        EditorialTopAppBar(lesson.titleFr, back, titleStyle = MaterialTheme.typography.titleMedium.merge(contentStyle(lesson.titleFr)))
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text(stringResource(Res.string.learn_study_title), style = MaterialTheme.typography.headlineSmall)
                EditorialCard { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(Res.string.learn_study_can_do), style = MaterialTheme.typography.titleMedium)
                    study.canDoFr.forEach { Text("• $it", style = MaterialTheme.typography.bodyLarge.merge(contentStyle(it))) }
                    if (study.reviewOf.isNotEmpty()) {
                        Text(stringResource(Res.string.learn_review_of), style = MaterialTheme.typography.titleMedium)
                        earlierLessonTitles.forEach { Text(it, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(it))) }
                    }
                } }
            }
            item {
                EditorialCard { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(Res.string.learn_listening_prompt), style = MaterialTheme.typography.titleMedium)
                    Text(listening.promptFr, style = MaterialTheme.typography.bodyLarge.merge(contentStyle(listening.promptFr)))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { scope.launch { playListening() } }, enabled = !playing) {
                            Text(stringResource(if (audioError) Res.string.learn_listening_retry else Res.string.learn_listening_play))
                        }
                        if (playbackComplete) OutlinedButton(onClick = { scope.launch { playListening() } }, enabled = !playing) {
                            Text(stringResource(Res.string.learn_listening_retry))
                        }
                    }
                    if (!recordedAudio) Text(stringResource(Res.string.learn_listening_voice_note), style = MaterialTheme.typography.bodySmall)
                    if (audioError) Text(stringResource(Res.string.learn_listening_error), color = MaterialTheme.colorScheme.error)
                    Column(Modifier.selectableGroup()) {
                        listening.options.forEach { (id, label) ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = selected == id, onClick = { if (!checked) selected = id }, modifier = Modifier.semantics { contentDescription = label }, enabled = !checked)
                                Text(label, Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.bodyLarge.merge(contentStyle(label)))
                            }
                        }
                    }
                    Button(onClick = { checked = true }, enabled = playbackComplete && selected != null && !checked) {
                        Text(stringResource(Res.string.learn_listening_check))
                    }
                    if (checked) {
                        val correct = selected == listening.correctOptionId
                        Text(stringResource(if (correct) Res.string.learn_answer_correct else Res.string.learn_answer_incorrect),
                            color = if (correct) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                        transcript.forEach { Text("${it.speaker}: ${it.french}", style = MaterialTheme.typography.bodyMedium.merge(contentStyle(it.french))) }
                        OutlinedButton(onClick = { checked = false; selected = null }) { Text(stringResource(Res.string.learn_listening_retry)) }
                    }
                } }
            }
            if (study.readingText != null) item {
                EditorialCard { Column(Modifier.padding(16.dp)) {
                    TextButton(onClick = { showReading = !showReading }) { Text(stringResource(Res.string.learn_study_reading)) }
                    if (showReading) Text(study.readingText, style = MaterialTheme.typography.bodyLarge.merge(contentStyle(study.readingText)))
                } }
            }
            item {
                EditorialCard { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val title = if (study.speaking == null) Res.string.learn_production_prompt else Res.string.learn_writing_prompt
                    Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                    Text(study.production.promptFr, style = MaterialTheme.typography.bodyLarge.merge(contentStyle(study.production.promptFr)))
                    TextButton(onClick = { showSupport = !showSupport }) { Text(stringResource(Res.string.pdf_translate)) }
                    if (showSupport) Text(study.production.promptFa, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(study.production.promptFa)))
                    ProductionHint(study.production.hintFa, lesson.id)
                    TextButton(onClick = {
                        clipboard.setText(AnnotatedString(feedbackPrompt))
                        feedbackCopied = true
                    }) { Text(stringResource(if (feedbackCopied) Res.string.learn_feedback_copied else Res.string.learn_copy_feedback)) }
                    if (loadError) Text(stringResource(Res.string.learn_practice_load_error), color = MaterialTheme.colorScheme.error)
                    else if (!loaded) CircularProgressIndicator()
                    else {
                        Text(stringResource(Res.string.learn_personal_draft), style = MaterialTheme.typography.labelLarge)
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { value ->
                                draft = value
                                vm.action { practice.updateDraft(practiceId, value) }
                            },
                            enabled = loaded,
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                            textStyle = MaterialTheme.typography.bodyLarge.merge(contentStyle(draft)),
                        )
                        Text(stringResource(Res.string.learn_production_checklist), style = MaterialTheme.typography.titleSmall)
                        Text(stringResource(Res.string.learn_self_review), style = MaterialTheme.typography.bodySmall)
                        study.production.checklistFr.forEachIndexed { index, item ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                androidx.compose.material3.Checkbox(
                                    checked = index in checks,
                                    modifier = Modifier.semantics { contentDescription = item },
                                    onCheckedChange = { yes ->
                                        checks = if (yes) checks + index else checks - index
                                        vm.action { practice.setCheckedItem(practiceId, index, yes) }
                                    },
                                )
                                Text(item, Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium.merge(contentStyle(item)))
                            }
                        }
                        TextButton(onClick = { showModel = !showModel }) {
                            Text(stringResource(if (showModel) Res.string.learn_hide_model else Res.string.learn_model_answer))
                        }
                        if (showModel) Text(study.production.sampleAnswer, style = MaterialTheme.typography.bodyLarge.merge(contentStyle(study.production.sampleAnswer)))
                    }
                    if (study.speaking == null) {
                        Text(stringResource(Res.string.learn_oral_rehearsal), style = MaterialTheme.typography.bodyMedium)
                    }
                } }
            }
            study.speaking?.let { task -> item { SpeakingPracticeCard(task, lesson.id) } }
        }
    }
}

internal suspend fun playStudyTurns(
    lesson: DialoguePreviewLesson,
    turnIds: List<String>,
    resolveClip: suspend (DialogueTurn) -> String?,
    playClip: suspend (String) -> Unit,
    speak: suspend (String, String) -> Unit,
) {
    turnIds.forEach { id ->
        val turn = requireNotNull(lesson.turns.firstOrNull { it.id == id })
        if (!isLessonSpeechText(turn.french)) return@forEach
        val clip = resolveClip(turn)
        if (clip != null) {
            playClip(clip)
        } else {
            speak(turn.french, lesson.targetLanguage)
        }
    }
}

private suspend fun ttsSpeak(tts: Tts, text: String, language: String, rate: Float) = suspendCancellableCoroutine<Unit> { continuation ->
    try {
        tts.speak(text, language, rate, onError = { if (continuation.isActive) continuation.resumeWith(Result.failure(IllegalStateException("Speech failed"))) },
            onDone = { if (continuation.isActive) continuation.resume(Unit) })
        continuation.invokeOnCancellation { tts.stop() }
    } catch (error: Throwable) {
        if (continuation.isActive) continuation.resumeWith(Result.failure(error))
    }
}
