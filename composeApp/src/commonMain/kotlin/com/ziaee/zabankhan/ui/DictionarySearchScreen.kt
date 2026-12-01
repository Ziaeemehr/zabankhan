package com.ziaee.zabankhan.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
import kotlinx.coroutines.flow.collectLatest
import org.jetbrains.compose.resources.stringResource

private data class DictionarySearchPreview(
    val headword: DictionaryHeadword,
    val ipa: String,
    val persianMeaning: String = "",
    val entry: Entry? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DictionarySearchDialog(vm: AppViewModel, settings: AppSettings, onDismiss: () -> Unit) {
    val lang = settings.learningLang?.let(Languages::byCode) ?: return
    val tts = remember { createTts() }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<DictionaryHeadword?>(null) }
    var lookup by remember(selected, lang, settings.meaningLang) { mutableStateOf<DictionaryLookup?>(null) }
    var completedSearch by remember(lang) { mutableStateOf<Pair<String, Result<List<DictionarySearchPreview>>>?>(null) }
    val search = completedSearch?.takeIf { it.first == query }?.second
    val results = search?.getOrNull().orEmpty()
    val target = settings.meaningLang
    val dictionary = vm.container.ownDictionary
    LaunchedEffect(dictionary, lang) {
        snapshotFlow { query }.collectLatest { input ->
            completedSearch = null
            if (input.isBlank()) return@collectLatest
            delay(200)
            val result = try {
                val previews = if (hasPersianSearchInput(input)) {
                    dictionary.searchPersian(input, lang).map { DictionarySearchPreview(it.headword, it.ipa, it.meaning) }
                } else {
                    dictionary.search(input, lang).map {
                        DictionarySearchPreview(DictionaryHeadword(it.word, it.pos), it.ipa, entry = it)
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
            vm.container.ownDictionary.lookup(entry.word, lang, exactEntry = entry)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            DictionaryLookup(entry.word, results.filter { it.headword == entry }.mapNotNull { it.entry }, emptyList(), emptyList())
        }
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(Res.string.own_search)) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 620.dp)) {
                EditorialSearchEntry(
                    value = query,
                    onValueChange = { query = it; selected = null },
                    hint = stringResource(Res.string.own_search_hint, lang.nativeName),
                    keyboardOptions = KeyboardOptions.Default.copy(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {}),
                )
                val current = lookup
                if (current != null) {
                    val scroll = rememberScrollState()
                    LaunchedEffect(current) { scroll.scrollTo(0) }
                    Column(Modifier.weight(1f).verticalScroll(scroll)) {
                        OwnDictionaryBlock(
                            current, lang, target, vm, 0L, "",
                            speak = { tts.togglePronounce(it, lang.code, settings) },
                            onLookup = { word -> query = word; selected = null },
                            onFamilyLookup = { selected = it; query = it.word },
                        )
                    }
                } else Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    when {
                        (query.isNotBlank() && search == null) || selected != null -> Text(stringResource(Res.string.own_searching), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        search?.isFailure == true -> Text(stringResource(Res.string.own_search_error), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
                        query.isNotBlank() && results.isEmpty() -> Text(stringResource(Res.string.own_no_entry), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else -> results.forEach { entry ->
                            TextButton(onClick = { selected = entry.headword }) {
                                Column(Modifier.weight(1f)) {
                                    Text(entry.headword.word, style = contentStyle(entry.headword.word))
                                    val pos = partOfSpeechResource(entry.headword.pos)?.let { stringResource(it) } ?: entry.headword.pos
                                    if (pos.isNotBlank()) Text(pos, style = MaterialTheme.typography.labelSmall.merge(contentStyle(pos)))
                                    if (entry.persianMeaning.isNotBlank()) {
                                        Text(
                                            entry.persianMeaning, Modifier.fillMaxWidth(),
                                            style = contentStyle(entry.persianMeaning), textAlign = TextAlign.Right,
                                        )
                                    }
                                }
                                if (entry.ipa.isNotBlank()) Text(entry.ipa, style = contentStyle(entry.ipa))
                            }
                        }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
        dismissButton = { if (selected != null) TextButton(onClick = { selected = null; lookup = null }) { Text(stringResource(Res.string.own_search_results)) } })
}
