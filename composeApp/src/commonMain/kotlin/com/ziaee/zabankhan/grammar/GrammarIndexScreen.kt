package com.ziaee.zabankhan.grammar

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
fun GrammarIndexScreen(sections: List<GrammarIndexSection>, notes: List<GrammarNote>, showPersian: Boolean,
    onBack: () -> Unit, onOpenNote: (String) -> Unit
) {
    val byId = remember(notes) { notes.associateBy { it.id } }
    var expanded by rememberSaveable { mutableStateOf(listOf<String>()) }
    val rows = remember(sections, expanded) { grammarTreeRows(sections, expanded.toSet()) }
    val guideColor = MaterialTheme.colorScheme.outlineVariant
    GrammarPage(topBar = { GrammarBackRow(onBack, stringResource(Res.string.grammar_study_index)) }) { padding ->
        LazyColumn(state = rememberLazyListState(), modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp)) {
            item(key = "hint") { Text(stringResource(Res.string.grammar_study_index_hint), modifier = Modifier.padding(bottom = 16.dp)) }
            items(rows, key = { it.key }) { row ->
                // The tree follows the learning titles; each translation keeps its own text direction.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    val branch = (row as? GrammarTreeRow.Branch)?.section
                    val lesson = (row as? GrammarTreeRow.Lesson)?.let { byId[it.id] }
                    val isExpanded = branch?.id in expanded
                    val description = stringResource(if (isExpanded) Res.string.grammar_index_expanded else Res.string.grammar_index_collapsed)
                    TextButton(
                        onClick = {
                            if (branch != null) expanded = if (isExpanded) expanded - branch.id else expanded + branch.id
                            else if (lesson != null) onOpenNote(lesson.id)
                        },
                        modifier = Modifier.fillMaxWidth().drawBehind {
                            for (level in 0 until row.depth) {
                                val x = (level * 16 + 8).dp.toPx()
                                drawLine(guideColor, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                            }
                            if (row.depth > 0) drawLine(guideColor,
                                Offset(((row.depth - 1) * 16 + 8).dp.toPx(), size.height / 2),
                                Offset((row.depth * 16 + 16).dp.toPx(), size.height / 2), 1.dp.toPx())
                        }.then(if (branch != null) Modifier.semantics { stateDescription = description } else Modifier),
                        contentPadding = PaddingValues(start = (row.depth * 16).dp, end = 8.dp, top = 8.dp, bottom = 8.dp)
                    ) {
                        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            if (branch != null) Icon(if (isExpanded) Icons.Default.Remove else Icons.Default.Add, contentDescription = null)
                            else Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val title = branch?.titleLearning ?: "${(row as GrammarTreeRow.Lesson).number}. ${lesson?.titleLearning.orEmpty()} (${lesson?.level.orEmpty()})"
                            GrammarText(GrammarCell(title), rtl = grammarIsRtlText(title),
                                style = if (branch != null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge)
                            if (showPersian) {
                                val meaning = branch?.titleFa ?: lesson?.titleFa.orEmpty()
                                GrammarText(GrammarCell(meaning), rtl = grammarIsRtlText(meaning),
                                    secondary = true, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
