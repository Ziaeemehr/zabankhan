package com.ziaee.zabankhan.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.ziaee.zabankhan.app.LocalAppContainer
import com.ziaee.zabankhan.assistant.AssistantFeedbackPanel
import com.ziaee.zabankhan.assistant.FeedbackKind
import com.ziaee.zabankhan.assistant.buildFeedbackSystemPrompt
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.speech.SpeechRecognizer
import com.ziaee.zabankhan.speech.createSpeechRecognizer
import com.ziaee.zabankhan.speech.rememberVoiceRecordingPermission
import com.ziaee.zabankhan.ui.Icon
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import com.ziaee.zabankhan.ui.rememberSpeechModelCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

internal enum class RetellVoiceState { IDLE, LISTENING, WRITING, NOT_HEARD, FAILED }

/** One take of free speech: [stop] ends the recording, and the words arrive afterwards. */
internal class RetellVoice(private val scope: CoroutineScope, private val recognizer: SpeechRecognizer) {
    var state by mutableStateOf(RetellVoiceState.IDLE)
        private set
    var secondsLeft by mutableIntStateOf(0)
        private set
    private var job: Job? = null
    val busy get() = state == RetellVoiceState.LISTENING || state == RetellVoiceState.WRITING

    fun start(language: String, onText: (String) -> Unit) {
        if (busy) return
        state = RetellVoiceState.LISTENING
        job = scope.launch {
            val clock = launch {
                for (left in MAX_SECONDS downTo 1) { secondsLeft = left; delay(1000) }
                stop()
            }
            state = try {
                // The recognizer's own limit is only a safety net: this clock ends the take, so the screen knows.
                val text = recognizer.listenOnce(language, (MAX_SECONDS + 2) * 1000L).getOrThrow().text.trim()
                if (text.isEmpty()) RetellVoiceState.NOT_HEARD else { onText(text); RetellVoiceState.IDLE }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { RetellVoiceState.FAILED }
            finally { clock.cancel() }
        }
    }

    fun stop() {
        if (state != RetellVoiceState.LISTENING) return
        state = RetellVoiceState.WRITING
        recognizer.stop()
    }

    fun cancel() { job?.cancel(); recognizer.stop(); state = RetellVoiceState.IDLE }

    companion object { const val MAX_SECONDS = 60 }
}

/** Speaks into [onText]; every take is added by the caller to what is already written. */
@Composable
internal fun RetellVoiceButton(language: LanguageSpec, onBusy: (Boolean) -> Unit = {}, onText: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val voice = remember(language) { RetellVoice(scope, createSpeechRecognizer()) }
    val deliver by rememberUpdatedState(onText)
    val modelReady = rememberSpeechModelCheck(LocalAppContainer.current.http, language)
    var denied by remember { mutableStateOf(false) }
    fun listen() { voice.start(language.code) { deliver(it) } }
    val permission = rememberVoiceRecordingPermission { granted -> denied = !granted; if (granted) listen() }
    LaunchedEffect(voice.busy) { onBusy(voice.busy) }
    // In the reader this is part of a lazy list: scrolling up to look at the text must not end the take.
    val list = LocalPinnableContainer.current
    DisposableEffect(list, voice.busy) { val pin = if (voice.busy) list?.pin() else null; onDispose { pin?.release() } }
    DisposableEffect(voice) { onDispose { voice.cancel() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { voice.stop() }
    val listening = voice.state == RetellVoiceState.LISTENING
    val writing = voice.state == RetellVoiceState.WRITING
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Button(
            onClick = {
                denied = false
                when {
                    listening -> voice.stop()
                    !modelReady() -> Unit
                    permission.granted -> listen()
                    else -> permission.request()
                }
            },
            enabled = !writing,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            colors = if (listening) ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError) else ButtonDefaults.buttonColors(),
        ) {
            if (writing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Icon(if (listening) Icons.Default.Stop else Icons.Default.Mic, null, Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(when {
                listening -> Res.string.learn_retell_stop
                writing -> Res.string.learn_retell_writing
                else -> Res.string.learn_retell_speak
            }))
        }
        val status = when {
            denied -> stringResource(Res.string.speech_permission)
            listening -> stringResource(Res.string.learn_retell_time_left, formatReaderNumber(voice.secondsLeft))
            voice.state == RetellVoiceState.NOT_HEARD -> stringResource(Res.string.shadowing_not_heard)
            voice.state == RetellVoiceState.FAILED -> stringResource(Res.string.shadowing_engine_failed)
            else -> null
        }
        if (status != null) Text(
            status,
            // Not the countdown: a screen reader would talk into the recording.
            if (listening) Modifier else Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall, color = if (listening) colors.onSurfaceVariant else colors.error,
        )
    }
}

/** Corrections for [retelling]: from the learner's own model in the app, or from any chat app through the clipboard. */
@Composable
internal fun RetellFeedback(lesson: DialoguePreviewLesson, language: LanguageSpec, meaningLocale: String, retelling: String, settings: AppSettings) {
    var copied by remember(retelling) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(copied) { if (copied) { delay(3000); copied = false } }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AssistantFeedbackPanel(
            system = buildFeedbackSystemPrompt(FeedbackKind.RETELL, language.englishName, settings.meaningLang, retellContext(lesson)),
            user = retelling, languageCode = language.code, settings = settings,
            buttonLabel = stringResource(Res.string.assistant_feedback_button),
            buttonModifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        )
        OutlinedButton(onClick = {
            @Suppress("DEPRECATION")
            clipboard.setText(AnnotatedString(retellPrompt(lesson, meaningLocale, retelling)))
            copied = true
        }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Icon(Icons.Default.ContentCopy, null, Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(if (copied) Res.string.learn_retell_copied else Res.string.learn_retell_copy_chat))
        }
        Text(
            stringResource(if (retelling.isBlank()) Res.string.learn_retell_copy_empty_hint else Res.string.learn_retell_copy_hint),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Adds a take after what is already there. */
internal fun appendRetelling(before: String, take: String) = listOf(before.trim(), take.trim()).filter { it.isNotEmpty() }.joinToString(" ")
