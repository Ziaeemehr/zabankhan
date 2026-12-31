package com.ziaee.zabankhan.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppContainer
import com.ziaee.zabankhan.app.LocalAppContainer
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.assistant_feedback_again
import com.ziaee.zabankhan.resources.assistant_feedback_loading
import com.ziaee.zabankhan.resources.assistant_feedback_no_provider
import com.ziaee.zabankhan.resources.assistant_feedback_outdated
import com.ziaee.zabankhan.resources.assistant_failed
import com.ziaee.zabankhan.resources.assistant_feedback_setup
import com.ziaee.zabankhan.resources.assistant_settings_title
import com.ziaee.zabankhan.ui.OfflineModelList
import com.ziaee.zabankhan.ui.TranslationEngineSettings
import com.ziaee.zabankhan.resources.assistant_provider_cloud
import com.ziaee.zabankhan.resources.assistant_provider_offline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import org.jetbrains.compose.resources.stringResource

enum class FeedbackKind { WRITING, RETELL, SPEECH }

fun buildFeedbackSystemPrompt(kind: FeedbackKind, targetLanguageName: String, meaningLangCode: String, extra: String = ""): String =
    assistantSystemPrompt(meaningLangCode, targetLanguageName) + "\n\n" + when (kind) {
        FeedbackKind.WRITING -> "This is a correction task, so the length limit above does not apply. List each mistake as one bullet: the wrong part in backticks, an arrow, the $targetLanguageName correction in backticks, then a short reason in the meaning language. Do not rewrite the whole text. At most 12 bullets, most important first. End with one practical tip. If there are no mistakes, say so in one sentence."
        FeedbackKind.RETELL -> "This is a correction task, so the length limit above does not apply. List each mistake as one bullet: the wrong part in backticks, an arrow, the $targetLanguageName correction in backticks, then a short reason in the meaning language. Do not rewrite the whole text. At most 12 bullets, most important first. End with one practical tip. If there are no mistakes, say so in one sentence."
        FeedbackKind.SPEECH -> "Give short Markdown feedback in the meaning language. Compare the expected sentence with the recognized transcript. Point out missing or wrong words, likely pronunciation issues, and grammar. Put target-language text inside backticks. Include a corrected version and 1–2 tips. Do not complain about punctuation or casing because the transcript comes from speech recognition."
    } + extra.let { if (it.isBlank()) "" else "\n\n$it" }

fun buildSpeechFeedbackUser(expected: String, heard: String): String = "Expected sentence:\n$expected\n\nRecognized transcript:\n$heard"

/** With [graded] a mark at the start of the feedback shows as a card. With a [taskId] the last feedback stays on the screen while the learner corrects the text; without one it goes away with the text it was about. */
@Composable
fun AssistantFeedbackPanel(system: String, user: String, languageCode: String?, settings: AppSettings, enabled: Boolean = true, buttonLabel: String, buttonModifier: Modifier = Modifier, taskId: String? = null, graded: Boolean = false) {
    val container = LocalAppContainer.current
    val service = container.assistantService
    val activeModel by service.offline.activeModel.collectAsState() // a finished download adds its provider
    val providers = key(activeModel) { service.availableProviders(settings) }
    var setup by remember { mutableStateOf(false) }
    var selected by remember(settings.assistantProvider, providers) { mutableStateOf(service.chosenProvider(settings)) }
    val subject = taskId ?: user
    var result by remember(subject) { mutableStateOf("") }
    var resultProvider by remember(subject) { mutableStateOf<AssistantProvider?>(null) }
    var resultText by remember(subject) { mutableStateOf(user) }
    var loading by remember(subject) { mutableStateOf(false) }
    var failure by remember(subject) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var requestJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    LaunchedEffect(subject) { requestJob?.cancel(); result = ""; resultProvider = null; failure = null; loading = false }
    val cache = container.feedbackCache
    val cacheKey = if (selected == AssistantProvider.CLOUD && user.isNotBlank()) feedbackCacheKey(languageCode, service.cloudModelId(settings), system, user) else null
    // Feedback already paid for shows at once; another task, feedback language or model has its own.
    val lastSaved by cache.lastSaved.collectAsState()
    LaunchedEffect(cacheKey, taskId, lastSaved) {
        if (taskId != null) {
            if (loading) return@LaunchedEffect
            val exact = cacheKey?.let { cache.get(it) }?.let { LastFeedback(user, it, AssistantProvider.CLOUD) }
            val shown = exact ?: cache.last(languageCode, taskId) ?: return@LaunchedEffect
            if (!loading) { result = shown.feedback; resultProvider = shown.provider; resultText = shown.text; failure = null }
            return@LaunchedEffect
        }
        if (cacheKey == null || loading) return@LaunchedEffect
        if (resultProvider == AssistantProvider.CLOUD) { result = ""; resultProvider = null }
        val saved = cache.get(cacheKey) ?: return@LaunchedEffect
        if (result.isBlank() && !loading) { result = saved; resultProvider = AssistantProvider.CLOUD; failure = null }
    }
    val outdated = taskId != null && resultText != user
    val askAgain = !outdated && cacheKey != null && resultProvider == AssistantProvider.CLOUD && result.isNotBlank()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (providers.isEmpty()) {
            Button(onClick = { setup = true }, modifier = buttonModifier) {
                androidx.compose.material3.Icon(AssistantIcon, null)
                Text(buttonLabel, Modifier.padding(start = 8.dp))
            }
            Text(stringResource(Res.string.assistant_feedback_no_provider), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        else {
            if (providers.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                providers.forEach { provider ->
                    val label = when (provider) {
                        AssistantProvider.OFFLINE -> stringResource(Res.string.assistant_provider_offline)
                        AssistantProvider.CLOUD -> stringResource(Res.string.assistant_provider_cloud, service.cloudProviderName(settings))
                    }
                    FilterChip(selected == provider, { selected = provider; scope.launch { service.chooseProvider(provider) } }, label = { Text(label) })
                }
            }
            Button(onClick = {
                val provider = selected ?: return@Button
                val key = cacheKey
                val before = LastFeedback(resultText, result, resultProvider ?: provider)
                requestJob = scope.launch {
                    loading = true; failure = null; result = ""; resultProvider = provider; resultText = user
                    try {
                        service.ask(provider, system, user).collect { result += it }
                        if (key != null && result.isNotBlank()) runCatching { cache.put(key, result) }
                        if (taskId != null && result.isNotBlank()) runCatching { cache.putLast(languageCode, taskId, LastFeedback(user, result, provider)) }
                    }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (e: Exception) {
                        // Asking again failed: the saved answer comes back.
                        if (taskId != null) { result = before.feedback; resultProvider = before.provider; resultText = before.text }
                        else if (key != null) runCatching { cache.get(key) }.getOrNull()?.let { result = it }
                        failure = e.message ?: ""
                    }
                    finally { loading = false }
                }
            }, enabled = enabled && user.isNotBlank() && selected != null && !loading, modifier = buttonModifier) {
                androidx.compose.material3.Icon(AssistantIcon, null)
                Text(if (loading) stringResource(Res.string.assistant_feedback_loading) else if (askAgain) stringResource(Res.string.assistant_feedback_again) else buttonLabel, Modifier.padding(start = 8.dp))
            }
        }
        resultProvider?.let { provider ->
            val cloud = provider == AssistantProvider.CLOUD
            Surface(color = if (cloud) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                contentColor = if (cloud) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                shape = MaterialTheme.shapes.small) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Icon(AssistantIcon, null)
                    Text("  " + if (cloud) stringResource(Res.string.assistant_provider_cloud, service.cloudProviderName(settings)) else stringResource(Res.string.assistant_provider_offline))
                }
            }
            if (outdated && result.isNotBlank()) Text(stringResource(Res.string.assistant_feedback_outdated),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            val grade = remember(result, graded) { if (graded) examGrade(result) else null }
            grade?.let { ExamGradeCard(it) }
            val feedback = grade?.feedback ?: result
            if (feedback.isNotBlank()) AssistantSelectable { AssistantMarkdown(feedback, languageCode, Modifier.fillMaxWidth()) }
        }
        failure?.let { Text(stringResource(Res.string.assistant_failed, it), color = MaterialTheme.colorScheme.error) }
    }
    if (setup) FeedbackSetupSheet(container, settings) { setup = false }
}

/** The settings that make feedback work, opened in place so the learner's text stays on the screen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeedbackSetupSheet(container: AppContainer, settings: AppSettings, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (container.offlineAssistant.isSupported) {
                Text(stringResource(Res.string.assistant_feedback_setup), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(Res.string.assistant_settings_title), style = MaterialTheme.typography.titleMedium)
                OfflineModelList(container.offlineAssistant)
                HorizontalDivider()
            }
            TranslationEngineSettings(container, settings, keyOnly = true)
        }
    }
}

