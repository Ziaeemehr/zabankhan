@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.ziaee.zabankhan.grammar

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.style.TextAlign
import com.ziaee.zabankhan.learning.loadLearningImage
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.all
import com.ziaee.zabankhan.resources.grammar_related
import com.ziaee.zabankhan.resources.grammar_poster_image_unavailable
import com.ziaee.zabankhan.resources.grammar_poster_related_lesson
import com.ziaee.zabankhan.resources.grammar_poster_topics
import com.ziaee.zabankhan.resources.grammar_posters
import com.ziaee.zabankhan.resources.grammar_posters_empty
import com.ziaee.zabankhan.ui.theme.ZabankhanDesign
import org.jetbrains.compose.resources.stringResource

@Composable
fun GrammarPostersScreen(
    posters: List<GrammarPoster>,
    notes: List<GrammarNote>,
    sections: List<GrammarIndexSection>,
    showPersian: Boolean,
    onBack: () -> Unit,
    onOpenNote: (String) -> Unit,
) {
    val notesById = remember(notes) { notes.associateBy { it.id } }
    val sectionsByNote = remember(sections) {
        sections.flatMap { section -> section.noteIds().map { it to section } }.toMap()
    }
    val levels = remember(posters, notesById) {
        posters.mapNotNull { it.notes.firstOrNull()?.let(notesById::get)?.level }.distinct().sorted()
    }
    var selectedLevel by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedTopic by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedPoster by remember { mutableStateOf<GrammarPoster?>(null) }
    val activeLevel = selectedLevel?.takeIf { it in levels }
    val groups = remember(posters, notesById, sectionsByNote, activeLevel) {
        posters.filter { activeLevel == null || it.notes.firstOrNull()?.let(notesById::get)?.level == activeLevel }
            .groupBy { it.notes.firstOrNull()?.let(sectionsByNote::get) }
    }
    val topics = sections.filter { it in groups }
    val activeTopic = selectedTopic?.takeIf { id -> topics.any { it.id == id } }
    val spacing = ZabankhanDesign.spacing
    androidx.compose.ui.backhandler.BackHandler(selectedPoster != null) { selectedPoster = null }
    selectedPoster?.let { poster ->
        PosterViewer(poster.file, if (showPersian) poster.titleFa else poster.titleLearning) { selectedPoster = null }
        return
    }
    GrammarPage(topBar = { GrammarBackRow(onBack, stringResource(Res.string.grammar_posters)) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(spacing.small),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.small),
        ) {
            if (posters.isEmpty()) item {
                Column(
                    Modifier.padding(top = spacing.xLarge),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(spacing.small),
                ) {
                    Icon(
                        Icons.Default.Collections,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(ZabankhanDesign.sizes.touchTarget),
                    )
                    Text(
                        stringResource(Res.string.grammar_posters_empty),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (levels.size > 1) item(key = "levels") {
                FlowRow(
                    Modifier.widthIn(max = ZabankhanDesign.sizes.readerMeasure).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.xSmall),
                ) {
                    FilterChip(
                        selected = activeLevel == null,
                        onClick = { selectedLevel = null; selectedTopic = null },
                        label = { Text(stringResource(Res.string.all)) },
                    )
                    levels.forEach { level ->
                        FilterChip(
                            selected = activeLevel == level,
                            onClick = { selectedLevel = level; selectedTopic = null },
                            label = { Text(level) },
                        )
                    }
                }
            }
            if (topics.size > 1) item(key = "topics") {
                Column(
                    Modifier.widthIn(max = ZabankhanDesign.sizes.readerMeasure).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(spacing.half),
                ) {
                    Text(
                        stringResource(Res.string.grammar_poster_topics),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.xSmall)) {
                        FilterChip(
                            selected = activeTopic == null,
                            onClick = { selectedTopic = null },
                            label = { Text(stringResource(Res.string.all)) },
                        )
                        topics.forEach { topic ->
                            FilterChip(
                                selected = activeTopic == topic.id,
                                onClick = { selectedTopic = topic.id },
                                label = { Text(topic.posterTitle(showPersian)) },
                            )
                        }
                    }
                }
            }
            for (section in sections + listOf(null)) {
                if (activeTopic != null && section?.id != activeTopic) continue
                val sectionPosters = groups[section].orEmpty()
                if (sectionPosters.isEmpty()) continue
                if (section != null) item(key = "section:${section.id}") {
                    val title = section.posterTitle(showPersian)
                    Column(
                        modifier = Modifier.widthIn(max = ZabankhanDesign.sizes.readerMeasure),
                        verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
                    ) {
                        GrammarText(
                            GrammarCell(title),
                            rtl = grammarIsRtlText(title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        HorizontalDivider()
                    }
                }
                items(sectionPosters, key = { "poster:${it.id}" }) { poster ->
                    val linkedNotes = poster.notes.distinct().mapNotNull(notesById::get)
                    PosterCard(poster, linkedNotes, showPersian, onOpenNote) { selectedPoster = poster }
                }
            }
        }
    }
}

private fun GrammarIndexSection.posterTitle(showPersian: Boolean): String =
    (if (showPersian) titleFa else titleLearning).substringAfter(". ")

@Composable
private fun PosterCard(
    poster: GrammarPoster,
    linkedNotes: List<GrammarNote>,
    showPersian: Boolean,
    onOpenNote: (String) -> Unit,
    onOpenPoster: () -> Unit,
) {
    val spacing = ZabankhanDesign.spacing
    val primary = linkedNotes.firstOrNull()
    val subtitle = if (showPersian) poster.titleFa else poster.titleEnglish
    Card(Modifier.widthIn(max = ZabankhanDesign.sizes.readerMeasure).fillMaxWidth()) {
        Column(
            Modifier.padding(spacing.small),
            verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xSmall),
            ) {
                GrammarText(
                    GrammarCell(poster.titleLearning),
                    rtl = grammarIsRtlText(poster.titleLearning),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                )
                primary?.let { GrammarLevelBadge(it.level) }
            }
            if (subtitle.isNotBlank() && subtitle != poster.titleLearning) {
                GrammarText(GrammarCell(subtitle), rtl = grammarIsRtlText(subtitle), secondary = true)
            }
            primary?.let { note ->
                PosterLessonLink(note, showPersian) { onOpenNote(note.id) }
            }
        }
        if (poster.file.endsWith(".webp", ignoreCase = true)) {
            Box(Modifier.clickable(onClick = onOpenPoster)) {
                PosterThumbnail(poster.file, subtitle.ifBlank { poster.titleLearning })
            }
        }
        if (linkedNotes.size > 1) {
            Column(
                Modifier.padding(spacing.small),
                verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
            ) {
                Text(stringResource(Res.string.grammar_related), style = MaterialTheme.typography.titleSmall)
                linkedNotes.drop(1).forEach { note ->
                    PosterLessonLink(note, showPersian, primary = false) { onOpenNote(note.id) }
                }
            }
        }
    }
}

@Composable
private fun PosterLessonLink(
    note: GrammarNote,
    showPersian: Boolean,
    primary: Boolean = true,
    onClick: () -> Unit,
) {
    val spacing = ZabankhanDesign.spacing
    val title = if (showPersian) note.titleFa.ifBlank { note.titleLearning } else note.titleLearning
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (primary) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        contentColor = if (primary) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            Modifier.padding(spacing.small),
            horizontalArrangement = Arrangement.spacedBy(spacing.xSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.half)) {
                if (primary) Text(
                    stringResource(Res.string.grammar_poster_related_lesson),
                    style = MaterialTheme.typography.labelMedium,
                )
                GrammarText(
                    GrammarCell(title),
                    rtl = grammarIsRtlText(title),
                    color = if (primary) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                )
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
        }
    }
}

@Composable
internal fun PosterImage(file: String, description: String, modifier: Modifier = Modifier) {
    val image by produceState<Pair<Boolean, ImageBitmap?>>(false to null, file) {
        value = true to loadLearningImage(file)
    }
    val (loaded, bitmap) = image
    Box(modifier.fillMaxWidth().aspectRatio(1080f / 1920f), contentAlignment = Alignment.Center) {
        if (bitmap != null) Image(bitmap, contentDescription = description, modifier = Modifier.fillMaxSize())
        else {
            if (!loaded) CircularProgressIndicator()
            else Text(stringResource(Res.string.grammar_poster_image_unavailable))
        }
    }
}
