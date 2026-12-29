package com.ziaee.zabankhan.learning

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.speech.createAudioPlayer
import com.ziaee.zabankhan.ui.EditorialIconButton
import com.ziaee.zabankhan.ui.EditorialListRow
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.EditorialTopAppBar
import com.ziaee.zabankhan.ui.contentStyle
import com.ziaee.zabankhan.ui.languageName
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.Font
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import kotlin.random.Random

internal val alphabetColors = listOf(Color(0xFF2F6BFF), Color(0xFFD93A3F), Color(0xFF0F7F78), Color(0xFF6B3FD4))
internal val alphabetYellow = Color(0xFFFFD23F)
internal val alphabetNavy = Color(0xFF17203A)
private val alphabetEasing = CubicBezierEasing(.2f, .8f, .2f, 1f)

/** One colour per station; with a single station the cards take turns, so the lesson is not all blue. */
private fun AlphabetLesson.cardColor(station: Int, card: Int) =
    alphabetColors[(if (stations.size > 1) station else card) % alphabetColors.size]

private enum class AlphabetPage { Home, Card, Quiz, End, Board, Guide }

private val russianStations = listOf(
    Res.string.alphabet_known to Res.string.alphabet_known_body,
    Res.string.alphabet_false_friends to Res.string.alphabet_false_friends_body,
    Res.string.alphabet_new_shapes to Res.string.alphabet_new_shapes_body,
    Res.string.alphabet_sh_signs to Res.string.alphabet_sh_signs_body,
)

/** Only an alphabet taught letter by letter has several stations; the others have one for their sounds. */
private fun AlphabetLesson.stationTitle(station: Int): Pair<StringResource, StringResource> =
    if (stations.size == 1) Res.string.alphabet_sounds to Res.string.alphabet_sounds_body else russianStations[station]

@Composable
internal fun alphabetGlyphFamily() = FontFamily(Font(Res.font.rubik_extrabold, FontWeight.ExtraBold))

@Composable
private fun handwritingFamily() = FontFamily(Font(Res.font.marckscript_regular))

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun AlphabetScreen(
    language: String,
    meaningLocale: String,
    finished: Map<String, Int>,
    record: suspend (String, Int) -> Unit,
    feedbackPrefs: LessonFeedbackPrefs,
    back: () -> Unit,
    openFirstLesson: () -> Unit,
) {
    val feedback by feedbackPrefs.options.collectAsState(LessonFeedbackOptions())
    val lesson by produceState<AlphabetLesson?>(null, language) { value = loadAlphabetLesson(language) }
    var page by rememberSaveable(language) { mutableStateOf(AlphabetPage.Home) }
    var station by rememberSaveable(language) { mutableIntStateOf(0) }
    var card by rememberSaveable(language) { mutableIntStateOf(0) }
    var cardFromBoard by rememberSaveable(language) { mutableStateOf(false) }
    var seed by rememberSaveable(language) { mutableIntStateOf(0) }
    var round by rememberSaveable(language) { mutableIntStateOf(0) }
    var score by rememberSaveable(language) { mutableIntStateOf(0) }
    var picked by rememberSaveable(language) { mutableIntStateOf(-1) }

    val scope = rememberCoroutineScope()
    val player = remember { createAudioPlayer() }
    var playing by remember { mutableStateOf<Job?>(null) }
    var audioFailed by remember { mutableStateOf(false) }
    DisposableEffect(player) { onDispose { player.stop() } }
    val play: (String) -> Unit = { clip ->
        playing?.cancel()
        playing = scope.launch {
            try {
                audioFailed = false
                player.play(alphabetClipPath(language, clip))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                audioFailed = true
            }
        }
    }
    val effects = rememberLessonResponseEffects(feedback, "alphabet:$language")
    val colors = interactiveLessonColors()

    fun openCard(newStation: Int, index: Int, fromBoard: Boolean = false) {
        station = newStation
        card = index
        cardFromBoard = fromBoard
        page = AlphabetPage.Card
    }
    fun startQuiz() {
        seed = Random.nextInt()
        round = 0
        score = 0
        picked = -1
        page = AlphabetPage.Quiz
    }
    fun leavePage() {
        playing?.cancel()
        page = if (page == AlphabetPage.Card && cardFromBoard) AlphabetPage.Board else AlphabetPage.Home
    }
    BackHandler(page != AlphabetPage.Home) { leavePage() }

    Box(Modifier.fillMaxSize().background(colors.page), contentAlignment = Alignment.TopCenter) {
        val loaded = lesson ?: return@Box
        Column(Modifier.widthIn(max = 600.dp).fillMaxSize()) {
            when (page) {
                AlphabetPage.Home -> AlphabetHome(
                    loaded, language, finished, colors, back, openFirstLesson,
                    openStation = { openCard(it, 0) },
                    openBoard = { page = AlphabetPage.Board },
                    openGuide = { page = AlphabetPage.Guide },
                )
                AlphabetPage.Card -> {
                    val cards = loaded.stations[station]
                    val shown = cards[card]
                    LaunchedEffect(shown) { play(shown.audio) }
                    AlphabetCardPage(
                        shown, card, cards.size, loaded.cardColor(station, card), meaningLocale, feedback.motion, audioFailed, colors,
                        close = ::leavePage,
                        play = play,
                        previous = if (card > 0) ({ card-- }) else null,
                        next = { if (card < cards.lastIndex) card++ else startQuiz() },
                    )
                }
                AlphabetPage.Quiz -> {
                    val rounds = remember(loaded, station, seed) { alphabetQuiz(loaded.stations[station], Random(seed)) }
                    val current = rounds[round]
                    LaunchedEffect(current) { if (picked < 0) play(current.answer.audio) }
                    AlphabetQuizPage(
                        current, round, rounds.size, picked, alphabetColors[station], meaningLocale, audioFailed, colors,
                        close = ::leavePage,
                        play = { play(current.answer.audio) },
                        pick = { option ->
                            val right = current.options[option] == current.answer
                            picked = option
                            if (right) score++
                            playing?.cancel()
                            effects.start(right, feedback)
                        },
                        next = {
                            if (round < rounds.lastIndex) {
                                picked = -1
                                round++
                            } else {
                                // The store drops a zero, but a played station is finished whatever the score.
                                val result = score.coerceAtLeast(1)
                                scope.launch { record(alphabetStationKey(language, station), result) }
                                page = AlphabetPage.End
                            }
                        },
                    )
                }
                AlphabetPage.End -> AlphabetEnd(loaded.stations[station], score, alphabetColors[station], colors, ::startQuiz) { page = AlphabetPage.Home }
                AlphabetPage.Board -> AlphabetBoard(loaded, colors, audioFailed, ::leavePage, play) { newStation, index -> openCard(newStation, index, true) }
                AlphabetPage.Guide -> AlphabetGuide(loaded.stations.size > 1, colors, ::leavePage)
            }
        }
    }
}

@Composable
private fun ColumnScope.AlphabetHome(
    lesson: AlphabetLesson,
    language: String,
    finished: Map<String, Int>,
    colors: InteractiveLessonColors,
    back: () -> Unit,
    openFirstLesson: () -> Unit,
    openStation: (Int) -> Unit,
    openBoard: () -> Unit,
    openGuide: () -> Unit,
) {
    val done = lesson.stations.indices.map { alphabetStationKey(language, it) in finished }
    val next = done.indexOf(false).coerceAtLeast(0)
    EditorialTopAppBar(stringResource(Res.string.alphabet_title), back)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        AlphabetHero(lesson, Modifier.fillMaxWidth().height(190.dp))
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Languages.byCode(language)?.let {
                AlphabetText(
                    stringResource(Res.string.alphabet_heading, languageName(it)), colors.ink, 24, FontWeight.ExtraBold,
                    Modifier.semantics { heading() },
                )
            }
            AlphabetText(
                if (lesson.stations.size > 1) stringResource(Res.string.alphabet_summary_letters, formatReaderNumber(lesson.letters.size), formatReaderNumber(lesson.stations.size))
                else stringResource(Res.string.alphabet_summary_sounds, formatReaderNumber(lesson.stations.single().size), formatReaderNumber(lesson.letters.size)),
                colors.secondary, 15,
            )
            lesson.stations.forEachIndexed { index, cards ->
                val (title, body) = lesson.stationTitle(index)
                Row(
                    Modifier.fillMaxWidth().alphabetTile(colors, onClick = { openStation(index) }).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Box(Modifier.size(66.dp).background(alphabetColors[index], RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
                        if (done[index]) Icon(Icons.Default.Check, null, Modifier.size(36.dp), tint = Color.White)
                        // The third card, because the first letters of the stations look alike.
                        else AlphabetGlyph(cards[2].upper.substringBefore(' ').trimEnd(','), 32.dp)
                    }
                    Column(Modifier.weight(1f)) {
                        AlphabetText(stringResource(title), colors.ink, 16, FontWeight.Bold)
                        AlphabetText(stringResource(body), colors.secondary, 13)
                        AlphabetText(
                            if (done[index]) stringResource(Res.string.alphabet_station_done)
                            else stringResource(Res.string.alphabet_station_size, formatReaderNumber(cards.size)),
                            colors.secondary, 13,
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AlphabetShortcut(Icons.Default.GridView, stringResource(Res.string.alphabet_all_letters), colors, openBoard)
                AlphabetShortcut(Icons.Default.MenuBook, stringResource(Res.string.alphabet_guide), colors, openGuide)
            }
        }
    }
    AlphabetFooter {
        if (done.all { it }) {
            AlphabetButton(stringResource(Res.string.alphabet_again), colors, null, Modifier.weight(1f)) { openStation(0) }
            AlphabetButton(stringResource(Res.string.alphabet_to_lesson), colors, alphabetColors[0], Modifier.weight(1f), onClick = openFirstLesson)
            return@AlphabetFooter
        }
        AlphabetButton(stringResource(Res.string.alphabet_skip), colors, null, Modifier.weight(1f), onClick = openFirstLesson)
        AlphabetButton(
            stringResource(if (done.any { it }) Res.string.alphabet_continue else Res.string.alphabet_start),
            colors, alphabetColors[next], Modifier.weight(1f),
        ) { openStation(next) }
    }
}

/** Giant letters of the language on yellow; decoration only. */
@Composable
internal fun AlphabetHero(lesson: AlphabetLesson, modifier: Modifier = Modifier, count: Int = 4) {
    val glyphs = if (lesson.stations.size > 1) listOf("Я", "Б", "Ж", "Ф") else {
        // A pair of letters is too wide for the corners, so at most one, in the middle.
        val (single, pairs) = lesson.stations.single().map { it.upper.substringBefore(' ').trimEnd(',') }.distinct().partition { it.length == 1 }
        if (single.size > 2) single.take(4) else single + pairs.take(1)
    }
    BoxWithConstraints(modifier.clip(RoundedCornerShape(0.dp)).background(alphabetYellow).clearAndSetSemantics {}) {
        val spots = listOf(
            Triple(.00f, .08f, 1.05f) to (-9f to alphabetColors[0]),
            Triple(.70f, .02f, .62f) to (8f to alphabetColors[1]),
            Triple(.41f, .42f, .52f) to (-4f to alphabetNavy),
            Triple(.77f, .58f, .40f) to (5f to alphabetColors[2]),
        )
        glyphs.take(count).zip(spots).forEach { (glyph, spot) ->
            val (place, look) = spot
            AlphabetGlyph(
                glyph, maxHeight * place.third / if (glyph.length > 1) 1.5f else 1f,
                Modifier.align(AbsoluteAlignment.TopLeft)
                    .absoluteOffset(maxWidth * place.first + 8.dp, maxHeight * place.second).rotate(look.first),
                look.second,
            )
        }
    }
}

@Composable
private fun ColumnScope.AlphabetCardPage(
    card: AlphabetCard,
    index: Int,
    count: Int,
    color: Color,
    meaningLocale: String,
    motion: Boolean,
    audioFailed: Boolean,
    colors: InteractiveLessonColors,
    close: () -> Unit,
    play: (String) -> Unit,
    previous: (() -> Unit)?,
    next: () -> Unit,
) {
    val note = card.note(meaningLocale)
    AlphabetProgress(index, count, (index + 1f) / (count + 1), color, motion, colors, close)
    val entrance = remember(card) { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(entrance) { entrance.animateTo(1f, tween(500, easing = alphabetEasing)) }
    Column(
        Modifier.weight(1f).verticalScroll(remember(card) { androidx.compose.foundation.ScrollState(0) }).padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AlphabetPoster(card, color, entrance.value, Modifier.graphicsLayer {
            val scale = .95f + .05f * entrance.value
            scaleX = scale
            scaleY = scale
            translationY = 26.dp.toPx() * (1f - entrance.value)
        }) { play(card.audio) }
        AlphabetText(note.sound, colors.ink, 19, FontWeight.Bold, Modifier.fillMaxWidth())
        Row(
            Modifier.fillMaxWidth().alphabetTile(colors) { play(card.wordAudio) }.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.AutoMirrored.Filled.VolumeUp, stringResource(Res.string.alphabet_listen), tint = colors.speakerOrange)
            AlphabetText(note.meaning, colors.secondary, 15, modifier = Modifier.weight(1f))
            Text(highlightedWord(card, if (color == alphabetColors[0]) colors.blueInk else color, colors), color = colors.ink, style = glyphStyle().copy(fontSize = 25.sp))
        }
        if (card.isLetter) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AlphabetForm(stringResource(Res.string.alphabet_printed), card, alphabetGlyphFamily(), colors)
            AlphabetForm(stringResource(Res.string.alphabet_handwritten), card, handwritingFamily(), colors)
        }
        if (note.tip.isNotEmpty()) Box(Modifier.fillMaxWidth().background(colors.orangeTint, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) {
            AlphabetText(note.tip, colors.ink, 15, modifier = Modifier.fillMaxWidth())
        }
        AlphabetAudioError(audioFailed, colors)
        Spacer(Modifier.height(4.dp))
    }
    AlphabetFooter {
        AlphabetButton(stringResource(Res.string.alphabet_previous), colors, null, Modifier.width(96.dp), enabled = previous != null) { previous?.invoke() }
        AlphabetButton(stringResource(if (index < count - 1) Res.string.alphabet_next else Res.string.alphabet_to_game), colors, color, Modifier.weight(1f), onClick = next)
    }
}

/** On dark cards the station colours are too dim for text, so the coloured part is lightened there. */
@Composable
private fun highlightedWord(card: AlphabetCard, color: Color, colors: InteractiveLessonColors): AnnotatedString {
    val range = alphabetHighlight(card)
    val shade = if (colors.card == Color.White) color else lerp(color, Color.White, .55f)
    return buildAnnotatedString {
        card.word.forEachIndexed { index, char ->
            if (range != null && index in range) withStyle(SpanStyle(shade)) { append(char) } else append(char)
        }
    }
}

@OptIn(ExperimentalResourceApi::class)
@Composable
private fun AlphabetPoster(card: AlphabetCard, color: Color, entrance: Float, modifier: Modifier, play: () -> Unit) {
    val listen = stringResource(Res.string.alphabet_listen)
    val glyph = card.upper + card.lower
    Box(
        modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(30.dp))
            .drawBehind {
                drawRect(Brush.linearGradient(listOf(lerp(color, Color.White, .22f), color, lerp(color, Color.Black, .22f))))
                // A pool of light behind the picture, and two quiet rings that run off the card.
                val light = Offset(96.dp.toPx(), size.height - 92.dp.toPx())
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .55f), Color.Transparent), light, 130.dp.toPx()), 130.dp.toPx(), light)
                drawCircle(Color.White.copy(alpha = .10f), 104.dp.toPx(), light)
                drawCircle(Color.White.copy(alpha = .08f), 70.dp.toPx(), Offset(size.width, size.height * .62f), style = Stroke(18.dp.toPx()))
            }
            .clickable(role = Role.Button, onClick = play)
            .clearAndSetSemantics { contentDescription = "$listen: $glyph" },
    ) {
        val size = if (card.isLetter) 118.dp else when (card.upper.length) { in 0..2 -> 118.dp; in 3..4 -> 88.dp; else -> 52.dp }
        AlphabetGlyph(glyph, size, Modifier.align(AbsoluteAlignment.TopRight).padding(end = 22.dp, start = 22.dp, top = 12.dp))
        Image(
            painterResource(Res.allDrawableResources.getValue("alphabet_${card.picture}")), null,
            // The picture swings in after the card and grows to its place.
            Modifier.align(AbsoluteAlignment.BottomLeft).padding(16.dp).size(156.dp).graphicsLayer {
                val scale = .7f + .3f * entrance
                scaleX = scale
                scaleY = scale
                rotationZ = -14f * (1f - entrance)
            },
        )
        Row(
            Modifier.align(AbsoluteAlignment.BottomRight).padding(18.dp).background(Color.White, RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.AutoMirrored.Filled.VolumeUp, null, Modifier.size(22.dp), tint = alphabetNavy)
            AlphabetText(listen, alphabetNavy, 14, FontWeight.Bold)
        }
    }
}

@OptIn(ExperimentalResourceApi::class)
@Composable
private fun AlphabetPicture(card: AlphabetCard, size: Dp) =
    Image(painterResource(Res.allDrawableResources.getValue("alphabet_${card.picture}")), null, Modifier.size(size))

@Composable
private fun RowScope.AlphabetForm(label: String, card: AlphabetCard, family: FontFamily, colors: InteractiveLessonColors) {
    Column(
        Modifier.weight(1f).background(colors.card, RoundedCornerShape(16.dp)).border(2.dp, colors.border, RoundedCornerShape(16.dp)).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AlphabetText(label, colors.secondary, 13)
        Text("${card.upper} ${card.lower}", color = colors.ink, style = glyphStyle(family).copy(fontSize = 32.sp, lineHeight = 42.sp))
    }
}

@Composable
private fun ColumnScope.AlphabetQuizPage(
    round: AlphabetRound,
    index: Int,
    count: Int,
    picked: Int,
    color: Color,
    meaningLocale: String,
    audioFailed: Boolean,
    colors: InteractiveLessonColors,
    close: () -> Unit,
    play: () -> Unit,
    pick: (Int) -> Unit,
    next: () -> Unit,
) {
    val answer = round.answer
    val checked = picked >= 0
    AlphabetProgress(index, count, index.toFloat() / count, color, false, colors, close)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AlphabetText(
            stringResource(if (answer.isLetter) Res.string.alphabet_which_letter else Res.string.alphabet_which_word),
            colors.ink, 22, FontWeight.ExtraBold, Modifier.semantics { heading() },
        )
        Box(
            Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp).size(116.dp).clip(CircleShape).background(color)
                .clickable(role = Role.Button, onClick = play),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.AutoMirrored.Filled.VolumeUp, stringResource(Res.string.alphabet_listen), Modifier.size(54.dp), tint = Color.White) }
        round.options.indices.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { option ->
                    val card = round.options[option]
                    val right = checked && card == answer
                    val wrong = option == picked && card != answer
                    Box(
                        Modifier.weight(1f).heightIn(min = 100.dp).alphabetTile(
                            colors, enabled = !checked, shape = 24.dp,
                            background = if (right) colors.greenTint else if (wrong) colors.redTint else colors.card,
                            edge = if (right) colors.greenInk else if (wrong) lessonRed else colors.border,
                        ) { pick(option) }.padding(8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(card.quizAnswer, color = colors.ink, style = glyphStyle().copy(fontSize = if (card.isLetter) 52.sp else 22.sp, lineHeight = if (card.isLetter) 62.sp else 30.sp))
                    }
                }
            }
        }
        if (checked) {
            val right = round.options[picked] == answer
            val note = answer.note(meaningLocale)
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val ink = if (right) colors.greenInk else colors.orangeInk
                AlphabetText(stringResource(if (right) Res.string.alphabet_right else Res.string.alphabet_almost), ink, 18, FontWeight.ExtraBold)
                Text(if (answer.isLetter) answer.upper + answer.lower else answer.word, color = ink, style = glyphStyle().copy(fontSize = 22.sp))
                AlphabetText(if (answer.isLetter) note.sound else note.meaning, ink, 16, modifier = Modifier.weight(1f))
                AlphabetPicture(answer, 52.dp)
            }
        }
        AlphabetAudioError(audioFailed, colors)
        Spacer(Modifier.height(4.dp))
    }
    AlphabetFooter { AlphabetButton(stringResource(Res.string.alphabet_continue), colors, color, Modifier.weight(1f), enabled = checked, onClick = next) }
}

@Composable
private fun ColumnScope.AlphabetEnd(cards: List<AlphabetCard>, score: Int, color: Color, colors: InteractiveLessonColors, again: () -> Unit, done: () -> Unit) {
    Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val glyphs = cards.map { it.upper.substringBefore(' ').trimEnd(',') }.distinct().take(3).joinToString(" ")
        Box(Modifier.background(color, RoundedCornerShape(30.dp)).padding(horizontal = 28.dp, vertical = 18.dp)) {
            AlphabetGlyph(glyphs, if (glyphs.length > 5) 48.dp else 72.dp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { cards.take(4).forEach { AlphabetPicture(it, 60.dp) } }
        AlphabetText(stringResource(Res.string.alphabet_finished), colors.ink, 24, FontWeight.ExtraBold, Modifier.semantics { heading() })
        AlphabetText(stringResource(Res.string.alphabet_score, formatReaderNumber(score), formatReaderNumber(ALPHABET_ROUNDS)), colors.secondary, 17)
    }
    AlphabetFooter {
        AlphabetButton(stringResource(Res.string.alphabet_again), colors, null, Modifier.weight(1f), onClick = again)
        AlphabetButton(stringResource(Res.string.alphabet_continue), colors, color, Modifier.weight(1f), onClick = done)
    }
}

@Composable
private fun ColumnScope.AlphabetBoard(
    lesson: AlphabetLesson,
    colors: InteractiveLessonColors,
    audioFailed: Boolean,
    back: () -> Unit,
    play: (String) -> Unit,
    openCard: (Int, Int) -> Unit,
) {
    val taughtByLetter = lesson.stations.size > 1
    EditorialTopAppBar(stringResource(Res.string.alphabet_all_letters), back)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AlphabetText(stringResource(if (taughtByLetter) Res.string.alphabet_board_cards else Res.string.alphabet_board_names), colors.secondary, 15)
        AlphabetAudioError(audioFailed, colors)
        if (!taughtByLetter) {
            AlphabetGrid(lesson.letters, 5) { letter ->
                AlphabetKey(letter.letter, letter.name, alphabetNavy) { play(letter.audio) }
            }
        }
        lesson.stations.forEachIndexed { station, cards ->
            AlphabetText(stringResource(lesson.stationTitle(station).first), colors.ink, 16, FontWeight.Bold, Modifier.padding(top = 8.dp).semantics { heading() })
            AlphabetGrid(cards, if (taughtByLetter) 5 else 2) { card ->
                AlphabetKey(card.upper + card.lower, "", lesson.cardColor(station, cards.indexOf(card))) { openCard(station, cards.indexOf(card)) }
            }
        }
    }
}

/** Letters run left to right like the alphabet itself, also in a Persian interface. */
@Composable
private fun <T> AlphabetGrid(items: List<T>, columns: Int, cell: @Composable (T) -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            items.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    row.forEach { Box(Modifier.weight(1f).fillMaxHeight()) { cell(it) } }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun AlphabetKey(letter: String, name: String, color: Color, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxSize().clip(RoundedCornerShape(15.dp)).background(color).clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 60.dp).padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AlphabetGlyph(letter, if (letter.length > 2) 18.dp else 23.dp)
        if (name.isNotEmpty()) Text(name, color = Color.White, maxLines = 1, softWrap = false, style = contentStyle(name).copy(fontSize = 11.sp, lineHeight = 14.sp))
    }
}

@Composable
private fun ColumnScope.AlphabetGuide(taughtByLetter: Boolean, colors: InteractiveLessonColors, back: () -> Unit) {
    EditorialTopAppBar(stringResource(Res.string.alphabet_guide), back)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AlphabetText(stringResource(Res.string.alphabet_guide_heading), colors.ink, 24, FontWeight.ExtraBold, Modifier.semantics { heading() })
        AlphabetText(stringResource(if (taughtByLetter) Res.string.alphabet_guide_long else Res.string.alphabet_guide_short), colors.secondary, 15)
        val steps = listOfNotNull(
            Triple(Icons.AutoMirrored.Filled.VolumeUp, Res.string.alphabet_guide_listen, Res.string.alphabet_guide_listen_body),
            Triple(Icons.Default.Mic, Res.string.alphabet_guide_speak, Res.string.alphabet_guide_speak_body),
            if (taughtByLetter) Triple(Icons.Default.Edit, Res.string.alphabet_guide_write, Res.string.alphabet_guide_write_body)
            else Triple(Icons.Default.Visibility, Res.string.alphabet_guide_look, Res.string.alphabet_guide_look_body),
            if (taughtByLetter) Triple(Icons.Default.Event, Res.string.alphabet_guide_pace, Res.string.alphabet_guide_pace_body) else null,
            Triple(Icons.Default.Replay, Res.string.alphabet_guide_review, Res.string.alphabet_guide_review_body),
        )
        steps.forEachIndexed { index, (icon, title, body) ->
            Row(
                Modifier.fillMaxWidth().background(colors.card, RoundedCornerShape(20.dp)).border(2.dp, colors.border, RoundedCornerShape(20.dp)).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.size(54.dp).background(alphabetColors[index % alphabetColors.size], RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, Modifier.size(28.dp), tint = Color.White)
                }
                Column(Modifier.weight(1f)) {
                    AlphabetText(stringResource(title), colors.ink, 16, FontWeight.Bold)
                    AlphabetText(stringResource(body), colors.secondary, 15)
                }
            }
        }
    }
}

/**
 * The way in, on the Learn screen and at the start of the A1 lesson path. The big card is for a beginner who has not
 * put it away with [minimize]; everyone else gets one [small] row.
 */
@Composable
internal fun AlphabetEntryCard(language: String, finished: Map<String, Int>, small: Boolean, minimize: () -> Unit, open: () -> Unit) {
    val lesson by produceState<AlphabetLesson?>(null, language) { value = loadAlphabetLesson(language) }
    if (small || lesson?.isFinished(language, finished) == true) {
        EditorialCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
            EditorialListRow(stringResource(Res.string.alphabet_title), Icons.Default.SortByAlpha, open)
        }
        return
    }
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(alphabetYellow).clickable(role = Role.Button, onClick = open).heightIn(min = 112.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.matchParentSize(), contentAlignment = Alignment.CenterEnd) {
            lesson?.let { AlphabetHero(it, Modifier.width(120.dp).fillMaxHeight(), count = 1) }
        }
        Column(Modifier.padding(start = 16.dp, end = 128.dp, top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AlphabetText(stringResource(Res.string.alphabet_title), alphabetNavy, 18, FontWeight.ExtraBold)
            AlphabetText(stringResource(Res.string.alphabet_entry_body), alphabetNavy, 14)
        }
        IconButton(minimize, Modifier.align(Alignment.TopEnd)) {
            // A white spot keeps it apart from the big letter.
            Box(Modifier.size(32.dp).background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.CloseFullscreen, stringResource(Res.string.alphabet_minimize), Modifier.size(18.dp), tint = alphabetNavy)
            }
        }
    }
}

@Composable
private fun AlphabetProgress(index: Int, count: Int, fraction: Float, color: Color, motion: Boolean, colors: InteractiveLessonColors, close: () -> Unit) {
    val shown by animateFloatAsState(fraction, if (motion) tween(400) else snap())
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EditorialIconButton(close, Icons.Default.Close, stringResource(Res.string.close))
        Box(Modifier.weight(1f).height(12.dp).clip(CircleShape).background(colors.border)) {
            Box(Modifier.fillMaxWidth(shown).fillMaxHeight().background(color, CircleShape))
        }
        AlphabetText(stringResource(Res.string.alphabet_of, formatReaderNumber(index + 1), formatReaderNumber(count)), colors.secondary, 15)
    }
}

@Composable
private fun AlphabetAudioError(failed: Boolean, colors: InteractiveLessonColors) {
    if (failed) AlphabetText(stringResource(Res.string.alphabet_audio_error), colors.orangeInk, 14)
}

@Composable
private fun RowScope.AlphabetShortcut(icon: ImageVector, label: String, colors: InteractiveLessonColors, onClick: () -> Unit) {
    Row(
        Modifier.weight(1f).fillMaxHeight().alphabetTile(colors, onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, null, tint = colors.ink)
        AlphabetText(label, colors.ink, 15, FontWeight.Bold)
    }
}

@Composable
private fun AlphabetFooter(content: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 20.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp), content = content,
)

/** Filled with [color], or outlined when it is null. */
@Composable
private fun AlphabetButton(
    label: String,
    colors: InteractiveLessonColors,
    color: Color?,
    modifier: Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier.fillMaxHeight().heightIn(min = 56.dp).graphicsLayer { alpha = if (enabled) 1f else .4f }.clip(shape)
            .then(if (color == null) Modifier.background(colors.card).border(2.dp, colors.border, shape) else Modifier.background(color))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        AlphabetText(label, if (color == null) colors.ink else Color.White, if (color == null) 15 else 18, FontWeight.ExtraBold, align = TextAlign.Center)
    }
}

/** The raised tile of the approved design: a border that is thicker at the bottom. */
private fun Modifier.alphabetTile(
    colors: InteractiveLessonColors,
    enabled: Boolean = true,
    shape: Dp = 20.dp,
    background: Color = colors.card,
    edge: Color = colors.border,
    onClick: () -> Unit,
): Modifier {
    val outer = RoundedCornerShape(shape)
    return clip(outer).background(edge).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(start = 2.dp, end = 2.dp, top = 2.dp, bottom = 5.dp).background(background, RoundedCornerShape(shape - 2.dp))
}

@Composable
private fun glyphStyle(family: FontFamily = alphabetGlyphFamily()) =
    TextStyle(fontFamily = family, fontWeight = if (family == alphabetGlyphFamily()) FontWeight.ExtraBold else FontWeight.Normal, textDirection = TextDirection.Ltr, textAlign = TextAlign.Center)

/** Poster lettering: sized in dp, because it must fit its box at every system font size. */
@Composable
private fun AlphabetGlyph(text: String, size: Dp, modifier: Modifier = Modifier, color: Color = Color.White) {
    val fontSize = with(LocalDensity.current) { size.toSp() }
    Text(text, modifier, color = color, softWrap = false, maxLines = 1, style = glyphStyle().copy(fontSize = fontSize, lineHeight = fontSize * 1.15f))
}

@Composable
private fun AlphabetText(
    text: String,
    color: Color,
    size: Int,
    weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Start,
) = Text(text, modifier, color = color, style = MaterialTheme.typography.bodyLarge.merge(contentStyle(text)).copy(fontSize = size.sp, lineHeight = (size * 1.6f).sp, fontWeight = weight, textAlign = align))
