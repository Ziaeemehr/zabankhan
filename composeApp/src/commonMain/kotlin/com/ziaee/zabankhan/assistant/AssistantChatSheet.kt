package com.ziaee.zabankhan.assistant

import com.ziaee.zabankhan.ui.CoversVideo
import com.ziaee.zabankhan.ui.LocalDesktopLayout
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.LocalAppContainer
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.speech.createDictationRecognizer
import com.ziaee.zabankhan.speech.rememberSystemDictation
import com.ziaee.zabankhan.speech.rememberMicPermission
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

/** [selection] is what the learner tapped (word or phrase); it is shown above the chat. Page text alone stays hidden. */
data class AssistantContext(val title: String, val text: String, val languageCode: String, val selection: String? = null, val threadKey: String? = null)
private var nextMessageId = 0L // main thread only; a stable list key so reused positions still animate in
private data class ChatMessage(val user: Boolean, var text: String, val providerLabel: String = "", val cloud: Boolean = false, var error: String? = null, val id: Long = nextMessageId++)

fun buildChatUserPrompt(context: AssistantContext?, history: List<Pair<Boolean, String>>, question: String, budget: Int): String = buildString {
    context?.takeIf { it.title.isNotBlank() || it.text.isNotBlank() }?.let {
        it.selection?.let { selected -> append("Selected by the learner: ").append(selected).append("\n") }
        val prefix = "Reference text (${it.title}; use only if the question is about it):\n"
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
fun AssistantChatSheet(context: AssistantContext?, onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val service = container.assistantService
    val offline = service.offline
    val scope = rememberCoroutineScope()
    val permission = rememberMicPermission()
    val recognizer = remember { createDictationRecognizer() }
    val settings by container.settings.settings.collectAsState(null)
    val modelState by offline.state.collectAsState()
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    var messages by remember { mutableStateOf(emptyList<ChatMessage>()) }
    val threadKey = context?.threadKey
    var loaded by remember(threadKey) { mutableStateOf(threadKey == null) }
    var input by remember { mutableStateOf(TextFieldValue()) }
    fun setInput(text: String) { input = TextFieldValue(text, TextRange(text.length)) }
    fun addDictated(text: String) { if (text.isNotBlank()) setInput(input.text + (if (input.text.isBlank()) "" else " ") + text) }
    val desktop = LocalDesktopLayout.current
    var listening by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var streaming by remember { mutableStateOf<Job?>(null) }
    val currentSettings = settings
    val selected = currentSettings?.let(service::chosenProvider)
    val cloudName = currentSettings?.let(service::cloudProviderName).orEmpty()
    val dictLang = context?.languageCode ?: settings?.learningLang
    val canDictate = dictLang != null && Languages.enabledLearning.any { it.code == dictLang }
    var dictChoice by remember(dictLang) { mutableStateOf(dictLang) }
    val systemDictation = rememberSystemDictation { result ->
        result.onSuccess(::addDictated)
            .onFailure { errorText = it.message ?: it::class.simpleName.orEmpty() }
    }
    var dictMenu by remember { mutableStateOf(false) }
    DisposableEffect(recognizer) { onDispose { recognizer.stop() } }
    fun persist() { threadKey?.let { key -> if (loaded) container.assistantChats.saveInBackground(key, messages.map { StoredChatMessage(it.user, it.text, it.providerLabel, it.cloud, it.error) }) } }
    val hideKeyboard = remember { arrayOf<() -> Unit>({}) } // set from inside the sheet window below
    fun send(question: String) {
        hideKeyboard[0]()
        val cfg = currentSettings ?: return
        val provider = service.chosenProvider(cfg) ?: return
        if (question.isBlank() || streaming != null) return
        val label = service.providerLabel(provider, cfg)
        val cloud = provider == AssistantProvider.CLOUD
        val newList = messages + listOf(ChatMessage(true, question), ChatMessage(false, "", label, cloud))
        messages = newList
        setInput("")
        val job = scope.launch {
            try {
                val lang = context?.languageCode?.let(Languages::byCode)?.englishName ?: "the target language"
                // Only question + answer pairs that worked; failed answers and lone questions stay out.
                val history = newList.dropLast(2).zipWithNext().filter { (q, a) -> q.user && !a.user && a.error == null && a.text.isNotBlank() }
                    .flatMap { (q, a) -> listOf(q.user to q.text, a.user to a.text) }
                // The offline engine holds the prompt and the answer together: 4096 tokens, on a computer 8192.
                val budget = if (desktop) { if (cloud) 24_000 else 9_000 } else if (cloud) 6000 else 3500
                val prompt = buildChatUserPrompt(context, history, question, budget)
                service.ask(provider, assistantSystemPrompt(cfg.meaningLang, lang), prompt).collect { chunk ->
                    val last = messages.lastIndex
                    if (last >= 0) messages = messages.toMutableList().also { it[last] = it[last].copy(text = it[last].text + chunk) }
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                val last = messages.lastIndex
                if (last >= 0) messages = messages.toMutableList().also { it[last] = it[last].copy(error = error.message ?: error::class.simpleName) }
            } finally {
                // Stop before the first chunk leaves an empty answer bubble: drop it.
                val last = messages.lastOrNull()
                if (last != null && !last.user && last.text.isBlank() && last.error == null) {
                    if (input.text.isBlank()) setInput(question)
                    messages = messages.dropLast(2)
                }
                if (streaming === coroutineContext[Job]) streaming = null
                persist()
            }
        }
        streaming = job
    }
    LaunchedEffect(threadKey) {
        if (threadKey != null) {
            val old = container.assistantChats.load(threadKey).map { ChatMessage(it.user, it.text, it.providerLabel, it.cloud, it.error) }
            if (messages.isEmpty()) messages = old
            loaded = true
        }
    }
    val latestPersist by rememberUpdatedState(::persist)
    DisposableEffect(Unit) { onDispose { latestPersist() } }
    // The newest question moves to the top, and its answer grows below it.
    LaunchedEffect(messages.size) {
        val question = messages.indexOfLast { it.user }
        if (question >= 0) listState.animateScrollToItem(question)
    }
    CoversVideo()
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight().imePadding().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // The sheet is its own window: its keyboard controller, not the screen's, closes the IME.
            val keyboard = LocalSoftwareKeyboardController.current
            val focus = androidx.compose.ui.platform.LocalFocusManager.current
            val inputFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { if (desktop) inputFocus.requestFocus() } // a phone would open its keyboard over the chat
            hideKeyboard[0] = { if (!desktop) { keyboard?.hide(); focus.clearFocus() } }
            // One compact header row; provider choice lives in a menu so the messages get the screen.
            val activeModel = offline.activeModel.collectAsState().value
            val cloudReady = currentSettings?.let(service::cloudConfigured) == true
            var providerMenu by remember { mutableStateOf(false) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(AssistantIcon, null)
                Text(stringResource(Res.string.assistant_chat_title), style = MaterialTheme.typography.titleMedium)
                val modelStates by offline.modelStates.collectAsState()
                val cloudModel = currentSettings?.llmModel.orEmpty()
                val cloudTitle = listOf(cloudName, cloudModel).filter(String::isNotBlank).joinToString(" · ")
                // A long model name must leave room for the new chat and close buttons.
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { Box {
                    AssistChip(
                        onClick = { providerMenu = true },
                        label = {
                            Text(when (selected) {
                                AssistantProvider.CLOUD -> stringResource(Res.string.assistant_provider_cloud_short, cloudTitle)
                                AssistantProvider.OFFLINE -> activeModel?.displayName ?: stringResource(Res.string.assistant_provider_none)
                                null -> stringResource(Res.string.assistant_provider_none)
                            }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) },
                        colors = if (selected == AssistantProvider.CLOUD) AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer) else AssistChipDefaults.assistChipColors(),
                    )
                    DropdownMenu(expanded = providerMenu, onDismissRequest = { providerMenu = false }) {
                        Text(stringResource(Res.string.assistant_menu_offline), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        offline.models.forEach { model ->
                            val state = modelStates[model.id] ?: AssistantState.NotInstalled
                            val ready = state is AssistantState.Ready
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(model.displayName)
                                        Text(when (state) {
                                            is AssistantState.Ready -> stringResource(Res.string.assistant_provider_offline)
                                            is AssistantState.Downloading -> "${(state.progress * 100).toInt()}%"
                                            else -> stringResource(Res.string.assistant_download)
                                        }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                },
                                leadingIcon = { if (selected == AssistantProvider.OFFLINE && activeModel?.id == model.id) Icon(Icons.Default.Check, null) else Icon(AssistantIcon, null) },
                                onClick = {
                                    providerMenu = false
                                    if (ready) scope.launch { service.chooseProvider(AssistantProvider.OFFLINE) }
                                    else if (state !is AssistantState.Downloading && offline.isSupported) offline.download(model.id)
                                },
                                enabled = ready || (offline.isSupported && state !is AssistantState.Downloading),
                            )
                        }
                        HorizontalDivider()
                        Text(stringResource(Res.string.assistant_menu_cloud), Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(cloudTitle.ifBlank { stringResource(Res.string.assistant_menu_cloud) })
                                    Text(stringResource(if (cloudReady) Res.string.assistant_cloud_cost else Res.string.assistant_cloud_missing), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            },
                            leadingIcon = { if (selected == AssistantProvider.CLOUD) Icon(Icons.Default.Check, null) else Icon(Icons.Default.Cloud, null) },
                            onClick = { providerMenu = false; scope.launch { service.chooseProvider(AssistantProvider.CLOUD) } },
                            enabled = cloudReady,
                        )
                    }
                } }
                if (threadKey != null) IconButton(onClick = {
                    streaming?.cancel()
                    messages = emptyList()
                    // Through the ordered save path, so a late background save cannot restore the old chat.
                    container.assistantChats.saveInBackground(threadKey, emptyList())
                }) { Icon(Icons.Default.Add, stringResource(Res.string.assistant_new_chat)) }
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, stringResource(Res.string.assistant_close)) }
            }
            context?.selection?.let { Text(stringResource(Res.string.assistant_context_chip, it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            if (!offline.isSupported && activeModel == null && !cloudReady) Text(stringResource(Res.string.assistant_not_enough_ram), style = MaterialTheme.typography.bodySmall)
            // No model yet: offer the download right here instead of sending the learner to Settings.
            if (activeModel == null && offline.isSupported && selected != AssistantProvider.CLOUD) {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(Res.string.assistant_download_prompt, (offline.recommendedModel ?: offline.models.firstOrNull())?.sizeGb.orEmpty()), style = MaterialTheme.typography.bodyMedium)
                        Text(stringResource(Res.string.assistant_voice_tip), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        if (modelState is AssistantState.Downloading) {
                            TextButton(onClick = { offline.cancelDownload() }) { Text(stringResource(Res.string.cancel)) }
                        } else {
                            Button(onClick = { offline.download() }) { Text(stringResource(Res.string.assistant_download)) }
                            (modelState as? AssistantState.Error)?.let { Text(it.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
            if (modelState is AssistantState.Downloading) LinearProgressIndicator({ (modelState as AssistantState.Downloading).progress }, Modifier.fillMaxWidth())
            var listHeight by remember { mutableIntStateOf(0) }
            val answerSpace = with(LocalDensity.current) { listHeight.toDp() }
            LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth().onSizeChanged { listHeight = it.height }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (messages.isEmpty()) item { Text(stringResource(Res.string.assistant_chat_hint), style = MaterialTheme.typography.bodyMedium) }
                itemsIndexed(messages, key = { _, message -> message.id }) { index, message -> SpringIn(
                    // Empty room below a short last answer lets its question reach the top.
                    if (index == messages.lastIndex && !message.user) Modifier.heightIn(min = answerSpace) else Modifier) {
                    if (message.user) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { Surface(Modifier.fillMaxWidth(.88f), color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) { AssistantSelectable { AssistantMarkdown(message.text, context?.languageCode, Modifier.padding(12.dp)) } } }
                    else Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (message.cloud) stringResource(Res.string.assistant_provider_cloud_short, message.providerLabel.substringAfter("· ")) else stringResource(Res.string.assistant_badge_offline, message.providerLabel.substringAfter("· ")), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = if (message.cloud) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant)
                                IconButton(onClick = { clipboard.setText(AnnotatedString(message.text)) }, enabled = message.text.isNotEmpty()) { Icon(Icons.Default.ContentCopy, stringResource(Res.string.assistant_copy)) }
                            }
                            AssistantSelectable { AssistantMarkdown(message.text, context?.languageCode) }
                            message.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            if (!message.cloud && message.text.isNotEmpty()) Text(stringResource(Res.string.assistant_offline_disclaimer), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } }
            }
            if (listening) Text(stringResource(Res.string.assistant_voice_listening), style = MaterialTheme.typography.labelMedium)
            errorText?.let { Text(stringResource(Res.string.assistant_voice_error, it), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error) }
            // Full-width field: language + mic live inside it, mic turns into send once there is text.
            PlatformTextMenu {
            OutlinedTextField(
                input, { input = it }, Modifier.fillMaxWidth().focusRequester(inputFocus).onPreviewKeyEvent { event ->
                    if (!desktop || (event.key != Key.Enter && event.key != Key.NumPadEnter) || input.composition != null) return@onPreviewKeyEvent false
                    if (event.type == KeyEventType.KeyDown) {
                        if (event.isShiftPressed) input = input.withNewLine()
                        else if (selected != null) send(input.text)
                    }
                    true
                },
                placeholder = { Text(stringResource(Res.string.assistant_chat_input_hint)) },
                minLines = 1, maxLines = 5,
                shape = RoundedCornerShape(24.dp),
                leadingIcon = if (canDictate) ({
                    Box {
                    val learningCode = requireNotNull(dictLang)
                    TextButton(
                        onClick = { dictMenu = true },
                        enabled = !listening,
                        contentPadding = PaddingValues(horizontal = 4.dp),
                    ) {
                        Text(requireNotNull(dictChoice).uppercase(), style = MaterialTheme.typography.labelSmall)
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    DropdownMenu(expanded = dictMenu, onDismissRequest = { dictMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(learningCode.uppercase()) },
                            onClick = { dictChoice = learningCode; dictMenu = false },
                        )
                        if (systemDictation != null) DropdownMenuItem(
                            text = { Text("FA") },
                            onClick = { dictChoice = "fa"; dictMenu = false },
                        )
                    }
                }
                }) else null,
                trailingIcon = {
                    // Motion: mic and send morph into each other (spring scale + fade).
                    androidx.compose.animation.AnimatedContent(
                        canDictate && input.text.isBlank() && streaming == null,
                        transitionSpec = {
                            (androidx.compose.animation.scaleIn(androidx.compose.animation.core.spring(dampingRatio = .55f, stiffness = 600f), initialScale = .4f) +
                                androidx.compose.animation.fadeIn()) togetherWith
                                (androidx.compose.animation.scaleOut(targetScale = .4f) + androidx.compose.animation.fadeOut())
                        },
                        label = "composer action",
                    ) { micMode ->
                    if (micMode) {
                    IconButton(onClick = {
                    errorText = null
                    // The device recognizer is often on-device only and has no Persian model; use the online system screen.
                    // The outgoing mic stays tappable for a moment while it morphs into send.
                    if (streaming != null || input.text.isNotBlank()) Unit
                    else if (dictChoice == "fa" && systemDictation != null) systemDictation("fa-IR")
                    else if (listening) recognizer.stop()
                    else if (!permission.granted) permission.request()
                    else scope.launch {
                        listening = true
                        try {
                            val text = recognizer.listenOnce(requireNotNull(dictChoice)).getOrThrow().text
                            addDictated(text)
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (error: Exception) { errorText = error.message ?: error::class.simpleName.orEmpty() }
                        finally { listening = false }
                    }
                }, enabled = !listening || permission.granted) {
                    if (listening) {
                        val pulse by rememberInfiniteTransition(label = "dictation").animateFloat(
                            initialValue = 1f,
                            targetValue = 1.15f,
                            animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
                            label = "stop button scale",
                        )
                        Surface(
                            modifier = Modifier.size(36.dp).scale(pulse),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.error,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Stop,
                                    stringResource(Res.string.assistant_voice_stop),
                                    tint = MaterialTheme.colorScheme.onError,
                                )
                            }
                        }
                    } else {
                        Icon(Icons.Default.Mic, stringResource(Res.string.assistant_voice_start))
                    }
                }
                    } else {
                        IconButton(onClick = { streaming?.cancel() ?: send(input.text) }, enabled = streaming != null || (input.text.isNotBlank() && selected != null)) { Icon(if (streaming != null) Icons.Default.Stop else Icons.Default.Send, stringResource(if (streaming != null) Res.string.assistant_stop else Res.string.assistant_send)) }
                    }
                    }
                },
            )
            }
        }
    }
}

internal fun TextFieldValue.withNewLine(): TextFieldValue =
    TextFieldValue(text.replaceRange(selection.min, selection.max, "\n"), TextRange(selection.min + 1))

/** Motion: a message slides up and fades in once; scrolling back to it does not replay. */
@Composable
private fun SpringIn(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var shown by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val shift = remember { androidx.compose.animation.core.Animatable(if (shown) 0f else 1f) }
    LaunchedEffect(Unit) {
        shift.animateTo(0f, androidx.compose.animation.core.spring(dampingRatio = .7f, stiffness = 380f))
        shown = true
    }
    Box(modifier.graphicsLayer {
        translationY = shift.value * 40.dp.toPx()
        alpha = 1f - shift.value.coerceIn(0f, 1f)
    }) { content() }
}
