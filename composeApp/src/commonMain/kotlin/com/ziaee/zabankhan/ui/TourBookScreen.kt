package com.ziaee.zabankhan.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** One section of the app: a picture with numbers on it, and a note for each number. tools/tour/pictures.py makes the pictures. */
internal class TourPage(val title: StringResource, val picture: DrawableResource, val notes: List<TourNote>, val section: TourSection? = null) {
    constructor(section: TourSection, picture: DrawableResource) : this(section.title, picture, section.steps, section)
}

internal val tourPages = listOf(
    TourPage(TourSection.HOME, Res.drawable.tour_home),
    TourPage(TourSection.LESSONS, Res.drawable.tour_lessons),
    TourPage(TourSection.LESSON, Res.drawable.tour_lesson),
    TourPage(TourSection.READER, Res.drawable.tour_reader),
    TourPage(TourSection.VIDEO, Res.drawable.tour_video),
    TourPage(TourSection.SHADOW, Res.drawable.tour_shadow),
    TourPage(Res.string.dictation_title, Res.drawable.tour_dictation, listOf(
        TourNote(Res.string.tour_dictation_voice_title, Res.string.tour_dictation_voice_text),
        TourNote(Res.string.tour_dictation_lesson_title, Res.string.tour_dictation_lesson_text),
        TourNote(Res.string.tour_dictation_options_title, Res.string.tour_dictation_options_text),
    )),
    TourPage(TourSection.CARDS, Res.drawable.tour_cards),
    TourPage(TourSection.BACKUP, Res.drawable.tour_backup),
)

/** Every section in order, without needing a text, a video or a connection. [openTour] shows the balloons on the screen itself. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TourBookScreen(openTour: (TourSection) -> Unit, back: () -> Unit) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    var choosing by remember { mutableStateOf(false) }
    val page = tourPages[index.coerceIn(tourPages.indices)]
    val colors = MaterialTheme.colorScheme
    Scaffold(
        topBar = {
            EditorialTopAppBar(title = stringResource(Res.string.tour_settings_title), back = back, windowInsets = TopAppBarDefaults.windowInsets)
        },
        bottomBar = {
            Surface(color = colors.surface) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                ) {
                    val button = Modifier.weight(1f, fill = false).widthIn(max = 260.dp).fillMaxWidth().heightIn(min = 48.dp)
                    OutlinedButton({ index-- }, button, enabled = index > 0) { Text(stringResource(Res.string.tour_previous)) }
                    val last = index == tourPages.lastIndex
                    Button({ if (last) back() else index++ }, button) { Text(stringResource(if (last) Res.string.tour_done else Res.string.tour_next)) }
                }
            }
        },
    ) { padding ->
        key(page) {
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                    Surface(
                        { choosing = true }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
                        color = colors.surface, border = BorderStroke(1.dp, colors.outlineVariant),
                    ) {
                        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(page.title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                stringResource(Res.string.tour_count, formatReaderNumber(index + 1), formatReaderNumber(tourPages.size)),
                                style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant,
                            )
                            Icon(Icons.Default.ArrowDropDown, stringResource(Res.string.tour_choose))
                        }
                    }
                    DropdownMenu(choosing, { choosing = false }) {
                        tourPages.forEachIndexed { number, other ->
                            DropdownMenuItem(
                                { Text(stringResource(other.title), fontWeight = if (number == index) FontWeight.Bold else null) },
                                { index = number; choosing = false },
                            )
                        }
                    }
                }
                val frame = RoundedCornerShape(16.dp)
                Image(
                    painterResource(page.picture), null,
                    Modifier.heightIn(max = 380.dp).clip(frame).border(1.dp, colors.outlineVariant, frame), contentScale = ContentScale.Fit,
                )
                page.notes.forEachIndexed { number, note ->
                    Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(26.dp).background(colors.primary, CircleShape).clearAndSetSemantics {}, Alignment.Center) {
                            Text(formatReaderNumber(number + 1), color = colors.onPrimary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(stringResource(note.title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(desktopStringResource(note.text, note.desktopText), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                page.section?.let { section ->
                    TextButton({ openTour(section) }) { Text(stringResource(Res.string.tour_show_live)) }
                    if (section in needContent) Text(
                        stringResource(Res.string.tour_live_note), Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** Their balloons wait until a lesson, a text, a video or a card is open. */
private val needContent = setOf(TourSection.LESSON, TourSection.READER, TourSection.VIDEO, TourSection.SHADOW, TourSection.CARDS)
