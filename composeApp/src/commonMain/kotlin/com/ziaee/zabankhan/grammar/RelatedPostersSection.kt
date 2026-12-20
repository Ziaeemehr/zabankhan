package com.ziaee.zabankhan.grammar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ziaee.zabankhan.learning.loadLearningImage
import com.ziaee.zabankhan.datapack.LanguageDataPacks
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.grammar_posters

/** Poster thumbnails for grammar notes; tap opens a full-screen dialog viewer. Renders nothing when none match. */
@Composable
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
fun RelatedPostersSection(language: String, noteIds: Collection<String>, meaningLocale: String, cardColor: Color, inkColor: Color) {
    val posters by produceState(emptyList<GrammarPoster>(), language, noteIds) {
        value = LanguageDataPacks.load(language)?.posters.orEmpty()
            .filter { poster -> poster.notes.any { it in noteIds } }
            .filter { poster -> loadLearningImage(poster.file) != null }
    }
    var selected by remember { mutableStateOf<GrammarPoster?>(null) }
    if (posters.isEmpty()) return
    val fa = meaningLocale.substringBefore('-') == "fa"
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.grammar_posters), color = inkColor, style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            posters.forEach { poster ->
                val title = if (fa) poster.titleFa else poster.titleLearning
                key(poster.id) {
                    Column(Modifier.fillMaxWidth(.48f).clip(RoundedCornerShape(14.dp)).background(cardColor).clickable { selected = poster }.padding(8.dp)) {
                        PosterThumbnail(poster.file, title, Modifier.clip(RoundedCornerShape(10.dp)))
                        Text(title, Modifier.padding(top = 6.dp), color = inkColor, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
    selected?.let { poster ->
        Dialog({ selected = null }, DialogProperties(usePlatformDefaultWidth = false)) {
            PosterViewer(poster.file, if (fa) poster.titleFa else poster.titleLearning) { selected = null }
        }
    }
}
