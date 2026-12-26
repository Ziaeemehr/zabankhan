package com.ziaee.zabankhan.dictionary

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.contentStyle
import org.jetbrains.compose.resources.stringResource

private val caseResources = linkedMapOf(
    "nominative" to Res.string.own_ru_nominative,
    "genitive" to Res.string.own_ru_genitive,
    "dative" to Res.string.own_ru_dative,
    "accusative" to Res.string.own_ru_accusative,
    "instrumental" to Res.string.own_ru_instrumental,
    "prepositional" to Res.string.own_ru_prepositional,
)

internal val russianCases: Set<String> = caseResources.keys

/** Case rows in grammar order, padded to one width: 1 column, sg/pl, or m/n/f/pl. */
internal fun russianCaseRows(forms: Map<String, List<String>>): List<Pair<String, List<String>>> {
    val found = caseResources.keys.mapNotNull { case -> forms[case]?.let { case to it } }
    val width = found.maxOfOrNull { it.second.size } ?: return emptyList()
    return found.map { (case, cells) -> case to List(width) { cells.getOrElse(it) { "" } } }
}

/** Names of the Russian form keys, values and redirect label codes. */
@Composable
internal fun russianFormNames(): Map<String, String> {
    val cases = caseResources.mapValues { (_, name) -> stringResource(name) }
    val imperfective = stringResource(Res.string.own_ru_imperfective)
    val perfective = stringResource(Res.string.own_ru_perfective)
    val gerund = stringResource(Res.string.own_es_gerund)
    val participle = stringResource(Res.string.own_ru_participle)
    val neuter = stringResource(Res.string.own_de_neuter)
    return cases + mapOf(
        "nom" to cases.getValue("nominative"), "gen" to cases.getValue("genitive"), "dat" to cases.getValue("dative"),
        "acc" to cases.getValue("accusative"), "ins" to cases.getValue("instrumental"), "pre" to cases.getValue("prepositional"),
        "prep" to cases.getValue("prepositional"), "n" to neuter, "neuter" to neuter,
        "plural" to stringResource(Res.string.own_form_pl),
        "aspect" to stringResource(Res.string.own_ru_aspect),
        "aspect_partner" to stringResource(Res.string.own_ru_aspect_partner),
        "imperfective" to imperfective, "perfective" to perfective,
        "both" to "$imperfective / $perfective",
        "animacy" to stringResource(Res.string.own_ru_animacy),
        "animate" to stringResource(Res.string.own_ru_animate),
        "inanimate" to stringResource(Res.string.own_ru_inanimate),
        "indeclinable" to stringResource(Res.string.own_ru_indeclinable),
        "short_forms" to stringResource(Res.string.own_ru_short_forms),
        "comparative" to stringResource(Res.string.own_de_comparative),
        "superlative" to stringResource(Res.string.own_de_superlative),
        "gerund" to gerund, "ger" to gerund, "participles" to participle, "participle" to participle, "part" to participle,
    )
}

/**
 * Always LTR. Each case name takes its own line. Number heads two columns; the four gender forms carry their
 * label and wrap whole, so long adjectives fit a phone without breaking or scrolling.
 */
@Composable
internal fun RussianCaseTable(forms: Map<String, List<String>>) {
    val rows = russianCaseRows(forms)
    if (rows.isEmpty()) return
    val width = rows.first().second.size
    val headers = when (width) {
        2 -> listOf(Res.string.own_form_sg, Res.string.own_form_pl)
        4 -> listOf(Res.string.own_ru_col_m, Res.string.own_ru_col_n, Res.string.own_ru_col_f, Res.string.own_ru_col_pl)
        else -> emptyList()
    }.map { stringResource(it) }
    val title = stringResource(Res.string.own_ru_declension)
    val style = MaterialTheme.typography.bodySmall
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    Text(title, style = MaterialTheme.typography.labelMedium.merge(contentStyle(title)))
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .45f), shape = MaterialTheme.shapes.medium) {
            Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (width == 2) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    headers.forEach { Text(it, Modifier.weight(1f), color = labelColor, style = style.merge(contentStyle(it))) }
                }
                rows.forEachIndexed { index, (case, values) ->
                    if (index > 0 || width == 2) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    val label = stringResource(caseResources.getValue(case))
                    Text(label, color = labelColor, style = MaterialTheme.typography.labelSmall.merge(contentStyle(label)))
                    if (width == 4) FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        values.zip(headers).forEach { (value, head) ->
                            Text(buildAnnotatedString {
                                withStyle(SpanStyle(color = labelColor)) { append("$head\u00A0") }
                                append(value.ifBlank { "—" })
                            }, color = MaterialTheme.colorScheme.onSurface, style = style.merge(contentStyle(value)))
                        }
                    } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        values.forEach {
                            Text(it.ifBlank { "—" }, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface, style = style.merge(contentStyle(it)))
                        }
                    }
                }
            }
        }
    }
}
