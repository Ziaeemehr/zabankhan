package com.ziaee.zabankhan.grammar

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
fun GrammarIndexScreen(sections: List<GrammarIndexSection>, notes: List<GrammarNote>, showPersian: Boolean,
    onBack: () -> Unit, onOpenNote: (String) -> Unit
) {
    val byId = remember(notes) { notes.associateBy { it.id } }
    GrammarPage(topBar = { GrammarBackRow(onBack, stringResource(Res.string.grammar_study_index)) }) { padding ->
        LazyColumn(state = rememberLazyListState(), modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text(stringResource(Res.string.grammar_study_index_hint)) }
            items(sections, key = { it.id }) { section ->
                Card(Modifier.fillMaxWidth()) {
                    GrammarIndexBranch(section, byId, showPersian, onOpenNote)
                }
            }
        }
    }
}

@Composable
private fun GrammarIndexBranch(section: GrammarIndexSection, byId: Map<String, GrammarNote>, showPersian: Boolean,
    onOpenNote: (String) -> Unit
) {
    var expanded by rememberSaveable(section.id) { mutableStateOf(false) }
    val description = stringResource(if (expanded) Res.string.grammar_index_expanded else Res.string.grammar_index_collapsed)
    Column(Modifier.fillMaxWidth().padding(8.dp)) {
        TextButton(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth().semantics { stateDescription = description }) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                GrammarText(GrammarCell(section.titleLearning), rtl = grammarIsRtlText(section.titleLearning),
                    style = MaterialTheme.typography.titleMedium)
                if (showPersian) GrammarText(GrammarCell(section.titleFa), rtl = grammarIsRtlText(section.titleFa),
                    secondary = true, style = MaterialTheme.typography.bodySmall)
            }
            Icon(if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, contentDescription = null)
        }
        if (expanded) {
            section.notes.forEachIndexed { index, id ->
                byId[id]?.let { note ->
                    TextButton(onClick = { onOpenNote(id) }, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val label = "${index + 1}. ${note.titleLearning} (${note.level})"
                            GrammarText(GrammarCell(label), rtl = grammarIsRtlText(label))
                            if (showPersian) GrammarText(GrammarCell(note.titleFa), rtl = grammarIsRtlText(note.titleFa),
                                secondary = true, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            section.children.forEach { child -> key(child.id) {
                GrammarIndexBranch(child, byId, showPersian, onOpenNote)
            } }
        }
    }
}
