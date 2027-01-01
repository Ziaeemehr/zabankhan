package com.ziaee.zabankhan.ui.reader

import com.ziaee.zabankhan.ui.CoversVideo
import androidx.compose.runtime.saveable.rememberSaveable
import com.ziaee.zabankhan.ui.TranslationSourceIcon
import com.ziaee.zabankhan.ui.EditorialActionMenu
import com.ziaee.zabankhan.ui.ActionMenuDivider
import com.ziaee.zabankhan.translate.ExampleTranslation

import androidx.compose.foundation.Image
import androidx.compose.ui.text.style.TextAlign
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ziaee.zabankhan.ui.LocalDesktopDestination
import com.ziaee.zabankhan.ui.LocalSidePanel
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.app.LocalAppContainer
import com.ziaee.zabankhan.data.*
import com.ziaee.zabankhan.dictionary.*
import com.ziaee.zabankhan.datapack.LanguageDataPacks
import com.ziaee.zabankhan.lang.*
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialBottomSheet
import com.ziaee.zabankhan.watch.PronunciationClipsDialog
import com.ziaee.zabankhan.translate.MeaningOption
import com.ziaee.zabankhan.ui.contentStyle
import com.ziaee.zabankhan.ui.scrollToWhenReady
import com.ziaee.zabankhan.ui.dictionarySuggestions
import com.ziaee.zabankhan.ui.WordSuggestionMenu
import com.ziaee.zabankhan.ui.theme.ReaderReferenceTheme
import com.ziaee.zabankhan.ui.theme.readerContentFamily
import com.ziaee.zabankhan.speech.createTts
import com.ziaee.zabankhan.speech.pronounce
import com.ziaee.zabankhan.speech.togglePronounce
import com.ziaee.zabankhan.assistant.AssistantState
import com.ziaee.zabankhan.assistant.AssistantIcon
import com.ziaee.zabankhan.assistant.AssistantChatSheet
import com.ziaee.zabankhan.assistant.AssistantContext
import com.ziaee.zabankhan.assistant.AssistantProvider
import com.ziaee.zabankhan.assistant.assistantSystemPrompt
import com.ziaee.zabankhan.translate.llm.LlmError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.ui.FilledIconButton
import com.ziaee.zabankhan.ui.FilledTonalIconButton
import com.ziaee.zabankhan.ui.IconToggleButton
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon
import androidx.compose.material3.FilledTonalIconButton as MaterialFilledTonalIconButton
import androidx.compose.material3.IconButton as MaterialIconButton

internal fun manualDictionaryWord(raw: String): String? = raw.trim().takeIf { it.isNotEmpty() }

/** Dictionary forms come from the active language pack; missing packs have no suggestions. */
internal fun lemmaSuggestions(word: String, lexicon: LemmaLexicon?, lang: LanguageSpec): List<String> {
    val form = normalizeForMatch(word.trim(), lang)
    if (form.isEmpty() || form.any(Char::isWhitespace)) return emptyList()
    return lexicon?.lemmas(form).orEmpty().filter { it != form }.distinct().take(3)
}

internal data class DictionarySavedState(val exactEntry: VocabEntry? = null, val otherContextCount: Int = 0)

internal fun dictionaryCardText(sourceSentence: String, example: String): String =
    sourceSentence.takeIf { it.isNotBlank() } ?: example

/** Same spelling in a different sentence or document is a separate learning context. */
internal fun dictionarySavedState(entries: List<VocabEntry>, lang: LanguageSpec, textId: Long?, word: String, sentence: String): DictionarySavedState {
    val contextId = textId?.takeIf { it > 0 }
    val matching = entries.filter { it.lang == lang.code && dictionaryIdentityKey(it.word) == dictionaryIdentityKey(word) }
    val exact = matching.firstOrNull { it.textId?.takeIf { id -> id > 0 } == contextId && it.sentence == sentence }
    return DictionarySavedState(exact, matching.count { it.textId?.takeIf { id -> id > 0 } != contextId || it.sentence != sentence })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReferenceDictionarySheet(
    vm: AppViewModel, settings: AppSettings, text: TextDocument, selection: ReaderSelection,
    words: List<VocabEntry>, highlights: List<HighlightEntry>, dismiss: () -> Unit,
    listen: (() -> Unit)? = null, listenFromHere: (() -> Unit)? = null, shadow: (() -> Unit)? = null
) {
    val destination = LocalDesktopDestination.current
    if (destination != null && LocalLifecycleOwner.current !== destination) return
    val host = LocalSidePanel.current
    if (host != null) {
        val locals = currentCompositionLocalContext
        val currentDismiss by rememberUpdatedState(dismiss)
        val pane by rememberUpdatedState<@Composable () -> Unit> {
            CompositionLocalProvider(locals) {
                ReferenceDictionaryPane(vm, settings, text, selection, words, highlights,
                    dismiss, listen, listenFromHere, shadow, Modifier.fillMaxSize())
            }
        }
        DisposableEffect(host, destination) {
            val owner = Any()
            host.show(owner, destination, dismiss = { currentDismiss() }) { pane() }
            onDispose { host.clear(owner) }
        }
        return
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    EditorialBottomSheet(
        onDismissRequest = dismiss,
        sheetState = sheetState,
        sheetMaxWidth = Dp.Unspecified,
        contentWindowInsets = { WindowInsets(0) },
    ) {
        ReferenceDictionaryPane(vm, settings, text, selection, words, highlights, dismiss, listen, listenFromHere, shadow, Modifier.fillMaxHeight().navigationBarsPadding())
    }
}

/** How many other contexts this word is already saved in; nothing when there are none. */
@Composable
private fun SavedElsewhereBadge(count: Int, modifier: Modifier = Modifier) {
    if (count <= 0) return
    val savedElsewhere = stringResource(Res.string.dictionary_saved_elsewhere, count)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.semantics(mergeDescendants = true) { contentDescription = savedElsewhere }
    ) {
        Icon(
            Icons.Default.BookmarkAdded,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(3.dp))
        Text(
            count.toString(),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Controls and embedded dictionary panel ported from French Reader. */
@Suppress("UNUSED_PARAMETER")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ReferenceDictionaryPane(
    vm: AppViewModel, settings: AppSettings, text: TextDocument, selection: ReaderSelection,
    words: List<VocabEntry>, highlights: List<HighlightEntry>, dismiss: () -> Unit,
    listen: (() -> Unit)? = null, listenFromHere: (() -> Unit)? = null, shadow: (() -> Unit)? = null,
    modifier: Modifier = Modifier, compactControls: Boolean = false
) {
    val tts = remember { createTts() }
    val assistant = vm.container.offlineAssistant
    val assistantState by assistant.state.collectAsState()
    val lang = requireNotNull(Languages.byCode(text.lang))
    val meaningTarget = settings.meaningLang.takeIf { it != text.lang } ?: if (text.lang == Languages.PERSIAN.code) Languages.ENGLISH.code else Languages.PERSIAN.code
    val originalWord = selection.word
    var currentWord by remember(selection) { mutableStateOf(originalWord) }
    var familyHeadword by remember(selection) { mutableStateOf<DictionaryHeadword?>(null) }
    val word = currentWord
    // Entries left by tapping inside the dictionary, with the scroll position to come back to.
    var trail by remember(selection) { mutableStateOf(emptyList<Triple<String, DictionaryHeadword?, Int>>()) }
    val controlsScroll = rememberScrollState()
    var restoreScroll by remember(selection) { mutableStateOf<Int?>(null) }
    fun openFromEntry(next: String, headword: DictionaryHeadword?) {
        trail = trail + Triple(currentWord, familyHeadword, controlsScroll.value)
        restoreScroll = 0
        familyHeadword = headword
        currentWord = next
    }
    val isOriginal = word == originalWord && familyHeadword == null
    var lemmas by remember(selection) { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(originalWord, lang) {
        lemmas = lemmaSuggestions(originalWord, LanguageDataPacks.load(lang.code)?.lemmas, lang)
    }
    val entries by remember(text.lang) { vm.container.vocab.observeAll(text.lang) }.collectAsState(initial = null)
    val lists by remember(text.lang) { vm.container.vocab.observeLists(text.lang) }.collectAsState(emptyList())
    var justSaved by remember(selection, word) { mutableStateOf<VocabEntry?>(null) }
    var deletedIds by remember(selection) { mutableStateOf(emptySet<Long>()) }
    val visibleEntries = (entries ?: words).filterNot { it.id in deletedIds }
    val observedState = dictionarySavedState(visibleEntries, lang, text.id.takeIf { it > 0 }, word, selection.sentence)
    val savedState = if (justSaved != null && justSaved?.id !in deletedIds) observedState.copy(exactEntry = justSaved) else observedState
    var ownMeaningSource by remember(word, selection.sentence, meaningTarget) { mutableStateOf<ExampleTranslation?>(null) }
    var optionSources by remember(word, selection.sentence, meaningTarget) { mutableStateOf(emptyMap<String, ExampleTranslation>()) }
    var meaningEngine by remember(word, selection.sentence, meaningTarget) { mutableStateOf("") }
    var meaningEdited by remember(word, selection.sentence, meaningTarget) { mutableStateOf(false) }
    var alternatives by remember(word, selection.sentence, meaningTarget) { mutableStateOf(emptyList<MeaningOption>()) }
    var meaning by remember(word, selection.sentence, meaningTarget) { mutableStateOf(savedState.exactEntry?.takeIf { it.meaningLang == meaningTarget }?.meaning.orEmpty()) }
    var selectedListId by remember(word, selection.sentence) { mutableStateOf(savedState.exactEntry?.listId) }
    var saved by remember(word, selection.sentence, meaningTarget) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var autoTranslating by remember(word, meaningTarget) { mutableStateOf(false) }
    var listMenuExpanded by remember { mutableStateOf(false) }
    var showNewListDialog by remember { mutableStateOf(false) }
    var showWordEditor by remember(word) { mutableStateOf(false) }
    var showGrammarExplanation by remember(selection.sentence) { mutableStateOf(false) }
    var showAssistantDownloadDialog by remember(selection.sentence) { mutableStateOf(false) }
    LaunchedEffect(assistantState, selection.sentence) {
        if (showAssistantDownloadDialog && assistantState == AssistantState.Ready) {
            showAssistantDownloadDialog = false
            showGrammarExplanation = true
        }
    }
    var showPronunciation by remember(word) { mutableStateOf(false) }
    val uri = LocalUriHandler.current
    val providers = dictionaryProviders(lang, meaningTarget)
    var selectedProviderName by remember(lang.code, settings.lastDictionaryProviders[lang.code]) {
        mutableStateOf(settings.lastDictionaryProviders[lang.code])
    }
    val provider = selectedDictionaryProvider(providers, selectedProviderName, lang.ownDictionaryAvailable)
    var selectedDictionarySource by rememberSaveable(lang.code, selectedProviderName) {
        mutableStateOf(restoredDictionarySource(providers, selectedProviderName, lang.ownDictionaryAvailable))
    }
    var sourceMenuExpanded by remember { mutableStateOf(false) }
    val url = provider?.urlFor(word)
    var webViewFailed by remember(url) { mutableStateOf(false) }
    val selectSource: (String) -> Unit = { sourceName ->
        selectedDictionarySource = sourceName
        selectedProviderName = sourceName
        vm.action { vm.container.settings.setLastDictionaryProvider(lang.code, sourceName) }
        if (sourceName != "own") {
            webViewFailed = false
        }
        sourceMenuExpanded = false
    }
    val repository = vm.container.translations(settings)
    var ownLookup by remember(word, lang, meaningTarget, familyHeadword) { mutableStateOf(DictionaryLookup(word, emptyList(), emptyList(), emptyList())) }
    var ownLoaded by remember(word, lang, meaningTarget, familyHeadword) { mutableStateOf(false) }
    var ownLookupFailed by remember(word, lang, meaningTarget, familyHeadword) { mutableStateOf(false) }
    LaunchedEffect(word, lang, meaningTarget, repository, familyHeadword) {
        ownLoaded = false
        ownLookupFailed = false
        try {
            ownLookup = vm.container.ownDictionary.lookup(word, lang, selection.sentence, familyHeadword)
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) {
            ownLookup = DictionaryLookup(word, emptyList(), emptyList(), emptyList())
            ownLookupFailed = true
        } finally { ownLoaded = true }
    }

    LaunchedEffect(savedState.exactEntry?.id, meaningTarget) {
        val existing = savedState.exactEntry
        if (existing != null && !meaningEdited) {
            meaning = existing.takeIf { it.meaningLang == meaningTarget }?.meaning.orEmpty()
            selectedListId = existing.listId
            saved = existing.meaningLang == meaningTarget
        }
    }
    LaunchedEffect(entries != null, word, selection.sentence, meaningTarget, repository, savedState.exactEntry?.id, ownLoaded, ownLookup) {
        if (!ownLoaded || entries == null || savedState.exactEntry != null || meaningEdited) return@LaunchedEffect
        selectedListId = vm.container.cache.get("dictionary:last-list:${lang.code}")?.toLongOrNull()
        autoTranslating = true
        try {
            val exactOwnMatches = (ownLookup.entries + ownLookup.idioms).distinctBy { it.id }.map { entry -> vm.container.ownDictionary.meaningOrEnglish(entry, lang, meaningTarget, repository) }.filter { normalizeDictionaryQuery(it.entry.word) == normalizeDictionaryQuery(word) }
            val result = if (exactOwnMatches.any { it.meanings.isNotEmpty() }) {
                val primaryMatch = exactOwnMatches.firstOrNull { it.meanings.isNotEmpty() }
                ownMeaningSource = primaryMatch?.translations?.firstOrNull { it.text == primaryMatch.meanings.firstOrNull() }
                val senses = exactOwnMatches.map { com.ziaee.zabankhan.translate.MeaningSense(it.entry.pos, it.meanings) }
                com.ziaee.zabankhan.translate.WordMeaning(senses.first { it.meanings.isNotEmpty() }.meanings.first(), senses, "own-dictionary")
            } else if (selection.sentenceActions) {
                repository.translateTextWithSource(word, text.lang, meaningTarget).getOrNull()?.let { com.ziaee.zabankhan.translate.WordMeaning(it.text, emptyList(), it.engine ?: if (it.source == com.ziaee.zabankhan.translate.ExampleSource.BUNDLED) "bundled" else "override") }
            } else repository.lookupWord(word, selection.sentence, text.lang, meaningTarget).getOrNull()
            if (!meaningEdited && savedState.exactEntry == null) {
                result?.primary?.let { meaning = it; meaningEngine = result.engine }
                optionSources = result?.senses.orEmpty().flatMap { sense -> sense.meanings.map { value ->
                    val engine = sense.engine ?: result?.engine.orEmpty()
                    value to ExampleTranslation(value, com.ziaee.zabankhan.ui.translationSource(engine), engine = engine)
                } }.toMap()
                optionSources = optionSources + exactOwnMatches.flatMap { it.translations }.associateBy { it.text }
                alternatives = result?.senses.orEmpty().flatMap { sense -> sense.meanings.map { MeaningOption(it, null, sense.pos) } }
                    .filter { it.text.isNotBlank() }.distinctBy { it.text }.take(8)
            }
        } finally { autoTranslating = false }
    }
    LaunchedEffect(lists) {
        if (selectedListId != null && lists.none { it.id == selectedListId }) selectedListId = null
    }
    BoxWithConstraints(modifier.fillMaxWidth().imePadding()) {
      val controlsMaxHeight = if (providers.isEmpty() || selectedDictionarySource == "own") maxHeight else (maxHeight * 0.65f - 48.dp).coerceAtLeast(0.dp)
      Column(Modifier.fillMaxSize().padding(horizontal = if (compactControls) 0.dp else 20.dp)
          .padding(top = if (compactControls) 0.dp else 16.dp)) {
            val controlsPadding = Modifier.padding(horizontal = if (compactControls) 8.dp else 0.dp)
            val focusManager = LocalFocusManager.current
            var draft by remember(word) { mutableStateOf(TextFieldValue(word, TextRange(word.length))) }
            fun searchWord(query: String) {
                trail = emptyList()
                familyHeadword = null
                currentWord = query
            }
            val applyDraft = {
                manualDictionaryWord(draft.text)?.let(::searchWord)
                focusManager.clearFocus()
            }
            val wordInteraction = remember { MutableInteractionSource() }
            val wordFocused by wordInteraction.collectIsFocusedAsState()
            val shownLemmas = lemmas.filter { it != word }
            val suggestions = dictionarySuggestions(
                query = manualDictionaryWord(draft.text)?.takeIf { wordFocused && it != word },
                language = lang,
                suggest = vm.container.ownDictionary::completeHeadwords,
            )
            LaunchedEffect(ownLoaded, word, familyHeadword) {
                if (ownLoaded) restoreScroll?.let { controlsScroll.scrollToWhenReady(it); restoreScroll = null }
            }
            val wordPills: @Composable (Boolean) -> Unit = { compact ->
                trail.lastOrNull()?.takeIf { it.first != originalWord }?.let { (previous, headword, scroll) ->
                    val backLabel = stringResource(Res.string.own_back_to, previous)
                    WordPill("← $previous", Modifier.semantics { contentDescription = backLabel }, compact = compact) {
                        trail = trail.dropLast(1); restoreScroll = scroll; familyHeadword = headword; currentWord = previous
                    }
                }
                shownLemmas.forEach { lemma -> WordPill("→ $lemma", compact = compact) { familyHeadword = null; currentWord = lemma } }
                if (!isOriginal) {
                    val resetLabel = stringResource(Res.string.dictionary_reset_word)
                    WordPill("↺ $originalWord", Modifier.semantics { contentDescription = "$resetLabel: $originalWord" }, compact = compact) {
                        restoreScroll = trail.firstOrNull()?.takeIf { it.first == originalWord }?.third ?: 0
                        trail = emptyList(); familyHeadword = null; currentWord = originalWord
                    }
                }
            }
            val typography = MaterialTheme.typography
            val queryStyle = if (compactControls) typography.titleMedium else typography.titleLarge
            // The word and the close button stay in view while the rest scrolls.
            Row(controlsPadding, verticalAlignment = Alignment.CenterVertically) {
                WordSuggestionMenu(suggestions, ::searchWord, Modifier.weight(1f)) { anchor, showSuggestions ->
                    BasicTextField(
                        value = draft,
                        onValueChange = {
                            if (it.text != draft.text) showSuggestions()
                            draft = it
                        },
                        singleLine = true,
                        textStyle = queryStyle.merge(contentStyle(draft.text)).copy(
                            fontSize = queryStyle.fontSize,
                            lineHeight = queryStyle.lineHeight,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontFamily = readerContentFamily(draft.text),
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { applyDraft() }),
                        interactionSource = wordInteraction,
                        modifier = Modifier.fillMaxWidth().then(anchor),
                        decorationBox = { inner ->
                            Column {
                                Box(Modifier.padding(vertical = 2.dp)) { inner() }
                                HorizontalDivider(
                                    thickness = if (wordFocused) 2.dp else 1.dp,
                                    color = if (wordFocused) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                )
                            }
                        }
                    )
                }
                IconButton(onClick = dismiss, modifier = if (compactControls) Modifier.size(40.dp) else Modifier) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(Res.string.accessibility_close))
                }
            }
        // Only controls scroll on short screens; the browser owns its bounded viewport.
        Column(Modifier.heightIn(max = controlsMaxHeight).verticalScroll(controlsScroll).then(controlsPadding)) {
            if (shownLemmas.isNotEmpty() || !isOriginal) {
                FlowRow(modifier = Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) { wordPills(compactControls) }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconToggleButton(checked = settings.cloudTranslationEnabled, onCheckedChange = { enabled ->
                    vm.action { vm.container.settings.setCloudTranslationEnabled(enabled) }
                }, modifier = Modifier.size(40.dp)) {
                    Icon(if (settings.cloudTranslationEnabled) Icons.Default.Cloud else Icons.Default.CloudOff,
                        contentDescription = stringResource(Res.string.ai_model_translation))
                }
                TooltipBox(positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                    tooltip = { PlainTooltip { Text(stringResource(if (savedState.exactEntry != null) Res.string.accessibility_vocabulary_saved else Res.string.accessibility_save_vocabulary)) } },
                    state = rememberTooltipState()) {
                    MaterialFilledTonalIconButton(onClick = { showWordEditor = !showWordEditor }, modifier = Modifier.size(40.dp)) {
                        Icon(if (savedState.exactEntry != null) Icons.Default.BookmarkAdded else Icons.Default.BookmarkAdd,
                            contentDescription = stringResource(if (savedState.exactEntry != null) Res.string.accessibility_vocabulary_saved else Res.string.accessibility_save_vocabulary))
                    }
                }
                if (!compactControls) {
                    TooltipBox(positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                        tooltip = { PlainTooltip { Text(stringResource(Res.string.dictionary_edit_word)) } },
                        state = rememberTooltipState()) {
                        MaterialIconButton(onClick = { showWordEditor = !showWordEditor }, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Default.Edit, contentDescription = stringResource(Res.string.dictionary_edit_word))
                        }
                    }
                }
                TooltipBox(positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                    tooltip = { PlainTooltip { Text(stringResource(Res.string.accessibility_open_in_browser)) } },
                    state = rememberTooltipState()) {
                    MaterialIconButton(onClick = { provider?.let { uri.openUri(it.urlFor(word)) } }, enabled = provider != null, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Default.OpenInNew, contentDescription = stringResource(Res.string.accessibility_open_in_browser))
                    }
                }
                listen?.let { speak ->
                    TooltipBox(positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                        tooltip = { PlainTooltip { Text(stringResource(Res.string.selection_action_listen)) } },
                        state = rememberTooltipState()) {
                        MaterialIconButton(onClick = speak, modifier = Modifier.size(40.dp)) { Icon(Icons.Default.VolumeUp, contentDescription = stringResource(Res.string.selection_action_listen)) }
                    }
                }
                if ((assistant.isSupported || vm.container.assistantService.cloudConfigured(settings)) && selection.sentence.isNotBlank()) {
                    FilledTonalIconButton(onClick = { if (vm.container.assistantService.chosenProvider(settings) != null) showGrammarExplanation = true else if (assistant.isSupported) showAssistantDownloadDialog = true }, modifier = Modifier.size(40.dp)) {
                        Icon(AssistantIcon, contentDescription = stringResource(Res.string.assistant_explain_grammar), modifier = Modifier.size(20.dp))
                    }
                }
                run {
                    Box {
                        val currentSourceLabel = if (selectedDictionarySource == "own") {
                            stringResource(Res.string.dictionary_source_own)
                        } else selectedDictionarySource
                        // Tonal pill with a visible arrow so the source picker reads as a dropdown.
                        FilledTonalButton(
                            onClick = { sourceMenuExpanded = true },
                            contentPadding = PaddingValues(start = 8.dp, end = 2.dp),
                            modifier = Modifier.height(40.dp).semantics { contentDescription = currentSourceLabel }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val sourceIcon = dictionaryProviderIcon(selectedDictionarySource)
                                if (selectedDictionarySource == "own") {
                                    Image(painterResource(Res.drawable.about_launcher_logo), contentDescription = null, modifier = Modifier.size(24.dp))
                                } else if (sourceIcon != null) {
                                    Image(painterResource(sourceIcon), contentDescription = null, modifier = Modifier.size(24.dp))
                                } else {
                                    Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(22.dp))
                                }
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(24.dp))
                            }
                        }
                        EditorialActionMenu(expanded = sourceMenuExpanded, onDismissRequest = { sourceMenuExpanded = false }) {
                            if (lang.ownDictionaryAvailable) DropdownMenuItem(
                                text = { Text(stringResource(Res.string.dictionary_source_own)) },
                                leadingIcon = { Image(painterResource(Res.drawable.about_launcher_logo), null, Modifier.size(24.dp)) },
                                trailingIcon = { if (selectedDictionarySource == "own") Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = { selectSource("own") }
                            )
                            providers.forEach { item ->
                                DropdownMenuItem(
                                    text = { Text(item.name) },
                                    leadingIcon = {
                                        val icon = dictionaryProviderIcon(item.name)
                                        if (icon != null) Image(painterResource(icon), null, Modifier.size(24.dp))
                                        else Icon(Icons.Default.MenuBook, contentDescription = null)
                                    },
                                    trailingIcon = { if (selectedDictionarySource == item.name) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) },
                                    onClick = { selectSource(item.name) }
                                )
                            }
                        }
                    }
                }
                TooltipBox(positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
                    tooltip = { PlainTooltip { Text(stringResource(Res.string.pronunciation_clips)) } },
                    state = rememberTooltipState()) {
                    MaterialIconButton(onClick = { showPronunciation = true }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Default.OndemandVideo, contentDescription = stringResource(Res.string.pronunciation_clips))
                    }
                }
                if (showPronunciation) PronunciationClipsDialog(vm, settings, lang, word, openVideo = { id, start -> showPronunciation = false; vm.container.watchRequests.tryEmit(id to start) }) { showPronunciation = false }
            }
            val saveWord: () -> Unit = {
                if (!saving) {
                    val snapshotWord = word
                    val snapshotMeaning = meaning.trim()
                    val snapshotList = selectedListId
                    val example = ownLookup.entries.asSequence().flatMap { it.senses.asSequence() }
                        .firstOrNull { sense -> sense.en == snapshotMeaning || sense.fa == snapshotMeaning }
                        ?.examples?.firstOrNull()?.text.orEmpty()
                    val cardSentence = dictionaryCardText(savedState.exactEntry?.sentence?.takeIf { it.isNotBlank() } ?: selection.sentence, example)
                    val entry = savedState.exactEntry?.copy(meaning = snapshotMeaning, meaningLang = meaningTarget, listId = snapshotList)
                        ?: VocabEntry(lang = lang.code, textId = text.id.takeIf { it > 0 }, word = snapshotWord, sentence = cardSentence,
                            meaning = snapshotMeaning, meaningLang = meaningTarget, listId = snapshotList)
                    saving = true
                    vm.action {
                        try {
                            // Recheck after dispatch: the first database emission may have arrived
                            // between opening the sheet and this tap.
                            val currentEntries = vm.container.vocab.getAll(lang.code)
                            val existing = dictionarySavedState(currentEntries, lang,
                                text.id.takeIf { it > 0 }, snapshotWord, selection.sentence).exactEntry
                            val preservedSentence = existing?.sentence?.takeIf { it.isNotBlank() } ?: cardSentence
                            val toSave = existing?.copy(meaning = snapshotMeaning, meaningLang = meaningTarget, listId = snapshotList,
                                sentence = preservedSentence) ?: entry.copy(sentence = preservedSentence)
                            val stored = if (toSave.id == 0L) toSave.copy(id = vm.container.vocab.insert(toSave))
                                else { vm.container.vocab.update(toSave); toSave }
                            vm.container.cache.put("dictionary:last-list:${lang.code}", snapshotList?.toString().orEmpty())
                            if (currentWord == snapshotWord) {
                                justSaved = stored
                                deletedIds = deletedIds - stored.id
                                saved = meaning.trim() == snapshotMeaning && selectedListId == snapshotList
                            }
                        } finally { saving = false }
                    }
                }
            }
            val meaningAlternatives: @Composable () -> Unit = {
                if (alternatives.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    MeaningOptionPills(alternatives.take(8), meaning, meaningTarget, sourceIcon = { option -> TranslationSourceIcon(optionSources[option.text]) }) { option ->
                        meaning = option.text
                        meaningEdited = true
                        ownMeaningSource = optionSources[option.text]
                        meaningEngine = "own-dictionary"
                        saved = false
                    }
                }
            }

            if (showWordEditor) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = meaning,
                    onValueChange = { meaning = it; meaningEdited = true; meaningEngine = ""; ownMeaningSource = null; saved = false },
                    placeholder = { Text(stringResource(if (meaningTarget == Languages.PERSIAN.code) Res.string.dictionary_meaning_persian else Res.string.dictionary_meaning_english)) },
                    trailingIcon = {
                        if (autoTranslating) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.merge(contentStyle(meaning)).copy(fontFamily = readerContentFamily(meaning))
                )
                Spacer(Modifier.width(10.dp))
                FilledIconButton(
                    onClick = saveWord,
                    enabled = !saving,
                    modifier = Modifier.size(if (compactControls) 40.dp else 48.dp)
                ) {
                    Icon(
                        if (saved) Icons.Default.Check else Icons.Default.Save,
                        contentDescription = stringResource(
                            if (saved) Res.string.accessibility_vocabulary_saved
                            else Res.string.accessibility_save_vocabulary
                        )
                    )
                }
              }

            if (!saved && savedState.exactEntry == null) {
                if (meaningEngine == "own-dictionary" && ownMeaningSource != null) TranslationSourceIcon(ownMeaningSource)
                else TranslationSourceIcon(com.ziaee.zabankhan.ui.translationSource(meaningEngine), meaningEngine)
            }
            meaningAlternatives()

            // One quiet line of details: the list it's filed in, where else it was saved, delete.
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box {
                    TextButton(
                        onClick = { listMenuExpanded = true },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                    ) {
                        Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            lists.find { it.id == selectedListId }?.let { vocabDeckPath(it, lists) } ?: stringResource(Res.string.vocab_list_uncategorized),
                            style = MaterialTheme.typography.labelLarge
                        )
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    EditorialActionMenu(expanded = listMenuExpanded, onDismissRequest = { listMenuExpanded = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.vocab_list_uncategorized)) },
                            trailingIcon = { if (selectedListId == null) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) },
                            onClick = { selectedListId = null; saved = false; listMenuExpanded = false }
                        )
                        lists.forEach { l ->
                            DropdownMenuItem(
                                text = { Text(vocabDeckPath(l, lists)) },
                                trailingIcon = { if (selectedListId == l.id) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) },
                                onClick = { selectedListId = l.id; saved = false; listMenuExpanded = false }
                            )
                        }
                        ActionMenuDivider()
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.vocab_list_new)) },
                            leadingIcon = { Icon(Icons.Default.Add, null) },
                            onClick = { listMenuExpanded = false; showNewListDialog = true }
                        )
                    }
                }
                SavedElsewhereBadge(savedState.otherContextCount, Modifier.padding(start = 8.dp))
                Spacer(Modifier.weight(1f))
                if (saved && savedState.exactEntry != null) {
                    IconButton(
                        onClick = {
                            savedState.exactEntry?.let { entry ->
                                vm.action {
                                    vm.container.vocab.delete(entry)
                                    deletedIds = deletedIds + entry.id
                                    justSaved = null
                                    saved = false
                                }
                            }
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            Icons.Default.DeleteOutline,
                            contentDescription = stringResource(Res.string.accessibility_delete),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (selectedDictionarySource == "own") {
                OwnDictionaryBlock(ownLookup, lang, meaningTarget, vm, text.id.takeIf { it > 0 } ?: 0, selection.sentence,
                    speak = { tts.togglePronounce(it, lang.code, settings) }, onLookup = { openFromEntry(it, null) },
                    loading = !ownLoaded, failed = ownLookupFailed,
                    onFamilyLookup = { openFromEntry(it.word, it) })
            }


        }
        if (selectedDictionarySource != "own" && provider != null && url != null) {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                DictionaryWebView(url, Modifier.fillMaxSize(), onFailed = { webViewFailed = true })
                if (webViewFailed) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                            Text(stringResource(Res.string.dictionary_webview_unavailable), textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
      }
    }
    if (showNewListDialog) {
        var newListName by remember { mutableStateOf("") }
        CoversVideo()
        AlertDialog(
            onDismissRequest = { showNewListDialog = false },
            title = { Text(stringResource(Res.string.vocab_list_new)) },
            text = {
                OutlinedTextField(
                    value = newListName,
                    onValueChange = { newListName = it },
                    label = { Text(stringResource(Res.string.vocab_list_name_field)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(enabled = newListName.isNotBlank(), onClick = {
                    vm.action { selectedListId = vm.container.vocab.insertList(VocabList(lang = lang.code, name = newListName.trim())); saved = false }
                    showNewListDialog = false
                }) { Text(stringResource(Res.string.action_create)) }
            },
            dismissButton = {
                TextButton(onClick = { showNewListDialog = false }) { Text(stringResource(Res.string.action_cancel)) }
            }
        )
    }
    if (showAssistantDownloadDialog) {
        CoversVideo()
        AlertDialog(
            onDismissRequest = { showAssistantDownloadDialog = false },
            title = { Text(stringResource(Res.string.assistant_settings_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(Res.string.assistant_download_prompt, (assistant.recommendedModel ?: assistant.models.firstOrNull())?.sizeGb.orEmpty()))
                    Text(
                        stringResource(Res.string.assistant_voice_tip),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    when (val state = assistantState) {
                        is AssistantState.Downloading -> {
                            LinearProgressIndicator(progress = { state.progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                            Text("${(state.progress.coerceIn(0f, 1f) * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                        }
                        is AssistantState.Error -> Text(state.message, color = MaterialTheme.colorScheme.error)
                        else -> Unit
                    }
                }
            },
            confirmButton = {
                if (assistantState !is AssistantState.Downloading) TextButton(onClick = assistant::download) {
                    Text(stringResource(Res.string.assistant_download))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    if (assistantState is AssistantState.Downloading) assistant.cancelDownload()
                    showAssistantDownloadDialog = false
                }) { Text(stringResource(if (assistantState is AssistantState.Downloading) Res.string.cancel else Res.string.action_cancel)) }
            }
        )
    }
    if (showGrammarExplanation) {
        GrammarExplanationSheet(
            word = selection.word,
            sentence = selection.sentence,
            language = lang,
            threadKey = text.id.takeIf { it > 0 }?.let { "text:$it" } ?: "dict:${selection.word}",
            onDismiss = { showGrammarExplanation = false },
        )
    }
}

// Opens an empty chat with the sentence as context; the learner asks their own question.
@Composable
private fun GrammarExplanationSheet(
    word: String,
    sentence: String,
    language: LanguageSpec,
    threadKey: String,
    onDismiss: () -> Unit,
) {
    AssistantChatSheet(
        context = AssistantContext(title = sentence.take(40), text = sentence, languageCode = language.code, selection = word, threadKey = threadKey),
        onDismiss = onDismiss,
    )
}

@Composable
private fun WordPill(text: String, modifier: Modifier = Modifier, compact: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = modifier
    ) {
        Text(
            text,
            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = if (compact) 4.dp else 6.dp)
        )
    }
}


@Composable
fun DictionarySheet(vm: AppViewModel, settings: AppSettings, text: TextDocument, selection: ReaderSelection,
    words: List<VocabEntry>, highlights: List<HighlightEntry>, dismiss: () -> Unit,
    listen: (() -> Unit)? = null, listenFromHere: (() -> Unit)? = null, shadow: (() -> Unit)? = null) {
    ReaderReferenceTheme(settings.uiLang, settings.themeMode) {
        ReferenceDictionarySheet(vm, settings, text, selection, words, highlights, dismiss, listen, listenFromHere, shadow)
    }
}

@Composable
fun DictionaryPane(vm: AppViewModel, settings: AppSettings, text: TextDocument, selection: ReaderSelection,
    words: List<VocabEntry>, highlights: List<HighlightEntry>, dismiss: () -> Unit,
    listen: (() -> Unit)? = null, listenFromHere: (() -> Unit)? = null, shadow: (() -> Unit)? = null,
    modifier: Modifier = Modifier, compactControls: Boolean = false) {
    ReaderReferenceTheme(settings.uiLang, settings.themeMode) {
        ReferenceDictionaryPane(vm, settings, text, selection, words, highlights, dismiss, listen, listenFromHere, shadow, modifier, compactControls)
    }
}

private fun dictionaryProviderIcon(name: String): DrawableResource? = when (name) {
    "WordReference" -> Res.drawable.ic_dict_wordreference
    "Reverso Conjugaison" -> Res.drawable.ic_dict_reverso
    "B-amooz" -> Res.drawable.ic_dict_bamooz
    "Glosbe" -> Res.drawable.ic_dict_glosbe
    "Larousse" -> Res.drawable.ic_dict_larousse
    "Linguee" -> Res.drawable.ic_dict_linguee
    "Wiktionary" -> Res.drawable.ic_dict_wiktionary
    else -> null
}
