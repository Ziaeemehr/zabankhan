package com.ziaee.zabankhan.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.LocalAppContainer
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.assistant_feedback_loading
import com.ziaee.zabankhan.resources.assistant_feedback_no_provider
import com.ziaee.zabankhan.resources.assistant_failed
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

@Composable
fun AssistantFeedbackPanel(system: String, user: String, languageCode: String?, settings: AppSettings, enabled: Boolean = true, buttonLabel: String) {
    val container = LocalAppContainer.current
    val service = container.assistantService
    val providers = service.availableProviders(settings)
    var selected by remember(settings.assistantProvider, providers) { mutableStateOf(service.chosenProvider(settings)) }
    var result by remember(user) { mutableStateOf("") }
    var resultProvider by remember(user) { mutableStateOf<AssistantProvider?>(null) }
    var loading by remember(user) { mutableStateOf(false) }
    var failure by remember(user) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var requestJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    LaunchedEffect(user) { requestJob?.cancel(); result = ""; resultProvider = null; failure = null; loading = false }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (providers.isEmpty()) Text(stringResource(Res.string.assistant_feedback_no_provider), color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                requestJob = scope.launch {
                    loading = true; failure = null; result = ""; resultProvider = provider
                    try { service.ask(provider, system, user).collect { result += it } }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (e: Exception) { failure = e.message ?: "" }
                    finally { loading = false }
                }
            }, enabled = enabled && user.isNotBlank() && selected != null && !loading) {
                androidx.compose.material3.Icon(AssistantIcon, null)
                Text(if (loading) stringResource(Res.string.assistant_feedback_loading) else buttonLabel, Modifier.padding(start = 8.dp))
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
            if (result.isNotBlank()) AssistantSelectable { AssistantMarkdown(result, languageCode, Modifier.fillMaxWidth()) }
        }
        failure?.let { Text(stringResource(Res.string.assistant_failed, it), color = MaterialTheme.colorScheme.error) }
    }
}

