package com.ziaee.zabankhan.dictionary

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.SyncAlt
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.data.VocabEntry
import com.ziaee.zabankhan.data.VocabList
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.lang.Script
import com.ziaee.zabankhan.lang.isRtlText
import com.ziaee.zabankhan.ui.reader.partOfSpeechResource
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.translate.ExampleTranslation
import com.ziaee.zabankhan.ui.contentStyle
import com.ziaee.zabankhan.ui.TranslationSourceIcon
import com.ziaee.zabankhan.ui.TappableLearningText
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

/** One numbered meaning: a pack sense, or a definition in the learning language. */
private data class MeaningRow(val text: String, val sense: Sense, val translation: ExampleTranslation? = null, val definition: Boolean = false)

private fun definitionRow(definition: String, example: String = "", tags: List<String> = emptyList(), synonyms: List<String> = emptyList(), antonyms: List<String> = emptyList()) =
    MeaningRow(definition, Sense(definition, "", tags.filter(String::isNotBlank),
        listOfNotNull(example.takeIf(String::isNotBlank)?.let { Example(it, "", "") }), synonyms, antonyms), definition = true)

private fun Entry.definitionRows(): List<MeaningRow> = learner?.let { learner ->
    learner.senses.map { definitionRow(it.definition, it.example, listOf(it.register), it.synonyms, it.antonyms) } + learner.more.map { definitionRow(it) }
} ?: monolingualDefinitions.map { definitionRow(it.definition, it.example, it.tags) }

/** The learner layer is chosen per common meaning, so it wins; a few words per sense keep a rare sense from filling the line. */
internal fun Entry.relatedWords(ofLearner: (LearnerSense) -> List<String>, ofSense: (Sense) -> List<String>): List<String> =
    learner?.senses.orEmpty().map(ofLearner).ifAllEmpty { senses.map(ofSense) }
        .flatMap { it.take(3) }.filter { it != word }.distinct().take(8)

private fun List<List<String>>.ifAllEmpty(other: () -> List<List<String>>) = if (all { it.isEmpty() }) other() else this

/** [monolingual] shows the meanings in the learning language itself, with the same layout. */
@Composable
internal fun CompactEntryCard(
    entry: Entry, meanings: List<SenseMeaning>, lang: LanguageSpec, target: String, monolingual: Boolean,
    vm: AppViewModel, textId: Long, sentence: String, speak: (String) -> Unit,
    onLookup: (String) -> Unit, onOpen: (DictionaryHeadword) -> Unit, vocabEntries: List<VocabEntry>, lists: List<VocabList>,
    initiallyExpanded: Boolean = true,
    wordFamily: @Composable () -> Unit,
) {
    val rows = if (monolingual || entry.senses.isEmpty()) entry.definitionRows()
        else entry.senses.mapIndexed { index, sense -> MeaningRow(meanings.getOrNull(index)?.text ?: sense.en, sense, meanings.getOrNull(index)?.translation) }
    val open = "entry" in DictionarySectionMemory.expanded
    Card(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!initiallyExpanded) {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { DictionarySectionMemory.set("entry", !open) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    val pos = partOfSpeechResource(entry.pos)?.let { stringResource(it) } ?: entry.pos
                    val summary = listOf(entry.displayDictionaryHeadword(lang), pos).filter(String::isNotBlank).joinToString(" · ")
                    Column(Modifier.weight(1f)) {
                        Text(summary, Modifier.fillMaxWidth(), maxLines = 2, style = sizedContentStyle(summary, MaterialTheme.typography.titleSmall))
                        val first = rows.firstOrNull()?.text.orEmpty()
                        if (!open && first.isNotBlank()) Text(first, Modifier.fillMaxWidth(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = sizedContentStyle(first, MaterialTheme.typography.bodySmall), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.rotate(if (open) 180f else 0f))
                }
                AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompactEntryContents(entry, rows, lang, target, monolingual, vm, textId, sentence, speak, onLookup, onOpen, vocabEntries, lists, wordFamily)
                    }
                }
            } else CompactEntryContents(entry, rows, lang, target, monolingual, vm, textId, sentence, speak, onLookup, onOpen, vocabEntries, lists, wordFamily)
        }
    }
}

@Composable
private fun CompactEntryContents(
    entry: Entry, rows: List<MeaningRow>, lang: LanguageSpec, target: String, monolingual: Boolean,
    vm: AppViewModel, textId: Long, sentence: String, speak: (String) -> Unit,
    onLookup: (String) -> Unit, onOpen: (DictionaryHeadword) -> Unit, vocabEntries: List<VocabEntry>, lists: List<VocabList>,
    wordFamily: @Composable () -> Unit,
) {
    // The headword is always in the learning language, so its line and labels start on that side in a Persian interface too.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val headword = entry.displayDictionaryHeadword(lang)
                Text(headword, Modifier.weight(1f), style = sizedContentStyle(headword, MaterialTheme.typography.headlineSmall).copy(fontWeight = FontWeight.SemiBold))
                val ipaLine = if (entry.ipaUk.isNotBlank() && entry.ipaUk != entry.ipa) "US ${entry.ipa}\nUK ${entry.ipaUk}" else entry.ipa
                if (ipaLine.isNotBlank()) Text(ipaLine, style = sizedContentStyle(ipaLine, MaterialTheme.typography.bodyMedium), color = MaterialTheme.colorScheme.onSurfaceVariant)
                IconButton(onClick = { speak(entry.word) }) { Icon(Icons.Default.VolumeUp, stringResource(Res.string.own_listen)) }
            }
            EntryLabels(entry, lang)
        }
    }
    val keyFacts = remember(entry, lang) { entryKeyFacts(entry, lang) }
    KeyFactGrid(keyFacts.facts, speak)
    val meaningRow: @Composable (Int) -> Unit = { index ->
        val row = rows[index]
        MeaningLine(index, row, lang, speak, onLookup) {
            OwnDictionarySenseSaveControl(entry, row.sense, index, row.text, lang, if (row.definition) lang.code else target, vm, textId, sentence, vocabEntries, lists)
        }
    }
    for (index in 0 until minOf(3, rows.size)) meaningRow(index)
    if (monolingual) listOfNotNull(entry.learner?.pattern, entry.learner?.note).filter(String::isNotBlank).forEach {
        TappableLearningText(it, lang, onLookup, style = sizedContentStyle(it, MaterialTheme.typography.bodySmall).copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
    }
    if (!monolingual) {
        LearnerTags(stringResource(Res.string.own_dictionary_synonyms), entry.relatedWords({ it.synonyms }, { it.synonyms }), onLookup)
        LearnerTags(stringResource(Res.string.own_dictionary_antonyms), entry.relatedWords({ it.antonyms }, { it.antonyms }), onLookup, opposite = true)
    }
    // Definitions carry their own example; the pack examples then all go to the section below.
    val previewExample = if (rows.take(3).any { it.definition && it.sense.examples.isNotEmpty() }) null
        else entry.senses.firstNotNullOfOrNull { it.examples.firstOrNull() } ?: entry.moreExamples.firstOrNull()?.let { Example(it, "", "") }
    val additionalExamples = (entry.senses.flatMap { it.examples } + entry.moreExamples.map { Example(it, "", "") }).toMutableList()
        .also { if (previewExample != null) it.remove(previewExample) }
    if (previewExample != null) ExampleLine(previewExample, lang, target, speak, onLookup)
    Column(Modifier.fillMaxWidth()) {
        if (rows.size > 3) ExpandableSection(stringResource(Res.string.own_compact_all_meanings), rows.size - 3, "meanings", Icons.AutoMirrored.Outlined.List) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { for (index in 3 until rows.size) meaningRow(index) }
        }
        val formCount = dictionaryFormCount(entry, lang, keyFacts.shownForms)
        if (formCount > 0) ExpandableSection(
            stringResource(if (entry.pos.contains("verb", true) && entry.pos != "adverb") Res.string.own_compact_conjugation else Res.string.own_compact_forms),
            formCount, "forms", Icons.Outlined.TableChart,
        ) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) { OwnDictionaryForms(entry, lang, keyFacts.shownForms) }
        }
        ExpressionsSection(entry, lang, target, monolingual, vm, onLookup, onOpen)
        if (additionalExamples.isNotEmpty()) ExpandableSection(stringResource(Res.string.own_compact_examples), additionalExamples.size, "examples", Icons.Outlined.FormatQuote) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { additionalExamples.forEach { ExampleLine(it, lang, target, speak, onLookup) } }
        }
        wordFamily()
        // English packs list related words without a part of speech, so they have no family section.
        LearnerTags(stringResource(Res.string.own_dictionary_word_family), entry.familyWords.take(12), onLookup)
    }
    if (rows.any { it.definition }) {
        val uri = LocalUriHandler.current
        lang.monolingualSourceUrlTemplate?.let { source ->
            TextButton(onClick = { uri.openUri(source.replace("{word}", entry.word.replace(" ", "_"))) }, contentPadding = PaddingValues(0.dp)) {
                Text(stringResource(Res.string.own_dictionary_french_source), style = MaterialTheme.typography.labelSmall)
            }
        }
        if (!monolingual) Text(stringResource(Res.string.own_dictionary_french_attribution), style = MaterialTheme.typography.labelSmall)
    }
}

/** Part of speech, gender, verb group, transitivity and frequency. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EntryLabels(entry: Entry, lang: LanguageSpec) {
    val verbTags = if (entry.pos == "verb") entry.senses.flatMap { it.tags }.toSet() else emptySet()
    // Some packs tag only the reflexive senses; then the verb itself is reflexive only when all of them are.
    val reflexiveSenses = entry.senses.count { "reflexive" in it.tags || "pronominal" in it.tags }
    val reflexive = if (verbTags.any { it == "transitive" || it == "intransitive" }) reflexiveSenses > 0 else reflexiveSenses > 0 && reflexiveSenses == entry.senses.size
    val names = if (lang.script == Script.CYRILLIC) russianFormNames() else emptyMap()
    val labels = buildList {
        add(partOfSpeechResource(entry.pos)?.let { stringResource(it) } ?: entry.pos)
        add(dictionaryGenderLabel(entry))
        when (frenchVerbGroup(entry, lang)) {
            1 -> add(stringResource(Res.string.own_verb_group_1))
            2 -> add(stringResource(Res.string.own_verb_group_2))
            3 -> add(stringResource(Res.string.own_verb_group_3))
        }
        add(listOfNotNull(
            if ("transitive" in verbTags) stringResource(Res.string.own_transitive) else null,
            if ("intransitive" in verbTags) stringResource(Res.string.own_intransitive) else null,
            if (reflexive) stringResource(Res.string.own_form_refl) else null,
        ).joinToString(" / "))
        // The pack marks every other verb "false"; only a participle without ge- (verstanden) shows an inseparable prefix.
        val separable = entry.forms["separable"]?.firstOrNull()
        if (separable == "true") add(stringResource(Res.string.own_de_separable))
        else if (separable != null && entry.forms["pp"]?.firstOrNull()?.let { !it.startsWith("ge") && !entry.word.endsWith("ieren") } == true) add(stringResource(Res.string.own_de_inseparable))
        listOf("aspect", "animacy").forEach { key -> entry.forms[key]?.firstOrNull()?.let { add(names[it] ?: it) } }
        if ("indeclinable" in entry.forms) names["indeclinable"]?.let(::add)
    }.filter(String::isNotBlank)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        labels.forEach { DictionaryLabel(it) }
        if (entry.freq > 0) Text(stringResource(if (entry.freq >= 4) Res.string.own_frequency_very_common else Res.string.own_frequency_common), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Two columns of forms in the learning language; a tap speaks the form. */
@Composable
private fun KeyFactGrid(facts: List<KeyFact>, speak: (String) -> Unit) {
    if (facts.isEmpty()) return
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            facts.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                    pair.forEach { fact ->
                        Surface(Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Button) { speak(fact.value) }, color = MaterialTheme.colorScheme.tertiaryContainer) {
                            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                val label = stringResource(fact.label)
                                Text(label, style = sizedContentStyle(label, MaterialTheme.typography.labelSmall))
                                Text(fact.value, style = sizedContentStyle(fact.value, MaterialTheme.typography.bodyLarge).copy(fontWeight = FontWeight.SemiBold))
                                val note = if (fact.auxiliary.isNotBlank()) stringResource(Res.string.own_with_auxiliary, fact.auxiliary) else fact.note
                                if (note.isNotBlank()) Text(note, style = sizedContentStyle(note, MaterialTheme.typography.bodySmall))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Number, meaning and save button on one line that runs in the direction of the meaning. */
@Composable
private fun MeaningLine(index: Int, row: MeaningRow, lang: LanguageSpec, speak: (String) -> Unit, onLookup: (String) -> Unit, saveControl: @Composable () -> Unit) {
    val direction = if (isRtlText(row.text)) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Row(verticalAlignment = if (row.definition) Alignment.Top else Alignment.CenterVertically) {
            Text("${index + 1}. ", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val style = sizedContentStyle(row.text, MaterialTheme.typography.bodyLarge)
                if (row.definition) {
                    TappableLearningText(row.text, lang, onLookup, selectable = true, style = style)
                    if (row.sense.tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { row.sense.tags.forEach { DictionaryLabel(it) } }
                    row.sense.examples.forEach {
                        TappableLearningText(it.text, lang, onLookup, selectable = true, style = sizedContentStyle(it.text, MaterialTheme.typography.bodyMedium)
                            .copy(fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.onSurfaceVariant))
                    }
                    LearnerTags(stringResource(Res.string.own_dictionary_synonyms), row.sense.synonyms, onLookup)
                    LearnerTags(stringResource(Res.string.own_dictionary_antonyms), row.sense.antonyms, onLookup, opposite = true)
                } else EntryText(row.text, lang, onLookup, Modifier.fillMaxWidth(), style)
            }
            row.translation?.let { TranslationSourceIcon(it) }
            saveControl()
        }
    }
}

@Composable
private fun ExampleLine(example: Example, lang: LanguageSpec, target: String, speak: (String) -> Unit, onLookup: (String) -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(Modifier.fillMaxWidth().drawBehind { drawRect(accent, size = Size(2.dp.toPx(), size.height)) }.padding(start = 12.dp)) {
            EntryText(example.text, lang, onLookup, Modifier.fillMaxWidth(), sizedContentStyle(example.text, MaterialTheme.typography.bodyMedium).copy(fontStyle = FontStyle.Italic), speak = speak)
            val translation = if (target == Languages.ENGLISH.code) example.en else example.fa.ifBlank { example.en }
            if (translation.isNotBlank()) Text(translation, Modifier.fillMaxWidth(), style = sizedContentStyle(translation, MaterialTheme.typography.bodySmall), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private const val SHOWN_EXPRESSIONS = 6

/** Expressions with their meaning; a tap opens the expression's own entry. Meanings load only once the section is open. */
@Composable
private fun ExpressionsSection(
    entry: Entry, lang: LanguageSpec, target: String, monolingual: Boolean, vm: AppViewModel,
    onLookup: (String) -> Unit, onOpen: (DictionaryHeadword) -> Unit,
) {
    val phrases = if (monolingual) entry.learner?.phrases.orEmpty().associate { it.phrase to it.definition } else emptyMap()
    val expressions = (entry.expressions + phrases.keys).distinct()
    if (expressions.isEmpty()) return
    ExpandableSection(stringResource(Res.string.own_compact_expressions), expressions.size, "expressions", Icons.Outlined.Lightbulb) {
        var showAll by remember(entry.id) { mutableStateOf(false) }
        val shown = if (showAll) expressions else expressions.take(SHOWN_EXPRESSIONS)
        val dictionary = vm.container.ownDictionary
        val loaded by produceState(emptyMap<String, Entry>(), shown, lang, dictionary) {
            value = try {
                dictionary.expressionEntries(shown, lang)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                value
            }
        }
        Column {
            shown.forEachIndexed { index, expression ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val found = loaded[expression]
                val meaning = phrases[expression].orEmpty().ifBlank {
                    found?.wordFamilyMeaning(target, lang).orEmpty().ifBlank { found?.en?.firstOrNull().orEmpty() }
                }
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) {
                        if (found != null) onOpen(DictionaryHeadword(found.word, found.pos)) else onLookup(expression)
                    }.heightIn(min = 48.dp).padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(expression, Modifier.fillMaxWidth(), style = sizedContentStyle(expression, MaterialTheme.typography.bodyMedium).copy(fontWeight = FontWeight.Medium))
                        if (meaning.isNotBlank()) Text(meaning, Modifier.fillMaxWidth(), style = sizedContentStyle(meaning, MaterialTheme.typography.bodySmall), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (expressions.size > SHOWN_EXPRESSIONS) TextButton(onClick = { showAll = !showAll }, contentPadding = PaddingValues(0.dp)) {
                Text(if (showAll) stringResource(Res.string.own_show_less) else stringResource(Res.string.own_show_n_more, expressions.size - SHOWN_EXPRESSIONS))
            }
        }
    }
}

@Composable
internal fun WordFamilySection(
    entry: Entry, relatives: List<Entry>, lang: LanguageSpec, target: String,
    onLookup: (DictionaryHeadword) -> Unit,
) {
    val shownPos = listOf("noun", "adjective", "verb", "adverb")
    // The headword itself is already on screen (and in the opposite card), so it is not listed again.
    val shown = relatives.filter { it.pos in shownPos && !(it.word == entry.word && it.pos == entry.pos) }
    if (shown.isEmpty()) return
    fun Entry.headword() = DictionaryHeadword(word, pos)
    val byHeadword = shown.associateBy { it.headword() }
    // The looked-up word's own opposite leads the section as a pair; it is not repeated in its POS group.
    val ownOpposite = entry.opposite?.let(byHeadword::get)
    ExpandableSection(
        stringResource(Res.string.own_dictionary_word_family), shown.size, "word-family", Icons.Outlined.AccountTree,
    ) {
        val byPos = shown.filter { it !== ownOpposite }.groupBy { it.pos }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (ownOpposite != null) Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
            ) {
                val (positive, negative) = if (entry.negative) ownOpposite to entry else entry to ownOpposite
                FamilyPairRow(positive, negative, entry.headword(), entry.word, lang, target, onLookup)
            }
            for (pos in shownPos) {
                val group = byPos[pos] ?: continue
                // Pair each positive word with its negated partner when both are in the group.
                val partners = group.filter { !it.negative }.mapNotNull { positive ->
                    positive.opposite?.let(byHeadword::get)?.takeIf { it in group }?.let { positive to it }
                }.toMap()
                val paired = partners.values.toSet()
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Column(Modifier.padding(vertical = 6.dp)) {
                        group.filter { it !in paired }.forEachIndexed { index, relative ->
                            if (index > 0) HorizontalDivider(
                                Modifier.padding(horizontal = 12.dp),
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                            val negative = partners[relative]
                            if (negative != null) FamilyPairRow(relative, negative, null, entry.word, lang, target, onLookup)
                            else FamilyWord(relative, entry.word, lang, target, onLookup, Modifier.fillMaxWidth(),
                                opposite = relative.word in entry.relatedWords({ it.antonyms }, { it.antonyms }))
                        }
                    }
                }
            }
        }
    }
}

/** Two words side by side, positive first in reading order, with the negative prefix tinted (compréhensible ⇄ incompréhensible). */
@Composable
private fun FamilyPairRow(
    positive: Entry, negative: Entry, current: DictionaryHeadword?, base: String, lang: LanguageSpec, target: String,
    onLookup: (DictionaryHeadword) -> Unit,
) {
    val prefix = if (negative.word.endsWith(positive.word)) negative.word.dropLast(positive.word.length) else ""
    val direction = if (isRtlText(positive.word)) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            listOf(positive, negative).forEachIndexed { index, word ->
                if (index == 1) {
                    val label = stringResource(Res.string.own_dictionary_opposite)
                    Column(
                        Modifier.fillMaxHeight().padding(vertical = 10.dp).semantics { contentDescription = label },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        VerticalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                        Icon(
                            Icons.Outlined.SyncAlt, contentDescription = null,
                            modifier = Modifier.padding(vertical = 4.dp).size(16.dp),
                            tint = MaterialTheme.colorScheme.tertiary,
                        )
                        VerticalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
                val isCurrent = current == DictionaryHeadword(word.word, word.pos)
                FamilyWord(
                    word, base, lang, target, onLookup, Modifier.weight(1f).fillMaxHeight(),
                    tintedPrefix = if (index == 1) prefix else "", isCurrent = isCurrent,
                )
            }
        }
    }
}

/** [contentStyle] for [text] at the size and weight of [base]; merging the two would take the surrounding text's size. */
@Composable
internal fun sizedContentStyle(text: String, base: TextStyle): TextStyle =
    base.merge(contentStyle(text)).copy(fontSize = base.fontSize, lineHeight = base.lineHeight, letterSpacing = base.letterSpacing, fontWeight = base.fontWeight)

internal fun Entry.displayDictionaryHeadword(lang: LanguageSpec): String =
    wordFamilyArticle(lang)?.let { it + word } ?: forms["stressed"]?.firstOrNull()?.takeIf(String::isNotBlank) ?: word

@Composable
internal fun dictionaryGenderLabel(entry: Entry): String {
    return when (entry.gender) {
        "m" -> stringResource(Res.string.own_form_m)
        "f" -> stringResource(Res.string.own_form_f)
        "mf" -> stringResource(Res.string.own_form_m) + " / " + stringResource(Res.string.own_form_f)
        "n" -> stringResource(Res.string.own_de_neuter)
        "p" -> stringResource(Res.string.own_form_pl)
        else -> entry.gender
    }
}

internal fun dictionaryPluralArticle(word: String, gender: String, lang: LanguageSpec): String? {
    val rule = lang.dictionaryMasculineArticleRules.firstOrNull { it.initial.containsMatchIn(word) }
    return when (gender) {
        "m" -> rule?.plural
        "mf" -> rule?.let { "${it.plural}/${lang.dictionaryPluralArticles.getValue("f")}" }
        else -> null
    } ?: lang.dictionaryPluralArticles[gender]
}

private fun String.beforeHeadword(): String = if (endsWith("'")) this else "$this "

internal fun Entry.wordFamilyArticle(lang: LanguageSpec): String? {
    if (lang.code == Languages.GERMAN.code && pos in setOf("noun", "proper noun")) {
        val articles = gender.split('/').mapNotNull(lang.dictionaryNounArticles::get).distinct()
        return articles.takeIf { it.isNotEmpty() }?.joinToString("/", postfix = " ")
    }
    if (pos != "noun" && !(lang.dictionaryHeadwordArticles && pos == "proper noun")) return null
    val article = lang.dictionaryNounArticles[gender] ?: return null
    val rule = lang.dictionaryMasculineArticleRules.firstOrNull { it.initial.containsMatchIn(word) }
    if (rule != null) {
        if (gender == "m") return rule.singular.beforeHeadword()
        if (gender == "mf") {
            val feminine = copy(gender = "f").wordFamilyArticle(lang)?.trimEnd()
            return listOfNotNull(rule.singular, feminine).distinct().joinToString("/").beforeHeadword()
        }
    }
    if (gender == "f") {
        lang.dictionaryFeminineArticleOverrides[word.lowercase()]?.let { return "$it " }
        // Spelling alone may not resolve stress or exceptions such as "la a".
        if (lang.dictionaryUncertainFeminineArticle?.containsMatchIn(word) == true) return null
    }
    val elided = lang.elisionPrefixes.firstOrNull { it.length == 2 && it.first() == article.first() }
    if (article.length != 2 || elided == null || word.lowercase() in lang.dictionaryUnelidedHeadwords) return "$article "
    val initial = word.firstOrNull()?.lowercaseChar() ?: return null
    // Spelling alone does not tell us whether French h or y blocks elision.
    if (initial in lang.dictionaryAmbiguousArticleInitials) return null
    return if (initial in lang.dictionaryElidingInitials) elided else "$article "
}

/** Splits [word] into added prefix, the part shared with [base], and its own ending; all shared when the spelling does not tell. */
internal fun familyWordParts(word: String, base: String): Triple<String, String, String> {
    if (base.length >= 3 && word.endsWith(base, ignoreCase = true)) return Triple(word.dropLast(base.length), word.takeLast(base.length), "")
    val shared = word.commonPrefixWith(base, ignoreCase = true).length
    return if (shared >= 3) Triple("", word.take(shared), word.drop(shared)) else Triple("", word, "")
}

@Composable
private fun FamilyWord(
    relative: Entry, base: String, lang: LanguageSpec, target: String, onLookup: (DictionaryHeadword) -> Unit,
    modifier: Modifier, tintedPrefix: String = "", isCurrent: Boolean = false, opposite: Boolean = false,
) {
    val article = relative.wordFamilyArticle(lang)
    val meaning = relative.wordFamilyMeaning(target, lang)
    val negation = MaterialTheme.colorScheme.tertiary
    val affix = MaterialTheme.colorScheme.secondary
    val parts = familyWordParts(relative.word.drop(tintedPrefix.length), base)
    val word = buildAnnotatedString {
        if (article != null) withStyle(SpanStyle(fontWeight = FontWeight.Normal, color = MaterialTheme.colorScheme.onSurfaceVariant)) { append(article) }
        if (tintedPrefix.isNotEmpty()) withStyle(SpanStyle(color = negation, fontWeight = FontWeight.Bold)) { append(tintedPrefix) }
        withStyle(SpanStyle(color = if (opposite) negation else affix)) { append(parts.first) }
        append(parts.second)
        withStyle(SpanStyle(color = affix)) { append(parts.third) }
    }
    Column(
        modifier
            .then(if (isCurrent) Modifier else Modifier.clickable(role = Role.Button) { onLookup(DictionaryHeadword(relative.word, relative.pos)) })
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(
                word,
                style = sizedContentStyle(relative.word, MaterialTheme.typography.bodyMedium)
                    .copy(fontWeight = FontWeight.SemiBold),
                color = if (isCurrent) MaterialTheme.colorScheme.primary else Color.Unspecified,
            )
            DictionaryLabel(partOfSpeechResource(relative.pos)?.let { stringResource(it) } ?: relative.pos)
        }
        if (meaning.isNotBlank()) Text(
            meaning, Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = sizedContentStyle(meaning, MaterialTheme.typography.bodySmall),
        )
    }
}

/** A titled block that starts closed. Opening it once keeps it open for every word until the user closes it. */
@Composable
private fun ExpandableSection(title: String, count: Int, section: String, icon: ImageVector, content: @Composable () -> Unit) {
    val expanded = section in DictionarySectionMemory.expanded
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        val rotation by animateFloatAsState(if (expanded) 180f else 0f)
        val stateLabel = if (expanded) "Expanded" else "Collapsed"
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { DictionarySectionMemory.set(section, !expanded) }
            .semantics { role = Role.Button; stateDescription = stateLabel }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(title, Modifier.weight(1f), style = sizedContentStyle(title, MaterialTheme.typography.titleSmall))
            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) { Text(count.toString(), Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall) }
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.rotate(rotation), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AnimatedVisibility(expanded, enter = fadeIn(), exit = fadeOut()) {
            Column(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp)) { content() }
        }
    }
}

/** English entries: each word taps through to its own entry. Other languages keep plain text (tap speaks when [speak] is set). */
@Composable
private fun EntryText(
    text: String, lang: LanguageSpec, onLookup: (String) -> Unit, modifier: Modifier,
    style: androidx.compose.ui.text.TextStyle, speak: ((String) -> Unit)? = null,
) {
    if (lang.code == "en") TappableLearningText(text, lang, onLookup, modifier, style)
    else Text(text, if (speak != null) modifier.clickable { speak(text) } else modifier, style = style)
}

/** Sections the user opened; everything starts closed and an opened section stays open, saved in settings. */
internal object DictionarySectionMemory {
    val expanded = mutableStateListOf<String>()
    private var bound = false
    private var save: (List<String>) -> Unit = {}
    /** Loads the saved sections once and sets where changes are written. */
    fun bind(saved: List<String>, save: (List<String>) -> Unit) {
        if (!bound) { bound = true; expanded.addAll(saved) }
        this.save = save
    }
    fun set(section: String, open: Boolean) {
        if (!open) expanded.remove(section) else if (section !in expanded) expanded.add(section)
        save(expanded.toList())
    }
}
