package com.ziaee.zabankhan.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.dictionary.*
import com.ziaee.zabankhan.lang.*
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.speech.createTts
import com.ziaee.zabankhan.speech.togglePronounce
import com.ziaee.zabankhan.ui.reader.partOfSpeechResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collectLatest
import org.jetbrains.compose.resources.stringResource

private data class DictionarySearchPreview(
    val headword: DictionaryHeadword,
    val ipa: String,
    val persianMeaning: String,
    val entry: Entry? = null,
)

@Composable
fun DictionarySearchDialog(vm: AppViewModel, settings: AppSettings, onDismiss: () -> Unit) {
    if (settings.learningLang?.let(Languages::byCode) == null) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.own_search)) },
        text = { DictionarySearchContent(vm, settings, Modifier.heightIn(max = 620.dp)) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

@Composable
fun DictionarySearchScreen(
    vm: AppViewModel,
    settings: AppSettings,
    onBack: () -> Unit,
    showClose: Boolean = false,
) {
    Scaffold(topBar = {
        val title = stringResource(Res.string.own_search)
        if (showClose) {
            EditorialTopAppBar(
                title = title, back = onBack, backIcon = Icons.Default.Close,
                backLabel = stringResource(Res.string.action_close),
            )
        } else {
            EditorialTopAppBar(title = title, back = onBack)
        }
    }) { padding ->
        DictionarySearchContent(vm, settings, Modifier.fillMaxSize().padding(padding)
            .consumeWindowInsets(padding).imePadding().padding(start = 16.dp, end = 16.dp, top = 8.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
@Composable
fun DictionarySearchContent(vm: AppViewModel, settings: AppSettings, modifier: Modifier = Modifier, initialQuery: String = "") {
    val lang = settings.learningLang?.let(Languages::byCode) ?: return
    val tts = remember { createTts() }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var query by remember(lang, initialQuery) { mutableStateOf(initialQuery) }
    var selected by remember(lang, initialQuery) { mutableStateOf<DictionaryHeadword?>(null) }
    var lookup by remember(selected, lang, settings.meaningLang) { mutableStateOf<DictionaryLookup?>(null) }
    var completedSearch by remember(lang, initialQuery) { mutableStateOf<Pair<String, Result<List<DictionarySearchPreview>>>?>(null) }
    val search = completedSearch?.takeIf { it.first == query }?.second
    val results = search?.getOrNull().orEmpty()
    val target = settings.meaningLang
    val dictionary = vm.container.ownDictionary
    val listState = key(query) { rememberLazyListState() }
    // Entries left by tapping an expression or relative, with the scroll position to come back to.
    var trail by remember(lang, initialQuery) { mutableStateOf(emptyList<Pair<DictionaryHeadword, Int>>()) }
    var restoreScroll by remember { mutableStateOf(0) }
    fun selectHeadword(headword: DictionaryHeadword) {
        val recent = lang.code to headword
        vm.recentDictionaryHeadwords = (listOf(recent) + vm.recentDictionaryHeadwords.filterNot { it == recent }).take(8)
        keyboard?.hide()
        selected = headword
    }
    fun openFromEntry(next: DictionaryHeadword, scroll: Int) {
        selected?.let { trail = trail + (it to scroll) }
        selectHeadword(next)
    }
    val scope = rememberCoroutineScope()
    /** A synonym or any tapped word: its entry (same part of speech first), or the results when it has none. */
    fun openWord(word: String, scroll: Int) {
        val from = selected
        scope.launch {
            val entries = try {
                dictionary.lookup(word, lang).entries
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                emptyList()
            }
            if (selected != from) return@launch
            val entry = entries.firstOrNull { it.pos == from?.pos } ?: entries.firstOrNull()
            if (entry != null) openFromEntry(DictionaryHeadword(entry.word, entry.pos), scroll)
            else { query = word; selected = null; trail = emptyList() }
        }
    }

    LaunchedEffect(focusRequester) { focusRequester.requestFocus() }
    LaunchedEffect(dictionary, lang, initialQuery) {
        snapshotFlow { query }.collectLatest { input ->
            completedSearch = null
            if (input.isBlank()) return@collectLatest
            delay(200)
            val result = try {
                val previews = if (hasPersianSearchInput(input)) {
                    dictionary.searchPersian(input, lang).map { DictionarySearchPreview(it.headword, it.ipa, it.meaning) }
                } else {
                    dictionary.search(input, lang).map {
                        DictionarySearchPreview(
                            DictionaryHeadword(it.word, it.pos), it.ipa,
                            it.senses.firstOrNull { sense -> sense.fa.isNotBlank() }?.fa.orEmpty(),
                            entry = it,
                        )
                    }
                }
                Result.success(previews)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Result.failure(failure)
            }
            completedSearch = input to result
        }
    }
    LaunchedEffect(selected, lang, target) {
        val entry = selected ?: return@LaunchedEffect
        lookup = try {
            dictionary.lookup(entry.word, lang, exactEntry = entry)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            DictionaryLookup(entry.word, results.filter { it.headword == entry }.mapNotNull { it.entry }, emptyList(), emptyList())
        }
    }
    val hint = stringResource(Res.string.own_search_hint, lang.nativeName)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        EditorialSearchEntry(
            value = query,
            onValueChange = { query = it; selected = null; trail = emptyList() },
            modifier = Modifier.focusRequester(focusRequester),
            hint = hint,
            trailingIcon = {
                if (query.isNotEmpty()) EditorialIconButton(
                    onClick = { query = ""; selected = null; trail = emptyList(); focusRequester.requestFocus() },
                    icon = Icons.Default.Close,
                    contentDescription = stringResource(Res.string.action_clear),
                )
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        )
        val previous = trail.lastOrNull()
        fun back() {
            trail = trail.dropLast(1)
            restoreScroll = previous?.second ?: 0
            selected = previous?.first
        }
        BackHandler(enabled = selected != null) { back() }
        val current = lookup
        if (current != null) {
            val scroll = rememberScrollState()
            LaunchedEffect(current) { scroll.scrollToWhenReady(restoreScroll); restoreScroll = 0 }
            Column(Modifier.weight(1f).verticalScroll(scroll)) {
                OwnDictionaryBlock(
                    current, lang, target, vm, 0L, "",
                    speak = { tts.togglePronounce(it, lang.code, settings) },
                    title = {
                        TextButton(onClick = ::back, contentPadding = PaddingValues(horizontal = 4.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (previous != null) stringResource(Res.string.own_back_to, previous.first.word) else stringResource(Res.string.own_search_results))
                        }
                    },
                    onLookup = { openWord(it, scroll.value) },
                    onFamilyLookup = { openFromEntry(it, scroll.value) },
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when {
                    selected != null || (query.isNotBlank() && search == null) -> item {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(stringResource(Res.string.own_searching), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    query.isBlank() -> item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val recent = vm.recentDictionaryHeadwords.filter { it.first == lang.code }
                            if (recent.isNotEmpty()) {
                                EditorialSectionHeader(stringResource(Res.string.own_search_recent))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    recent.forEach { (_, headword) ->
                                        SuggestionChip(
                                            onClick = { selectHeadword(headword) },
                                            label = { Text(headword.word, style = contentStyle(headword.word)) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    search?.isFailure == true -> item {
                        Text(stringResource(Res.string.own_search_error), color = MaterialTheme.colorScheme.error)
                    }
                    results.isEmpty() -> item {
                        Text(stringResource(Res.string.own_no_entry), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    else -> items(results) { entry ->
                        EditorialCard(onClick = { selectHeadword(entry.headword) }) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    val word = entry.headword.word
                                    Text(word, Modifier.fillMaxWidth(), style = contentStyle(word),
                                        fontSize = MaterialTheme.typography.titleMedium.fontSize, textAlign = TextAlign.Start)
                                    val pos = partOfSpeechResource(entry.headword.pos)?.let { stringResource(it) } ?: entry.headword.pos
                                    if (pos.isNotBlank()) Text(pos, style = contentStyle(pos), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (entry.ipa.isNotBlank()) Text(entry.ipa, style = contentStyle(entry.ipa))
                                    if (entry.persianMeaning.isNotBlank()) {
                                        Text(entry.persianMeaning, Modifier.fillMaxWidth(),
                                            style = contentStyle(entry.persianMeaning), textAlign = TextAlign.Start)
                                    }
                                }
                                EditorialIconButton(
                                    onClick = { tts.togglePronounce(entry.headword.word, lang.code, settings) },
                                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = stringResource(Res.string.speech_listen),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
