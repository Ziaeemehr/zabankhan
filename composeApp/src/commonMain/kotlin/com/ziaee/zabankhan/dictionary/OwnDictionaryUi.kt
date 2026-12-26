package com.ziaee.zabankhan.dictionary

import androidx.lifecycle.viewModelScope
import com.ziaee.zabankhan.ui.ActionMenuDivider
import com.ziaee.zabankhan.ui.EditorialActionMenu
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.rotate
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.contentStyle
import com.ziaee.zabankhan.ui.TappableLearningText
import com.ziaee.zabankhan.ui.reader.partOfSpeechResource
import com.ziaee.zabankhan.ui.TranslationSourceIcon
import com.ziaee.zabankhan.ui.theme.ZabankhanDesign
import com.ziaee.zabankhan.translate.ExampleSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.ziaee.zabankhan.ui.theme.FontScale

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun OwnDictionaryBlock(lookup: DictionaryLookup, lang: LanguageSpec, target: String, vm: AppViewModel,
    textId: Long, sentence: String, speak: (String) -> Unit, onLookup: (String) -> Unit,
    loading: Boolean = false, failed: Boolean = false,
    /** Takes the place of the dictionary's name beside the language buttons. */
    title: (@Composable () -> Unit)? = null,
    onFamilyLookup: (DictionaryHeadword) -> Unit) {
    // The dictionary has its own font-size setting, applied on top of the system font size.
    val settings by vm.settings.collectAsState()
    val scale = FontScale.entries.firstOrNull { it.name == settings?.dictionaryFontScale }?.multiplier ?: 1f
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * scale)) {
        OwnDictionaryBlockContent(lookup, lang, target, vm, textId, sentence, speak, onLookup, loading, failed, title, onFamilyLookup)
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun OwnDictionaryBlockContent(lookup: DictionaryLookup, lang: LanguageSpec, target: String, vm: AppViewModel,
    textId: Long, sentence: String, speak: (String) -> Unit, onLookup: (String) -> Unit,
    loading: Boolean, failed: Boolean, title: (@Composable () -> Unit)?,
    onFamilyLookup: (DictionaryHeadword) -> Unit) {
    val entries = lookup.entries + lookup.idioms
    val settings by vm.settings.collectAsState()
    settings?.let { loaded ->
        DictionarySectionMemory.bind(loaded.expandedDictionarySections) { sections ->
            vm.viewModelScope.launch { vm.container.settings.setExpandedDictionarySections(sections) }
        }
    }
    var localChoice by remember(lookup.query) { mutableStateOf<String?>(null) }
    val effectiveTarget = localChoice ?: settings?.dictionaryMeaningLang?.ifBlank { target } ?: target
    val hasMonolingualDefinitions = entries.any { it.learner != null || it.monolingualDefinitions.isNotEmpty() || it.wordFamily.isNotEmpty() }
    val monolingualSelected = effectiveTarget == lang.code && lang.monolingualPackId != null
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (title != null) title()
        else Text(stringResource(Res.string.own_dictionary_title), Modifier.align(Alignment.CenterVertically), style = MaterialTheme.typography.titleSmall)
        listOf(Languages.PERSIAN.code to "فا", Languages.ENGLISH.code to "EN").forEach { (code, label) ->
            TextButton(onClick = {
                localChoice = code; vm.action { vm.container.settings.setDictionaryMeaningLang(code) }
            }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                Text(label, color = if (effectiveTarget == code) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (lang.monolingualPackId != null) TextButton(onClick = {
            localChoice = lang.code; vm.action { vm.container.settings.setDictionaryMeaningLang(lang.code) }
        }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
            Text(lang.code.uppercase(), color = if (monolingualSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (monolingualSelected && !hasMonolingualDefinitions) {
        Text(stringResource(Res.string.own_no_entry), Modifier.fillMaxWidth().padding(vertical = 12.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        return
    }
    if (entries.isEmpty()) {
        DictionaryMachineFallback(lookup.query, lang.code, effectiveTarget, sentence, textId, vm,
            settings?.let(vm.container::translations), loading, failed)
        return
    }
    val vocabEntries by remember(lang.code) { vm.container.vocab.observeAll(lang.code) }.collectAsState(emptyList())
    val lists by remember(lang.code) { vm.container.vocab.observeLists(lang.code) }.collectAsState(emptyList())
    val translations = remember(effectiveTarget, settings) { settings?.let(vm.container::translations) }
    val meaningsState = key(lookup, effectiveTarget, translations, vm.container.ownDictionary) {
        val state by produceState(false to emptyMap<Long, List<SenseMeaning>>(), lookup, effectiveTarget, translations, vm.container.ownDictionary) {
            value = false to emptyMap()
            val repository = translations ?: return@produceState
            value = true to entries.associate { it.id to vm.container.ownDictionary.senseMeanings(it, effectiveTarget, repository) }
        }
        state
    }
    val meanings = meaningsState.second
    if (meaningsState.first && entries.none { entry ->
            entry.wordFamily.isNotEmpty() || entry.monolingualDefinitions.isNotEmpty() ||
                meanings[entry.id].orEmpty().any { it.text.isNotBlank() }
        } &&
        !monolingualSelected) {
        DictionaryMachineFallback(lookup.query, lang.code, effectiveTarget, sentence, textId, vm,
            translations, loading = false, failed = false)
        return
    }
    val familyEntries = entries.distinctBy { it.id }.take(8).filter { it.wordFamily.isNotEmpty() }
    val dictionary = vm.container.ownDictionary
    val families by key(familyEntries, lang, dictionary) {
        produceState(emptyMap<Long, List<Entry>>()) {
            for (entry in familyEntries) {
                val relatives = try {
                    dictionary.wordFamily(entry, lang)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyList()
                }
                value = value + (entry.id to relatives)
            }
        }
    }
    val familySection: @Composable (Entry) -> Unit = { entry ->
        WordFamilySection(entry, families[entry.id].orEmpty(), lang, effectiveTarget, onFamilyLookup)
    }
    if (lookup.via.isNotEmpty()) {
        val names = formCodeNames(lang)
        // Verb forms can match a dozen analyses; two short lines keep the entry on the first screen, a tap shows them all.
        var showAll by remember(lookup) { mutableStateOf(false) }
        var cut by remember(lookup) { mutableStateOf(lookup.via.size > 2) }
        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
            Row(
                Modifier.fillMaxWidth().then(if (cut) Modifier.clickable(role = Role.Button) { showAll = !showAll } else Modifier)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    (if (showAll) lookup.via else lookup.via.take(2)).forEach { redirect ->
                        val codes = redirect.labels.filter { it != "form" }
                        val line = listOf("${redirect.form} → ${redirect.lemma}", formLabelText(codes.joinToString(";")) { names[it] ?: it })
                            .filter(String::isNotBlank).joinToString(" · ")
                        Text(
                            line, style = sizedContentStyle(line, MaterialTheme.typography.bodyMedium),
                            maxLines = if (showAll) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis,
                            onTextLayout = { if (it.hasVisualOverflow) cut = true },
                        )
                    }
                }
                if (cut) Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.rotate(if (showAll) 180f else 0f))
            }
        }
    }
    val shownEntries = entries.distinctBy { it.id }
        .filter { !monolingualSelected || it.learner != null || it.monolingualDefinitions.isNotEmpty() || it.wordFamily.isNotEmpty() }.take(8)
    shownEntries.forEachIndexed { index, entry ->
        CompactEntryCard(entry, meanings[entry.id].orEmpty(), lang, effectiveTarget, monolingualSelected, vm, textId, sentence, speak, onLookup, onFamilyLookup,
            vocabEntries, lists, initiallyExpanded = index == 0) { familySection(entry) }
    }
    if (monolingualSelected) Text(stringResource(Res.string.own_dictionary_french_attribution), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    HorizontalDivider()
}

@Composable
private fun DictionaryMachineFallback(
    query: String, source: String, target: String, sentence: String, textId: Long, vm: AppViewModel,
    repository: com.ziaee.zabankhan.translate.TranslationRepository?, loading: Boolean, failed: Boolean,
) {
    var translated by remember(query, source, target, sentence) { mutableStateOf<com.ziaee.zabankhan.translate.ExampleTranslation?>(null) }
    var translating by remember(query, source, target, sentence) { mutableStateOf(false) }
    var saving by remember(query, source, target, sentence) { mutableStateOf(false) }
    val vocabEntries by remember(source) { vm.container.vocab.observeAll(source) }.collectAsState(emptyList())
    LaunchedEffect(query, source, target, sentence, loading, failed, repository) {
        translated = null
        if (loading || failed || query.isBlank() || repository == null) return@LaunchedEffect
        translating = true
        try {
            translated = repository.dictionaryFallback(query, source, target, sentence.takeIf { it.isNotBlank() })
                .getOrNull()?.takeIf { it.text.isNotBlank() }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { translated = null }
        finally { translating = false }
    }
    when {
        loading -> Text(stringResource(Res.string.own_searching), Modifier.fillMaxWidth().padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        failed -> Text(stringResource(Res.string.own_search_error), Modifier.fillMaxWidth().padding(vertical = 12.dp), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        translating -> Text(stringResource(Res.string.translation_loading), Modifier.fillMaxWidth().padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        translated != null -> Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
            val value = requireNotNull(translated)
            val savedEntry = vocabEntries.firstOrNull { it.lang == source && it.word.equals(query, true) &&
                it.meaningLang == target && it.meaning == value.text && it.sentence == sentence }
            SelectionContainer(Modifier.weight(1f)) { Text(value.text, style = sizedContentStyle(value.text, MaterialTheme.typography.bodyLarge)) }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                TranslationSourceIcon(value)
                Text(stringResource(Res.string.own_dictionary_machine_translation), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                IconButton(enabled = !saving, onClick = {
                    saving = true
                    vm.action {
                        try {
                            if (savedEntry != null) vm.container.vocab.delete(savedEntry)
                            else vm.container.vocab.insert(com.ziaee.zabankhan.data.VocabEntry(lang = source,
                                textId = textId.takeIf { it > 0L }, word = query, sentence = sentence,
                                meaning = value.text, meaningLang = target))
                        } finally { saving = false }
                    }
                }) {
                    Icon(if (savedEntry != null) Icons.Filled.Bookmark else Icons.Outlined.BookmarkAdd,
                        contentDescription = stringResource(if (savedEntry != null) Res.string.own_remove_from_leitner else Res.string.own_add_to_leitner))
                }
            }
        }
        else -> Text(stringResource(Res.string.own_no_entry), Modifier.fillMaxWidth().padding(vertical = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

private val germanTenseResources = linkedMapOf(
    "pres" to Res.string.own_form_pres,
    "preterite" to Res.string.own_de_preterite,
    "perfect" to Res.string.own_de_perfect,
    "pluperfect" to Res.string.own_de_pluperfect,
    "fut" to Res.string.own_de_future_i,
    "future_ii" to Res.string.own_de_future_ii,
    "subjunctive_i" to Res.string.own_de_subjunctive_i,
    "subjunctive_ii" to Res.string.own_de_subjunctive_ii,
    "subjunctive_present" to Res.string.own_de_subjunctive_present,
    "subjunctive_preterite" to Res.string.own_de_subjunctive_preterite,
    "subjunctive_perfect" to Res.string.own_de_subjunctive_perfect,
    "subjunctive_pluperfect" to Res.string.own_de_subjunctive_pluperfect,
    "subjunctive_future" to Res.string.own_de_subjunctive_future_i,
    "subjunctive_future_ii" to Res.string.own_de_subjunctive_future_ii,
    "imperative" to Res.string.own_form_imp,
)

private val spanishTenseResources = linkedMapOf(
    "pres" to Res.string.own_form_pres,
    "preterite" to Res.string.own_es_preterite,
    "impf" to Res.string.own_form_impf,
    "fut" to Res.string.own_form_fut,
    "cond" to Res.string.own_form_cond,
    "present_perfect" to Res.string.own_es_present_perfect,
    "subjunctive_present" to Res.string.own_de_subjunctive_present,
    "subjunctive_imperfect" to Res.string.own_es_subjunctive_imperfect,
    "subjunctive_imperfect_se" to Res.string.own_es_subjunctive_imperfect_se,
    "imperative" to Res.string.own_form_imp,
)

private val italianTenseResources = linkedMapOf(
    "pres" to Res.string.own_form_pres,
    "impf" to Res.string.own_it_imperfect,
    "past_historic" to Res.string.own_it_past_historic,
    "fut" to Res.string.own_form_fut,
    "cond" to Res.string.own_form_cond,
    "present_perfect" to Res.string.own_it_present_perfect,
    "subjunctive_present" to Res.string.own_de_subjunctive_present,
    "subjunctive_imperfect" to Res.string.own_it_subjunctive_imperfect,
    "imperative" to Res.string.own_form_imp,
)

private val russianTenseResources = linkedMapOf(
    "pres" to Res.string.own_form_pres,
    "fut" to Res.string.own_form_fut,
    "past" to Res.string.own_form_past,
    "imperative" to Res.string.own_form_imp,
)

/** Row labels of a tense: the Russian past agrees in gender, and its imperative has two forms. */
internal fun dictionaryTensePronouns(tense: String, lang: LanguageSpec): List<String> = when {
    lang.code == Languages.RUSSIAN.code && tense == "past" -> listOf("он", "она", "оно", "они")
    lang.code == Languages.RUSSIAN.code && tense == "imperative" -> listOf("ты", "вы")
    else -> lang.dictionaryPronouns.ifEmpty { listOf("je", "tu", "il", "nous", "vous", "ils") }
}

private fun conjugationResources(lang: LanguageSpec) = when (lang.code) {
    Languages.RUSSIAN.code -> russianTenseResources
    Languages.GERMAN.code -> germanTenseResources
    Languages.SPANISH.code -> spanishTenseResources
    Languages.ITALIAN.code -> italianTenseResources
    else -> emptyMap()
}

private fun germanTenseKey(code: String): String = when (code.removeSuffix("_subordinate")) {
    "present" -> "pres"
    "future" -> "fut"
    else -> code.removeSuffix("_subordinate")
}

internal fun germanConjugationTenses(forms: Map<String, List<String>>): List<String> =
    dictionaryConjugationTenses(forms, Languages.GERMAN)

internal fun dictionaryConjugationTenses(forms: Map<String, List<String>>, lang: LanguageSpec): List<String> {
    val order = conjugationResources(lang).keys
    val tenseKey: (String) -> String = if (lang.code == Languages.GERMAN.code) ::germanTenseKey else { code -> code }
    return forms.keys.filter { tenseKey(it) in order && forms.getValue(it).any(String::isNotBlank) }
        .sortedBy { order.indexOf(tenseKey(it)) }
}

private val personCodes = listOf("1s", "2s", "3s", "1p", "2p", "3p")


@Composable
private fun formCodeNames(lang: LanguageSpec): Map<String, String> {
    val common = mapOf(
    "ind" to stringResource(Res.string.own_form_ind), "subj" to stringResource(Res.string.own_form_subj),
    "cond" to stringResource(Res.string.own_form_cond), "imp" to stringResource(Res.string.own_form_imp),
    "pres" to stringResource(Res.string.own_form_pres), "impf" to stringResource(Res.string.own_form_impf),
    "fut" to stringResource(Res.string.own_form_fut), "past" to stringResource(Res.string.own_form_past),
    "pp" to stringResource(Res.string.own_form_pp), "ppr" to stringResource(Res.string.own_form_ppr),
    "inf" to stringResource(Res.string.own_form_inf), "1s" to stringResource(Res.string.own_form_1s),
    "2s" to stringResource(Res.string.own_form_2s), "3s" to stringResource(Res.string.own_form_3s),
    "1p" to stringResource(Res.string.own_form_1p), "2p" to stringResource(Res.string.own_form_2p),
    "3p" to stringResource(Res.string.own_form_3p), "m" to stringResource(Res.string.own_form_m),
    "f" to stringResource(Res.string.own_form_f), "sg" to stringResource(Res.string.own_form_sg),
    "pl" to stringResource(Res.string.own_form_pl), "refl" to stringResource(Res.string.own_form_refl),
    "form" to stringResource(Res.string.own_form_form),
    "masculine" to stringResource(Res.string.own_form_m), "feminine" to stringResource(Res.string.own_form_f),
    "plural" to stringResource(Res.string.own_form_pl), "masculine_plural" to stringResource(Res.string.own_form_m_pl),
    "feminine_plural" to stringResource(Res.string.own_form_f_pl), "plural_feminine" to stringResource(Res.string.own_form_f_pl),
    "comparative" to stringResource(Res.string.own_de_comparative), "superlative" to stringResource(Res.string.own_de_superlative),
    "third_person" to stringResource(Res.string.own_form_3s),
    )
    val tenses = conjugationResources(lang).mapValues { (_, name) -> stringResource(name) }
    if (lang.code == Languages.RUSSIAN.code) return common + tenses + russianFormNames()
    if (lang.code == Languages.ITALIAN.code) {
        return common + tenses + mapOf(
            "plural" to common.getValue("pl"), "feminine" to common.getValue("f"),
            "gerund" to stringResource(Res.string.own_es_gerund), "past_participle" to common.getValue("pp"),
            "aux" to stringResource(Res.string.own_de_auxiliary),
            "auxiliary" to stringResource(Res.string.own_de_auxiliary),
        ) + personCodes.zip(lang.dictionaryPronouns)
    }
    if (lang.code == Languages.SPANISH.code) {
        return common + tenses + mapOf(
            "present" to tenses.getValue("pres"), "imperfect" to tenses.getValue("impf"),
            "future" to tenses.getValue("fut"), "conditional" to tenses.getValue("cond"),
            "past" to tenses.getValue("preterite"),
            "plural" to common.getValue("pl"), "feminine" to common.getValue("f"),
            "gerund" to stringResource(Res.string.own_es_gerund), "past_participle" to common.getValue("pp"),
        ) + personCodes.zip(lang.dictionaryPronouns)
    }
    if (lang.code != Languages.GERMAN.code) return common
    return common + tenses + mapOf(
        "past" to tenses.getValue("preterite"),
        "genitive" to stringResource(Res.string.own_de_genitive),
        "nom" to stringResource(Res.string.own_de_nominative),
        "acc" to stringResource(Res.string.own_de_accusative),
        "dat" to stringResource(Res.string.own_de_dative),
        "n" to stringResource(Res.string.own_de_neuter),
        "comparative" to stringResource(Res.string.own_de_comparative),
        "superlative" to stringResource(Res.string.own_de_superlative),
        "aux" to stringResource(Res.string.own_de_auxiliary),
        "separable" to stringResource(Res.string.own_de_separable),
        "third_person" to lang.dictionaryPronouns[2],
        "zu_infinitive" to stringResource(Res.string.own_de_zu_infinitive),
        "zu" to "zu",
        "i" to "I",
        "ii" to "II",
        "alt" to stringResource(Res.string.own_de_alternative),
        "gen" to stringResource(Res.string.own_de_genitive),
        "plural" to common.getValue("pl"),
        "comp" to stringResource(Res.string.own_de_comparative),
        "sup" to stringResource(Res.string.own_de_superlative),
        "future" to tenses.getValue("fut"),
    ) + personCodes.zip(lang.dictionaryPronouns)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OwnDictionarySenseSaveControl(
    entry: Entry, sense: Sense, index: Int, meaning: String, lang: LanguageSpec, target: String,
    vm: AppViewModel, textId: Long, sentence: String,
    vocabEntries: List<com.ziaee.zabankhan.data.VocabEntry>, lists: List<com.ziaee.zabankhan.data.VocabList>,
) {
    val scope = rememberCoroutineScope()
    var busy by remember(entry.id, index) { mutableStateOf(false) }
    var listMenu by remember(entry.id, index) { mutableStateOf(false) }
    var newList by remember(entry.id, index) { mutableStateOf(false) }
    var newListName by remember(entry.id, index) { mutableStateOf("") }
    var pendingListId by remember(entry.id, index) { mutableStateOf<Long?>(null) }
    val example = sense.examples.firstOrNull()?.text.orEmpty()
    val cardSentence = com.ziaee.zabankhan.ui.reader.dictionaryCardText(sentence, example)
    val savedEntry = vocabEntries.firstOrNull {
        it.lang == lang.code && it.word.equals(entry.word, true) && it.meaningLang == target &&
            it.meaning == meaning && it.sentence == cardSentence
    }
    LaunchedEffect(lang.code, lists) {
        val last = vm.container.cache.get("dictionary:last-list:${lang.code}")?.toLongOrNull()
        if (pendingListId == null) pendingListId = last?.takeIf { id -> lists.any { it.id == id } }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(enabled = !busy, onClick = {
            busy = true
            scope.launch {
                try {
                    vm.action {
                        if (savedEntry != null) vm.container.vocab.delete(savedEntry)
                        else {
                            val listId = pendingListId?.takeIf { it >= 0 }
                            val existing = vm.container.vocab.getAll(lang.code).firstOrNull {
                                it.lang == lang.code && it.word.equals(entry.word, true) && it.meaningLang == target &&
                                    it.meaning == meaning && it.sentence == cardSentence
                            }
                            val item = existing?.copy(textId = textId.takeIf { it > 0 }, meaning = meaning, meaningLang = target, listId = listId)
                                ?: com.ziaee.zabankhan.data.VocabEntry(lang = lang.code, textId = textId.takeIf { it > 0 }, word = entry.word,
                                    sentence = cardSentence, meaning = meaning, meaningLang = target, listId = listId)
                            if (item.id == 0L) vm.container.vocab.insert(item) else vm.container.vocab.update(item)
                            vm.container.cache.put("dictionary:last-list:${lang.code}", listId?.toString().orEmpty())
                        }
                    }
                } finally { busy = false }
            }
        }) {
            Icon(if (savedEntry != null) Icons.Filled.Bookmark else Icons.Outlined.BookmarkAdd,
                contentDescription = stringResource(if (savedEntry != null) Res.string.own_remove_from_leitner else Res.string.own_add_to_leitner))
        }
        Box {
            IconButton(onClick = { listMenu = true }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.ArrowDropDown, stringResource(Res.string.vocab_list_select), Modifier.size(18.dp))
            }
            EditorialActionMenu(expanded = listMenu, onDismissRequest = { listMenu = false }) {
                DropdownMenuItem(text = { Text(stringResource(Res.string.vocab_list_uncategorized)) }, onClick = { pendingListId = -1L; listMenu = false })
                lists.forEach { list -> DropdownMenuItem(text = { Text(list.name) }, onClick = { pendingListId = list.id; listMenu = false }) }
                ActionMenuDivider()
                DropdownMenuItem(text = { Text("+ " + stringResource(Res.string.vocab_list_new)) }, onClick = { newList = true; listMenu = false })
            }
        }
    }
    if (newList) AlertDialog(
        onDismissRequest = { newList = false }, title = { Text(stringResource(Res.string.vocab_list_new)) },
        text = { OutlinedTextField(value = newListName, onValueChange = { newListName = it }, label = { Text(stringResource(Res.string.vocab_list_name_field)) }, singleLine = true) },
        confirmButton = { TextButton(enabled = newListName.isNotBlank(), onClick = {
            val name = newListName.trim()
            vm.action { pendingListId = vm.container.vocab.insertList(com.ziaee.zabankhan.data.VocabList(lang = lang.code, name = name)) }
            newListName = ""; newList = false
        }) { Text(stringResource(Res.string.action_create)) } },
        dismissButton = { TextButton(onClick = { newList = false; newListName = "" }) { Text(stringResource(Res.string.action_cancel)) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LearnerTags(label: String, values: List<String>, onLookup: (String) -> Unit, opposite: Boolean = false) {
    // Wrapped rows of 48dp targets leave large gaps between small tags.
    if (values.isNotEmpty()) CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 32.dp) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("$label:", style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.CenterVertically))
            values.forEach { value ->
                Surface(
                    onClick = { onLookup(value) }, shape = MaterialTheme.shapes.small,
                    color = if (opposite) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                ) { Text(value, Modifier.padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall) }
            }
        }
    }
}

private val tableTenses = listOf("pres", "impf", "fut", "cond", "subj")

private fun entryTenses(entry: Entry, lang: LanguageSpec): List<String> =
    if (lang.dictionaryPronouns.isNotEmpty()) dictionaryConjugationTenses(entry.forms, lang)
    else tableTenses.filter { key -> entry.forms[key].orEmpty().any(String::isNotBlank) }

/** Forms outside the tables that the top of the entry does not already show. */
private fun remainingForms(entry: Entry, lang: LanguageSpec, shown: Set<String>): Map<String, List<String>> {
    val hidden = shown + entryTenses(entry, lang) + setOf("separable", "aspect", "animacy", "indeclinable", "stressed") +
        (if (lang.code == Languages.RUSSIAN.code) russianCases else emptySet())
    return entry.forms.filter { (key, values) -> key !in hidden && values.any(String::isNotBlank) && !(key == "inf" && values == listOf(entry.word)) }
}

/** Number of tenses, cases and other forms the forms section would show; 0 hides it. */
internal fun dictionaryFormCount(entry: Entry, lang: LanguageSpec, shown: Set<String>): Int =
    entryTenses(entry, lang).size + remainingForms(entry, lang, shown).size +
        if (lang.code == Languages.RUSSIAN.code) russianCaseRows(entry.forms).size else 0

@Composable
internal fun OwnDictionaryForms(entry: Entry, lang: LanguageSpec, shown: Set<String>) {
    val german = lang.code == Languages.GERMAN.code
    val names = formCodeNames(lang)
    val structuredForms = lang.dictionaryPronouns.isNotEmpty()
    val tenseKey: (String) -> String = if (german) ::germanTenseKey else { code -> code }
    val tenses = entryTenses(entry, lang)
    if (tenses.isNotEmpty()) {
        var tense by remember(entry.id, tenses) { mutableStateOf(tenses.first()) }
        val pronouns = dictionaryTensePronouns(tense, lang)
        var expanded by remember(entry.id) { mutableStateOf(false) }
        val subordinate = if (german) stringResource(Res.string.own_de_subordinate) else ""
        fun tenseName(code: String): String {
            val label = names[tenseKey(code)] ?: code
            return if (code.endsWith("_subordinate")) "$label ($subordinate)" else label
        }
        Box {
            TextButton(onClick = { expanded = true }) {
                Text(tenseName(tense))
                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
            }
            EditorialActionMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                tenses.forEach { code ->
                    DropdownMenuItem(text = { Text(tenseName(code)) }, onClick = { tense = code; expanded = false })
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .45f), shape = MaterialTheme.shapes.medium) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                entry.forms[tense].orEmpty().take(6).forEachIndexed { index, form ->
                    if (!structuredForms || form.isNotBlank()) {
                        val pronoun = pronouns.getOrElse(index) { "" }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(pronoun, color = MaterialTheme.colorScheme.onSurfaceVariant, style = sizedContentStyle(pronoun, MaterialTheme.typography.bodyMedium))
                            Text(form, style = sizedContentStyle(form, MaterialTheme.typography.bodyMedium))
                        }
                    }
                }
            }
        }
    }
    if (lang.code == Languages.RUSSIAN.code) RussianCaseTable(entry.forms)
    remainingForms(entry, lang, shown).forEach { (key, forms) ->
        val label = names[key] ?: key
        val text = forms.filter(String::isNotBlank).joinToString(", ") {
            if (key == "plural" && entry.pos == "noun") withPluralArticle(it, entry.gender, lang) else it
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, style = sizedContentStyle(label, MaterialTheme.typography.bodySmall))
            Text(text, Modifier.weight(1f), style = sizedContentStyle(text, MaterialTheme.typography.bodySmall))
        }
    }
}

@Composable
internal fun DictionaryLabel(text: String) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = .65f)) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = sizedContentStyle(text, MaterialTheme.typography.labelSmall), color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DictionaryDownloadBlock(
    title: String,
    status: suspend () -> DictionaryDownload,
    download: suspend (onProgress: (Int, Int) -> Unit) -> Unit,
    delete: suspend () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    var state by remember { mutableStateOf<DictionaryDownload?>(null) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<StringResource?>(null) }
    val progressUpdates = remember { MutableStateFlow(DictionaryDownload(0, 0, 0)) }
    val progress by progressUpdates.collectAsState()
    val downloading = downloadJob != null
    val cached = state ?: DictionaryDownload(0, 0, 0)
    val display = if (downloading) progress else cached

    suspend fun refreshStatus() {
        try {
            state = status()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = Res.string.own_dictionary_status_failed
        }
    }

    LaunchedEffect(Unit) {
        try { refreshStatus() } finally { busy = false }
    }

    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (cached.complete && !downloading) DictionaryLabel(stringResource(Res.string.own_dictionary_offline))
            val statusText = when {
                display.total > 0 -> stringResource(Res.string.own_dictionary_offline_parts, display.completed, display.total)
                display.completed > 0 -> stringResource(Res.string.own_dictionary_cached_parts, display.completed)
                busy -> stringResource(Res.string.own_dictionary_checking)
                else -> stringResource(Res.string.own_dictionary_not_downloaded)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(statusText, style = MaterialTheme.typography.bodySmall)
                if (cached.bytes > 0) {
                    val size = if (cached.bytes >= 1024L * 1024L)
                        stringResource(Res.string.own_dictionary_megabytes, cached.bytes / (1024L * 1024L))
                    else stringResource(Res.string.own_dictionary_kilobytes, (cached.bytes + 1023) / 1024)
                    Text(stringResource(Res.string.own_dictionary_size, size), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (downloading) {
                if (progress.total > 0) LinearProgressIndicator(
                    progress = { progress.completed.toFloat() / progress.total }, modifier = Modifier.fillMaxWidth(),
                ) else LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (downloading) OutlinedButton(onClick = { downloadJob?.cancel() }) {
                    Text(stringResource(Res.string.cancel))
                } else Button(enabled = !busy && !cached.complete, onClick = {
                    busy = true
                    error = null
                    progressUpdates.value = cached
                    downloadJob = scope.launch {
                        try {
                            download { done, total ->
                                progressUpdates.value = DictionaryDownload(done, total, 0)
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            error = Res.string.own_dictionary_download_failed
                        } finally {
                            try { withContext(NonCancellable) { refreshStatus() } }
                            finally { busy = false; downloadJob = null }
                        }
                    }
                }) {
                    Text(stringResource(when {
                        cached.complete -> Res.string.own_dictionary_downloaded
                        cached.completed > 0 -> Res.string.own_dictionary_resume
                        else -> Res.string.own_dictionary_download_all
                    }))
                }
                if (cached.completed > 0) TextButton(enabled = !busy, onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            delete()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            error = Res.string.own_dictionary_delete_failed
                        } finally {
                            try { refreshStatus() } finally { busy = false }
                        }
                    }
                }) { Text(stringResource(Res.string.own_dictionary_remove_download)) }
            }
            error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun OwnDictionarySettings(vm: AppViewModel, settings: AppSettings, openSearch: () -> Unit = {}) {
    val dictionary = vm.container.ownDictionary
    OutlinedButton(onClick = openSearch, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(Res.string.own_search))
    }
    var meaningMenu by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = meaningMenu, onExpandedChange = { meaningMenu = it }) {
        OutlinedButton(onClick = { meaningMenu = true }, modifier = Modifier.menuAnchor()) {
            val selectedLanguage = Languages.byCode(settings.dictionaryMeaningLang)
            val selectedLanguageLabel = when (selectedLanguage) {
                Languages.PERSIAN -> stringResource(Res.string.own_dictionary_persian)
                Languages.ENGLISH -> stringResource(Res.string.own_dictionary_english)
                else -> selectedLanguage?.let { stringResource(Res.string.own_dictionary_french_definitions, it.nativeName) }
                    ?: stringResource(Res.string.own_dictionary_follow_app)
            }
            Text(stringResource(Res.string.own_dictionary_meaning_language, selectedLanguageLabel))
        }
        ExposedDropdownMenu(expanded = meaningMenu, onDismissRequest = { meaningMenu = false }) {
            val options = listOf("" to Res.string.own_dictionary_follow_app) + Languages.all.mapNotNull { language ->
                val label = when (language) {
                    Languages.PERSIAN -> Res.string.own_dictionary_persian
                    Languages.ENGLISH -> Res.string.own_dictionary_english
                    else -> Res.string.own_dictionary_french_definitions.takeIf { language.monolingualPackId != null }
                }
                label?.let { language.code to it }
            }
            options.forEach { (code, label) ->
                DropdownMenuItem(text = { Text(if (code.isNotEmpty() && label == Res.string.own_dictionary_french_definitions) stringResource(label, Languages.byCode(code)?.nativeName.orEmpty()) else stringResource(label)) }, onClick = { meaningMenu = false; vm.action { vm.container.settings.setDictionaryMeaningLang(code) } })
            }
        }
    }
    Languages.enabledLearning.filter { it.ownDictionaryAvailable && it.code in settings.learningLangs }.forEach { lang ->
        key(lang.code) {
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DictionaryDownloadBlock(
                    title = stringResource(Res.string.own_dictionary_settings, lang.nativeName),
                    status = { dictionary.status(lang) },
                    download = { progress -> dictionary.downloadAll(lang, progress) },
                    delete = { dictionary.delete(lang) },
                )
                if (lang.monolingualPackId != null) DictionaryDownloadBlock(
                    title = stringResource(Res.string.own_dictionary_french_definitions, lang.nativeName),
                    status = { dictionary.monolingualStatus(lang) },
                    download = { progress -> dictionary.downloadAllMonolingual(lang, progress) },
                    delete = { dictionary.deleteMonolingual(lang) },
                )
            }
        }
    }
}
