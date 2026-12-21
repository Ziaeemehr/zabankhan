package com.ziaee.zabankhan.assistant

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.LocalAppContainer
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

data class AssistantContext(val title: String, val text: String, val languageCode: String)
private data class ChatMessage(val user: Boolean, var text: String, val providerLabel: String = "", val cloud: Boolean = false, var error: String? = null)

fun buildChatUserPrompt(context: AssistantContext?, history: List<Pair<Boolean, String>>, question: String, budget: Int): String = buildString {
    context?.let {
        val prefix = "Context (${it.title}):\n"
        val available = budget.coerceAtLeast(0)
        val cut = it.text.length > available
        append(prefix)
        append(if (cut) it.text.take(available) + "\n[context truncated]" else it.text)
        append("\n\n")
    }
    history.takeLast(4).forEach { (user, text) -> append(if (user) "User: " else "Assistant: "); append(text.take(800)); append('\n') }
    append("Question: ").append(question)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AssistantChatSheet(context: AssistantContext?, initialQuestion: String? = null, onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val service = container.assistantService
    val offline = service.offline
    val scope = rememberCoroutineScope()
    val settings by container.settings.settings.collectAsState(null)
    val modelState by offline.state.collectAsState()
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    var messages by remember { mutableStateOf(emptyList<ChatMessage>()) }
    var input by remember { mutableStateOf("") }
    var streaming by remember { mutableStateOf<Job?>(null) }
    val currentSettings = settings
    val selected = currentSettings?.let(service::chosenProvider)
    val cloudName = currentSettings?.let(service::cloudProviderName).orEmpty()
    fun send(question: String) {
        val cfg = currentSettings ?: return
        val provider = service.chosenProvider(cfg) ?: return
        if (question.isBlank() || streaming != null) return
        val label = service.providerLabel(provider, cfg)
        val cloud = provider == AssistantProvider.CLOUD
        val newList = messages + listOf(ChatMessage(true, question), ChatMessage(false, "", label, cloud))
        messages = newList
        input = ""
        val job = scope.launch {
            try {
                val lang = context?.languageCode?.let(Languages::byCode)?.englishName ?: "the target language"
                val history = newList.dropLast(2).map { it.user to it.text }
                val prompt = buildChatUserPrompt(context, history, question, if (cloud) 6000 else 2500)
                service.ask(provider, assistantSystemPrompt(cfg.meaningLang, lang), prompt).collect { chunk ->
                    val last = messages.lastIndex
                    if (last >= 0) messages = messages.toMutableList().also { it[last] = it[last].copy(text = it[last].text + chunk) }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                val last = messages.lastIndex
                if (last >= 0) messages = messages.toMutableList().also { it[last] = it[last].copy(error = error.message ?: error::class.simpleName) }
            } finally { if (streaming === coroutineContext[Job]) streaming = null }
        }
        streaming = job
    }
    LaunchedEffect(Unit) { initialQuestion?.takeIf(String::isNotBlank)?.let { input = it; send(it) } }
    LaunchedEffect(messages.size, streaming) { if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight().imePadding().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(AssistantIcon, null); Text(stringResource(Res.string.assistant_chat_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, stringResource(Res.string.assistant_close)) }
            }
            context?.let { AssistChip(onClick = {}, label = { Text(stringResource(Res.string.assistant_context_chip, it.title)) }) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                FilterChip(selected == AssistantProvider.OFFLINE, { scope.launch { service.chooseProvider(AssistantProvider.OFFLINE) } }, label = { Text(stringResource(Res.string.assistant_provider_offline)) }, enabled = offline.activeModel.collectAsState().value != null)
                FilterChip(selected == AssistantProvider.CLOUD, { scope.launch { service.chooseProvider(AssistantProvider.CLOUD) } }, label = { Text(stringResource(Res.string.assistant_provider_cloud, cloudName)) }, enabled = currentSettings?.let(service::cloudConfigured) == true, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer))
                if (offline.isSupported && offline.activeModel.collectAsState().value == null) TextButton(onClick = offline::download) { Text(stringResource(Res.string.assistant_download)) }
            }
            if (currentSettings?.let(service::cloudConfigured) == false) Text(stringResource(Res.string.assistant_cloud_missing), style = MaterialTheme.typography.bodySmall)
            if (!offline.isSupported && offline.activeModel.collectAsState().value == null) Text(stringResource(Res.string.assistant_not_enough_ram), style = MaterialTheme.typography.bodySmall)
            if (modelState is AssistantState.Downloading) LinearProgressIndicator({ (modelState as AssistantState.Downloading).progress }, Modifier.fillMaxWidth())
            LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (messages.isEmpty()) item { Text(stringResource(Res.string.assistant_chat_hint), style = MaterialTheme.typography.bodyMedium) }
                itemsIndexed(messages) { _, message ->
                    if (message.user) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { Surface(Modifier.fillMaxWidth(.88f), color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) { SelectionContainer { Text(message.text, Modifier.padding(12.dp)) } } }
                    else Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(message.providerLabel, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = if (message.cloud) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant)
                                IconButton(onClick = { clipboard.setText(AnnotatedString(message.text)) }, enabled = message.text.isNotEmpty()) { Icon(Icons.Default.ContentCopy, stringResource(Res.string.assistant_copy)) }
                            }
                            SelectionContainer { AssistantMarkdown(message.text, context?.languageCode) }
                            message.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            if (!message.cloud && message.text.isNotEmpty()) Text(stringResource(Res.string.assistant_offline_disclaimer), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text(stringResource(Res.string.assistant_chat_input_hint)) }, maxLines = 4)
                IconButton(onClick = { streaming?.cancel() ?: send(input) }, enabled = streaming != null || (input.isNotBlank() && selected != null)) { Icon(if (streaming != null) Icons.Default.Stop else Icons.Default.Send, stringResource(if (streaming != null) Res.string.assistant_stop else Res.string.assistant_send)) }
            }
        }
    }
}
