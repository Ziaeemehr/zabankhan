package com.ziaee.zabankhan.learning

import androidx.compose.foundation.layout.Spacer
import com.ziaee.zabankhan.resources.learn_retell_mic_short
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.backhandler.BackHandler
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.learn_retell_copy_prompt
import com.ziaee.zabankhan.resources.learn_retell_copied
import com.ziaee.zabankhan.resources.learn_retell_detail
import com.ziaee.zabankhan.resources.learn_retell_dialogue
import com.ziaee.zabankhan.resources.learn_retell_error
import com.ziaee.zabankhan.resources.learn_retell_get_feedback
import com.ziaee.zabankhan.resources.learn_retell_guide
import com.ziaee.zabankhan.resources.learn_retell_guide_hide
import com.ziaee.zabankhan.resources.learn_retell_guide_show
import com.ziaee.zabankhan.resources.learn_retell_loading
import com.ziaee.zabankhan.resources.learn_retell_main_idea
import com.ziaee.zabankhan.resources.learn_retell_missing_key
import com.ziaee.zabankhan.resources.learn_retell_reading
import com.ziaee.zabankhan.resources.learn_retell_rephrase
import com.ziaee.zabankhan.resources.learn_retell_title
import com.ziaee.zabankhan.resources.learn_retell_your_answer
import com.ziaee.zabankhan.resources.learn_retell_write_edit
import com.ziaee.zabankhan.resources.learn_retell_mic_start_stop
import com.ziaee.zabankhan.resources.learn_retell_listening
import com.ziaee.zabankhan.resources.learn_retell_done
import com.ziaee.zabankhan.resources.learn_speech_not_available
import com.ziaee.zabankhan.speech.createSpeechRecognizer
import com.ziaee.zabankhan.speech.rememberVoiceRecordingPermission
import com.ziaee.zabankhan.translate.llm.LlmError
import com.ziaee.zabankhan.ui.contentStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun RetellScreen(lesson: DialoguePreviewLesson, meaningLocale: String, back: () -> Unit, aiFeedback: suspend (String) -> String) {
    var answer by remember(lesson.id) { mutableStateOf("") }
    var editing by remember { mutableStateOf(false) }
    var guide by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    var requestingMic by remember { mutableStateOf(false) }
    var speechError by remember { mutableStateOf<String?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val speechUnavailable = stringResource(Res.string.learn_speech_not_available)
    val recognizer = remember(lesson.id) { createSpeechRecognizer() }
    val permission = rememberVoiceRecordingPermission { granted ->
        if (requestingMic) {
            requestingMic = false
            if (granted) listening = true else speechError = speechUnavailable
        }
    }
    val colors = interactiveLessonColors()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val missingKey = stringResource(Res.string.learn_retell_missing_key)
    val feedbackError = stringResource(Res.string.learn_retell_error, "")
    fun leaveEditor() { editing = false }
    BackHandler(enabled = editing) { leaveEditor() }
    DisposableEffect(recognizer) { onDispose { listening = false; recognizer.stop() } }
    LaunchedEffect(listening, lesson.targetLanguage, permission.granted) {
        if (!listening) return@LaunchedEffect
        if (!permission.granted) {
            listening = false
            speechError = speechUnavailable
            return@LaunchedEffect
        }
        try {
            while (listening) {
                val result = recognizer.listenOnce(lesson.targetLanguage)
                val text = result.getOrElse { throw it }.text.trim()
                if (text.isNotEmpty()) answer = listOf(answer.trim(), text).filter { it.isNotEmpty() }.joinToString(" ")
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { listening = false; speechError = speechUnavailable }
        finally { if (!listening) recognizer.stop() }
    }
    val body: @Composable () -> Unit = {
        Column(Modifier.fillMaxSize().background(colors.page)) {
            LessonSubpageTopBar(stringResource(Res.string.learn_retell_title), back, colors)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(if (lesson.study?.readingText == null) Res.string.learn_retell_dialogue else Res.string.learn_retell_reading), color = colors.ink, style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.card).clickable { guide = !guide }.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(if (guide) Res.string.learn_retell_guide_hide else Res.string.learn_retell_guide_show), color = colors.ink)
                    Icon(if (guide) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = colors.muted)
                }
                if (guide) Card(colors = CardDefaults.cardColors(containerColor = colors.card)) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(Res.string.learn_retell_main_idea, Res.string.learn_retell_detail, Res.string.learn_retell_rephrase).forEach { Text("•  ${stringResource(it)}", color = colors.secondary) }
                    Text(stringResource(Res.string.learn_retell_guide), color = colors.secondary, style = MaterialTheme.typography.bodySmall)
                } }
                Card(colors = CardDefaults.cardColors(containerColor = colors.card), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (answer.isBlank()) stringResource(Res.string.learn_retell_your_answer) else answer, style = MaterialTheme.typography.bodyLarge.merge(contentStyle(answer)), color = if (answer.isBlank()) colors.muted else colors.ink, modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable { editing = true }.padding(vertical = 12.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            val pulse by rememberInfiniteTransition(label = "mic pulse").animateFloat(0.82f, 1f, infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "pulse")
                            OutlinedButton(onClick = {
                                speechError = null
                                if (listening) { listening = false; recognizer.stop() }
                                else if (permission.granted) listening = true else {
                                    requestingMic = true
                                    try { permission.request() } catch (_: Exception) { requestingMic = false; speechError = speechUnavailable }
                                }
                            }, modifier = Modifier.weight(1f).height(52.dp).graphicsLayer { scaleX = if (listening) pulse else 1f; scaleY = if (listening) pulse else 1f; alpha = if (listening) pulse else 1f }) {
                                Icon(if (listening) Icons.Default.Stop else Icons.Default.Mic, null, Modifier.size(18.dp).then(if (listening) Modifier.scale(pulse).alpha(pulse) else Modifier), tint = if (listening) lessonRed else colors.muted)
                                Spacer(Modifier.size(6.dp))
                                Text(stringResource(Res.string.learn_retell_mic_short), maxLines = 1)
                            }
                            OutlinedButton(onClick = {
                                @Suppress("DEPRECATION")
                                clipboard.setText(AnnotatedString(retellPrompt(lesson, meaningLocale)))
                                copied = true
                            }, modifier = Modifier.weight(1f).height(52.dp)) { Icon(Icons.Default.ContentCopy, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text(stringResource(if (copied) Res.string.learn_retell_copied else Res.string.learn_retell_copy_prompt), maxLines = 1) }
                        }
                        if (listening) Text("●  ${stringResource(Res.string.learn_retell_listening)}", color = lessonRed)
                        speechError?.let { Text(it, color = lessonRed) }
                    }
                }
                Button(onClick = { scope.launch {
                    busy = true; error = null; feedback = null
                    try { feedback = aiFeedback(answer) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (e: LlmError) { error = if (e.kind == LlmError.Kind.MISSING_KEY) missingKey else feedbackError + e.kind.name }
                    catch (_: Exception) { error = feedbackError + LlmError.Kind.BAD_RESPONSE.name }
                    finally { busy = false }
                } }, enabled = answer.isNotBlank() && !busy, modifier = Modifier.fillMaxWidth().height(56.dp), colors = ButtonDefaults.buttonColors(disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant, disabledContentColor = colors.ink.copy(alpha = .38f))) { Text(stringResource(if (busy) Res.string.learn_retell_loading else Res.string.learn_retell_get_feedback)) }
                feedback?.let { Text(it, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(it))) }
                error?.let { Text(it, color = lessonRed) }
            }
        }
    }
    if (editing) {
        Column(Modifier.fillMaxSize().background(colors.page).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LessonSubpageTopBar(stringResource(Res.string.learn_retell_write_edit), ::leaveEditor, colors)
            OutlinedTextField(answer, { answer = it }, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), textStyle = MaterialTheme.typography.bodyLarge.merge(contentStyle(answer)), label = { Text(stringResource(Res.string.learn_retell_your_answer)) })
            Button(onClick = ::leaveEditor, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { Text(stringResource(Res.string.learn_retell_done)) }
        }
    } else body()
}

@Composable
internal fun LessonSubpageTopBar(title: String, back: () -> Unit, colors: InteractiveLessonColors) {
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back, modifier = Modifier.size(44.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = colors.ink) }
            Text(title, color = colors.ink, style = MaterialTheme.typography.titleLarge)
        }
        androidx.compose.material3.HorizontalDivider(color = colors.border.copy(alpha = 0.75f), thickness = 1.dp)
    }
}
