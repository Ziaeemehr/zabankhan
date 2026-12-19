package com.ziaee.zabankhan.grammar

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.style.TextAlign
import com.ziaee.zabankhan.learning.loadLearningImage
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.grammar_poster_image_unavailable
import com.ziaee.zabankhan.resources.grammar_poster_related_lesson
import com.ziaee.zabankhan.resources.grammar_posters
import com.ziaee.zabankhan.resources.grammar_posters_empty
import com.ziaee.zabankhan.ui.theme.ZabankhanDesign
import org.jetbrains.compose.resources.stringResource

@Composable
fun GrammarPostersScreen(
    posters: List<GrammarPoster>,
    notes: List<GrammarNote>,
    showPersian: Boolean,
    onBack: () -> Unit,
    onOpenNote: (String) -> Unit,
) {
    val notesById = remember(notes) { notes.associateBy { it.id } }
    val spacing = ZabankhanDesign.spacing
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
            items(posters, key = { it.id }) { poster ->
                Card(Modifier.widthIn(max = ZabankhanDesign.sizes.readerMeasure).fillMaxWidth()) {
                    val subtitle = if (showPersian) poster.titleFa else poster.titleEnglish
                    Column(
                        Modifier.padding(spacing.small),
                        verticalArrangement = Arrangement.spacedBy(spacing.xSmall),
                    ) {
                        GrammarText(
                            GrammarCell(poster.titleLearning),
                            rtl = grammarIsRtlText(poster.titleLearning),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        if (subtitle.isNotBlank() && subtitle != poster.titleLearning) {
                            GrammarText(GrammarCell(subtitle), rtl = grammarIsRtlText(subtitle), secondary = true)
                        }
                        poster.notes.distinct().mapNotNull(notesById::get).forEach { note ->
                            PosterLessonLink(note, showPersian) { onOpenNote(note.id) }
                        }
                    }
                    if (poster.file.endsWith(".webp", ignoreCase = true)) {
                        PosterImage(poster.file, subtitle.ifBlank { poster.titleLearning })
                    }
                }
            }
        }
    }
}

@Composable
private fun PosterLessonLink(note: GrammarNote, showPersian: Boolean, onClick: () -> Unit) {
    val spacing = ZabankhanDesign.spacing
    val title = if (showPersian) note.titleFa.ifBlank { note.titleLearning } else note.titleLearning
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Row(
            Modifier.padding(spacing.small),
            horizontalArrangement = Arrangement.spacedBy(spacing.xSmall),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.half)) {
                Text(
                    stringResource(Res.string.grammar_poster_related_lesson),
                    style = MaterialTheme.typography.labelMedium,
                )
                GrammarText(
                    GrammarCell(title),
                    rtl = grammarIsRtlText(title),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
        }
    }
}

@Composable
private fun PosterImage(file: String, description: String) {
    val image by produceState<Pair<Boolean, ImageBitmap?>>(false to null, file) {
        value = true to loadLearningImage(file)
    }
    val (loaded, bitmap) = image
    if (bitmap != null) {
        Image(
            bitmap,
            contentDescription = description,
            modifier = Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height),
        )
    } else {
        Box(
            Modifier.fillMaxWidth().padding(ZabankhanDesign.spacing.small),
            contentAlignment = Alignment.Center,
        ) {
            if (!loaded) CircularProgressIndicator()
            else Text(stringResource(Res.string.grammar_poster_image_unavailable))
        }
    }
}
