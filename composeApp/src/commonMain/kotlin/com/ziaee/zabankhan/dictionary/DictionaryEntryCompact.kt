package com.ziaee.zabankhan.dictionary

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.SyncAlt
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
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
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.own_listen
import com.ziaee.zabankhan.resources.own_de_neuter
import com.ziaee.zabankhan.resources.own_form_f
import com.ziaee.zabankhan.resources.own_form_m
import com.ziaee.zabankhan.resources.own_dictionary_word_family
import com.ziaee.zabankhan.resources.own_dictionary_opposite
import com.ziaee.zabankhan.resources.own_dictionary_french_attribution
import com.ziaee.zabankhan.resources.own_dictionary_french_source
import com.ziaee.zabankhan.ui.reader.partOfSpeechResource
import com.ziaee.zabankhan.resources.own_compact_all_meanings
import com.ziaee.zabankhan.resources.own_compact_examples
import com.ziaee.zabankhan.resources.own_compact_expressions
import com.ziaee.zabankhan.resources.own_compact_conjugation
import com.ziaee.zabankhan.resources.own_compact_forms
import com.ziaee.zabankhan.resources.own_frequency_common
import com.ziaee.zabankhan.resources.own_frequency_very_common
import com.ziaee.zabankhan.ui.contentStyle
import com.ziaee.zabankhan.ui.TranslationSourceIcon
import com.ziaee.zabankhan.ui.TappableLearningText
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CompactEntryCard(
    entry: Entry, meanings: List<SenseMeaning>, lang: LanguageSpec, target: String,
    vm: AppViewModel, textId: Long, sentence: String, speak: (String) -> Unit,
    onLookup: (String) -> Unit, vocabEntries: List<VocabEntry>, lists: List<VocabList>,
    initiallyExpanded: Boolean = true,
    wordFamily: @Composable () -> Unit,
) {
    val open = "entry" !in DictionarySectionMemory.collapsed
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!initiallyExpanded) {
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { DictionarySectionMemory.set("entry", !open) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    val pos = partOfSpeechResource(entry.pos)?.let { stringResource(it) } ?: entry.pos
                    val summary = listOf(entry.displayDictionaryHeadword(lang), pos).filter(String::isNotBlank).joinToString(" · ")
                    Text(summary, Modifier.weight(1f), maxLines = 2, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(summary)))
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.rotate(if (open) 180f else 0f))
                }
                AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompactEntryContents(entry, meanings, lang, target, vm, textId, sentence, speak, onLookup, vocabEntries, lists, wordFamily)
                    }
                }
            } else CompactEntryContents(entry, meanings, lang, target, vm, textId, sentence, speak, onLookup, vocabEntries, lists, wordFamily)
        }
    }
}

@Composable
private fun CompactEntryContents(
    entry: Entry, meanings: List<SenseMeaning>, lang: LanguageSpec, target: String,
    vm: AppViewModel, textId: Long, sentence: String, speak: (String) -> Unit,
    onLookup: (String) -> Unit, vocabEntries: List<VocabEntry>, lists: List<VocabList>,
    wordFamily: @Composable () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val headword = entry.displayDictionaryHeadword(lang)
        Text(headword, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge.merge(contentStyle(headword)), maxLines = 1)
        val ipaLine = if (entry.ipaUk.isNotBlank() && entry.ipaUk != entry.ipa) "US ${entry.ipa}  UK ${entry.ipaUk}".trim() else entry.ipa
        if (ipaLine.isNotBlank()) Text(ipaLine, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(ipaLine)), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        IconButton(onClick = { speak(entry.word) }) { Icon(Icons.Default.VolumeUp, stringResource(Res.string.own_listen)) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        val pos = partOfSpeechResource(entry.pos)?.let { stringResource(it) } ?: entry.pos
        val german = lang.code == Languages.GERMAN.code
        val posGender = if (german) pos else listOf(pos, dictionaryGenderLabel(entry, lang))
            .filter(String::isNotBlank).joinToString(" · ")
        if (posGender.isNotBlank()) Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) { Text(posGender, Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall.merge(contentStyle(posGender))) }
        if (entry.freq > 0) Text(stringResource(if (entry.freq >= 4) Res.string.own_frequency_very_common else Res.string.own_frequency_common), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (entry.senses.isEmpty() && entry.monolingualDefinitions.isNotEmpty()) {
        entry.monolingualDefinitions.forEach { sense ->
            Text(sense.definition, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(sense.definition)))
            if (sense.example.isNotBlank()) Text(sense.example, Modifier.clickable { speak(sense.example) },
                style = MaterialTheme.typography.bodySmall.merge(contentStyle(sense.example)).copy(fontStyle = FontStyle.Italic))
        }
        val uri = LocalUriHandler.current
        lang.monolingualSourceUrlTemplate?.let { source ->
            TextButton(onClick = { uri.openUri(source.replace("{word}", entry.word.replace(" ", "_"))) }) {
                Text(stringResource(Res.string.own_dictionary_french_source))
            }
        }
        Text(stringResource(Res.string.own_dictionary_french_attribution), style = MaterialTheme.typography.labelSmall)
        wordFamily()
        return
    }
    val allExamples = entry.senses.flatMap { it.examples } + entry.moreExamples.map { Example(it, "", "") }
    val previewExample = entry.senses.firstNotNullOfOrNull { it.examples.firstOrNull() }
        ?: entry.moreExamples.firstOrNull()?.let { Example(it, "", "") }
    val additionalExamples = allExamples.toMutableList().also { if (previewExample != null) it.remove(previewExample) }
    entry.senses.take(3).forEachIndexed { index, sense ->
        val meaning = meanings.getOrNull(index)?.text ?: sense.en
        Row(verticalAlignment = Alignment.Top) {
            Text("${index + 1}. ", style = MaterialTheme.typography.bodyMedium)
            EntryText(meaning, lang, onLookup, Modifier.weight(1f), MaterialTheme.typography.bodyMedium.merge(contentStyle(meaning)))
            meanings.getOrNull(index)?.translation?.let { TranslationSourceIcon(it) }
            OwnDictionarySenseSaveControl(entry, sense, index, meaning, lang, target, vm, textId, sentence, vocabEntries, lists)
        }
    }
    wordFamily()
    EnglishRelations(entry, lang, onLookup)
    bestExampleContent(entry, lang, target, speak, onLookup)
    Column(Modifier.fillMaxWidth()) {
      Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column {
    ExpandableSection(stringResource(Res.string.own_compact_all_meanings, entry.senses.size), entry.senses.size, entry.id, "meanings", icon = Icons.AutoMirrored.Outlined.List) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            entry.senses.forEachIndexed { index, sense ->
                val meaning = meanings.getOrNull(index)?.text ?: sense.en
                Row(verticalAlignment = Alignment.Top) {
                    Text("${index + 1}. ", style = MaterialTheme.typography.bodyMedium)
                    EntryText(meaning, lang, onLookup, Modifier.weight(1f), MaterialTheme.typography.bodyMedium.merge(contentStyle(meaning)))
                    meanings.getOrNull(index)?.translation?.let { TranslationSourceIcon(it) }
                    OwnDictionarySenseSaveControl(entry, sense, index, meaning, lang, target, vm, textId, sentence, vocabEntries, lists)
                }
            }
        }
    }
    if (additionalExamples.isNotEmpty()) ExpandableSection(stringResource(Res.string.own_compact_examples, additionalExamples.size), additionalExamples.size, entry.id, "examples", icon = Icons.Outlined.FormatQuote) {
        Column { additionalExamples.forEach { example ->
            EntryText(example.text, lang, onLookup, Modifier, MaterialTheme.typography.bodyMedium.merge(contentStyle(example.text)).copy(fontStyle = FontStyle.Italic), speak = speak)
            val translation = example.fa.ifBlank { example.en }
            if (translation.isNotBlank()) Text(translation, style = MaterialTheme.typography.bodySmall.merge(contentStyle(translation)), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } }
    }
    if (entry.expressions.isNotEmpty()) ExpandableSection(stringResource(Res.string.own_compact_expressions, entry.expressions.size), entry.expressions.size, entry.id, "expressions", icon = Icons.Outlined.Lightbulb) {
        Column { entry.expressions.forEach { TextButton(onClick = { onLookup(it) }) { Text(it, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium.merge(contentStyle(it))) } } }
    }
    if (entry.forms.isNotEmpty()) ExpandableSection(stringResource(if (entry.pos.contains("verb", true)) Res.string.own_compact_conjugation else Res.string.own_compact_forms, entry.forms.values.sumOf { it.size }), entry.forms.values.sumOf { it.size }, entry.id, "forms", icon = Icons.Outlined.TableChart) {
        if (lang.dictionaryPronouns.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OwnDictionaryForms(entry, lang)
            }
        } else OwnDictionaryEntryCard(entry, meanings, target, lang, speak, onLookup)
    }
        }
      }
    }
}

@Composable
internal fun WordFamilySection(
    entry: Entry, relatives: List<Entry>, lang: LanguageSpec, target: String,
    onLookup: (DictionaryHeadword) -> Unit, expanded: Boolean, onExpandChange: (Boolean) -> Unit,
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
        stringResource(Res.string.own_dictionary_word_family), shown.size, entry.id, "word-family",
        icon = Icons.Outlined.AccountTree, expanded = expanded, onExpandChange = onExpandChange,
    ) {
        val byPos = shown.filter { it !== ownOpposite }.groupBy { it.pos }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (ownOpposite != null) Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
            ) {
                val (positive, negative) = if (entry.negative) ownOpposite to entry else entry to ownOpposite
                FamilyPairRow(positive, negative, entry.headword(), lang, target, onLookup)
            }
            for (pos in shownPos) {
                val group = byPos[pos] ?: continue
                val label = partOfSpeechResource(pos)?.let { stringResource(it) } ?: pos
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
                        Surface(
                            modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                label, Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelSmall.merge(contentStyle(label)),
                            )
                        }
                        group.filter { it !in paired }.forEachIndexed { index, relative ->
                            if (index > 0) HorizontalDivider(
                                Modifier.padding(horizontal = 12.dp),
                                color = MaterialTheme.colorScheme.outlineVariant,
                            )
                            val negative = partners[relative]
                            if (negative != null) FamilyPairRow(relative, negative, null, lang, target, onLookup)
                            else FamilyWord(relative, lang, target, onLookup, Modifier.fillMaxWidth())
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
    positive: Entry, negative: Entry, current: DictionaryHeadword?, lang: LanguageSpec, target: String,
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
                    word, lang, target, onLookup, Modifier.weight(1f).fillMaxHeight(),
                    tintedPrefix = if (index == 1) prefix else "", isCurrent = isCurrent,
                )
            }
        }
    }
}

internal fun Entry.displayDictionaryHeadword(lang: LanguageSpec): String =
    if (lang.dictionaryHeadwordArticles) wordFamilyArticle(lang).orEmpty() + word
    else forms["stressed"]?.firstOrNull()?.takeIf(String::isNotBlank) ?: word

@Composable
internal fun dictionaryGenderLabel(entry: Entry, lang: LanguageSpec): String {
    if (lang.dictionaryPluralArticles.isEmpty() && lang.script != Script.CYRILLIC) return entry.gender
    return when (entry.gender) {
        "m" -> stringResource(Res.string.own_form_m)
        "f" -> stringResource(Res.string.own_form_f)
        "mf" -> stringResource(Res.string.own_form_m) + " / " + stringResource(Res.string.own_form_f)
        "n" -> stringResource(Res.string.own_de_neuter)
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

@Composable
private fun FamilyWord(
    relative: Entry, lang: LanguageSpec, target: String, onLookup: (DictionaryHeadword) -> Unit,
    modifier: Modifier, tintedPrefix: String = "", isCurrent: Boolean = false,
) {
    val article = relative.wordFamilyArticle(lang)
    val meaning = relative.wordFamilyMeaning(target, lang)
    val accent = MaterialTheme.colorScheme.tertiary
    val word = buildAnnotatedString {
        if (article != null) withStyle(SpanStyle(fontWeight = FontWeight.Normal, color = MaterialTheme.colorScheme.onSurfaceVariant)) { append(article) }
        if (tintedPrefix.isNotEmpty()) withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Bold)) { append(tintedPrefix) }
        append(relative.word.drop(tintedPrefix.length))
    }
    Column(
        modifier
            .then(if (isCurrent) Modifier else Modifier.clickable(role = Role.Button) { onLookup(DictionaryHeadword(relative.word, relative.pos)) })
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            word, Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodyMedium.merge(contentStyle(relative.word))
                .copy(fontWeight = FontWeight.SemiBold),
            color = if (isCurrent) MaterialTheme.colorScheme.primary else Color.Unspecified,
        )
        if (meaning.isNotBlank()) Text(
            meaning, Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall.merge(contentStyle(meaning)),
        )
    }
}

@Composable
private fun bestExampleContent(entry: Entry, lang: LanguageSpec, target: String, speak: (String) -> Unit, onLookup: (String) -> Unit) {
    val example = entry.senses.firstNotNullOfOrNull { it.examples.firstOrNull() } ?: entry.moreExamples.firstOrNull()?.let { Example(it, "", "") } ?: return
    Column {
        EntryText(example.text, lang, onLookup, Modifier, MaterialTheme.typography.bodyMedium.merge(contentStyle(example.text)).copy(fontStyle = FontStyle.Italic), speak = speak)
        val translation = when (target) { "fa" -> example.fa.ifBlank { example.en }; "en" -> example.en; else -> example.fa.ifBlank { example.en } }
        if (translation.isNotBlank()) Text(translation, style = MaterialTheme.typography.bodySmall.merge(contentStyle(translation)), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ExpandableSection(title: String, count: Int, entryId: Long, section: String, forceExpanded: Boolean = false, icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Outlined.Lightbulb, expanded: Boolean? = null,
    onExpandChange: ((Boolean) -> Unit)? = null, content: @Composable () -> Unit,
) {
    val isExpanded = expanded ?: (section !in DictionarySectionMemory.collapsed)
    Column {
        if (section != "meanings") HorizontalDivider(Modifier.padding(horizontal = 16.dp), thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
        val targetExpanded = isExpanded || forceExpanded
        val rotation by animateFloatAsState(if (targetExpanded) 180f else 0f)
        val stateLabel = if (targetExpanded) "Expanded" else "Collapsed"
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button) {
            if (onExpandChange == null) DictionarySectionMemory.set(section, !isExpanded) else onExpandChange(!isExpanded)
        }.semantics { role = Role.Button; stateDescription = stateLabel }.heightIn(min = 48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall.merge(contentStyle(title)))
            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) { Text(count.toString(), Modifier.padding(horizontal = 8.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall) }
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, modifier = Modifier.rotate(rotation), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AnimatedVisibility(targetExpanded, enter = fadeIn(), exit = fadeOut()) {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)) { content() }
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

/** Synonyms, antonyms and plain-word family of an English entry as tappable words. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EnglishRelations(entry: Entry, lang: LanguageSpec, onLookup: (String) -> Unit) {
    if (lang.code != "en") return
    val groups = listOf(
        "Synonyms" to entry.senses.flatMap { it.synonyms }.distinct().take(12),
        "Antonyms" to entry.senses.flatMap { it.antonyms }.distinct().take(12),
        "Family" to entry.familyWords.take(12),
    ).filter { it.second.isNotEmpty() }
    groups.forEach { (label, words) ->
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            words.forEach { w -> AssistChip(onClick = { onLookup(w) }, label = { Text(w) }) }
        }
    }
}

/** Sections the user closed; everything starts open and a closed section stays closed, saved in settings. */
internal object DictionarySectionMemory {
    val collapsed = androidx.compose.runtime.mutableStateListOf<String>()
    private var save: (List<String>) -> Unit = {}
    /** Loads the saved sections once and sets where changes are written. */
    fun bind(saved: List<String>, save: (List<String>) -> Unit) {
        if (collapsed.isEmpty() && saved.isNotEmpty()) collapsed.addAll(saved)
        this.save = save
    }
    fun set(section: String, expanded: Boolean) {
        if (expanded) collapsed.remove(section) else if (section !in collapsed) collapsed.add(section)
        save(collapsed.toList())
    }
}
