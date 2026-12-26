package com.ziaee.zabankhan.watch

import com.ziaee.zabankhan.ui.LocalVideoLevel
import com.ziaee.zabankhan.ui.CoversVideo
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.translate.TranslationOverrides
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.contentStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.ui.IconToggleButton
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

/** Plays real-speech clips of [query] from YouTube inside the app, with previous / replay / next. */
@Composable
fun PronunciationClipsDialog(vm: AppViewModel, settings: AppSettings, lang: LanguageSpec, query: String, openVideo: (String, Long) -> Unit, onDismiss: () -> Unit) {
    val repository = vm.container.videoPronunciation
    val meaningLang = Languages.byCode(settings.meaningLang)?.takeIf { it in listOf(Languages.PERSIAN, Languages.ENGLISH) } ?: Languages.PERSIAN
    val translationRepository = vm.container.translations(settings)
    val translations = remember(lang.code, meaningLang.code, translationRepository) {
        WatchTranslations(TranslationOverrides(vm.container.cache), lang.code, meaningLang.code,
            translateWithSource = { translationRepository.translateTextWithSource(it, lang.code, meaningLang.code) }) { text -> translationRepository.translateText(text, lang.code, meaningLang.code) }
    }
    val translationOn = settings.watchTranslationEnabled
    var hits by remember(lang.code, query) { mutableStateOf<List<PronunciationHit>?>(null) }
    var failed by remember(lang.code, query) { mutableStateOf(false) }
    LaunchedEffect(lang.code, query) {
        try { hits = repository.search(lang, query) } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true }
    }
    CoversVideo()
    val level = LocalVideoLevel.current + 1
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) { CompositionLocalProvider(LocalVideoLevel provides level) {
        // Top-aligned and nearly edge to edge, so the video gets as much width as possible.
        Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Surface(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), shape = RoundedCornerShape(16.dp), tonalElevation = 6.dp) {
            Column(Modifier.padding(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(query, style = MaterialTheme.typography.titleMedium.merge(contentStyle(query)), modifier = Modifier.weight(1f))
                    IconToggleButton(checked = translationOn, onCheckedChange = { on -> vm.action { vm.container.settings.setWatchTranslationEnabled(on) } }) {
                        Icon(Icons.Default.Translate, stringResource(Res.string.watch_toolbar_translate),
                            tint = if (translationOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, stringResource(Res.string.accessibility_close)) }
                }
                val loaded = hits
                when {
                    failed -> Text(stringResource(Res.string.pronunciation_error))
                    loaded == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                    loaded.isEmpty() -> Text(stringResource(Res.string.pronunciation_none))
                    else -> ClipPlayer(vm, lang, loaded, query, translations, translationOn, meaningLang == Languages.PERSIAN, openVideo)
                }
            }
        }
        }
    } }
}

@Composable
private fun ClipPlayer(vm: AppViewModel, lang: LanguageSpec, hits: List<PronunciationHit>, query: String, translations: WatchTranslations, translationOn: Boolean, meaningIsPersian: Boolean, openVideo: (String, Long) -> Unit) {
    var index by remember(hits) { mutableIntStateOf(0) }
    var replay by remember(hits) { mutableIntStateOf(0) }
    val hit = hits[index]
    var controller by remember { mutableStateOf<VideoController?>(null) }
    // A new player per video; the next clip of the same video only seeks.
    key(hit.videoId) {
        YoutubePlayer(hit.videoId, onController = { controller = it }, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f), interactive = false)
        controller?.let { c ->
            val error = (c as? VideoStatus)?.error?.collectAsState()?.value
            LaunchedEffect(error) { if (error != null && index < hits.lastIndex) index++ }
            LaunchedEffect(c, hit, replay) {
                c.seekTo((hit.startMs - LEAD_IN_MS).coerceAtLeast(0))
                c.play()
                c.positionMs.first { it >= hit.endMs }
                c.pause()
            }
        }
    }
    // Controls sit right under the video at a fixed place; only the subtitle box below changes.
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(hit.channel, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
        IconButton(onClick = { index-- }, enabled = index > 0) { Icon(Icons.Default.SkipPrevious, stringResource(Res.string.pronunciation_previous)) }
        val playing = controller?.isPlaying?.collectAsState()?.value == true
        IconButton(onClick = { controller?.let { if (playing) it.pause() else it.play() } }, enabled = controller != null) {
            Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, stringResource(if (playing) Res.string.watch_pause else Res.string.watch_play))
        }
        IconButton(onClick = { replay++ }) { Icon(Icons.Default.Replay, stringResource(Res.string.pronunciation_replay)) }
        // The isolate keeps "1 / 20" in reading order inside a right-to-left screen.
        Text("\u2066${index + 1} / ${hits.size}\u2069", style = MaterialTheme.typography.labelLarge)
        IconButton(onClick = { index++ }, enabled = index < hits.lastIndex) { Icon(Icons.Default.SkipNext, stringResource(Res.string.pronunciation_next)) }
        IconButton(onClick = { openVideo(hit.videoId, (hit.startMs - LEAD_IN_MS).coerceAtLeast(0)) }) { Icon(Icons.Default.OpenInFull, stringResource(Res.string.pronunciation_watch_full)) }
    }
    val captions by produceState<VideoCaptions?>(null, hit.videoId) {
        value = try { CaptionCache(vm.container.cache).load(hit.videoId, lang, YoutubeCaptionFetcher(vm.container.http)) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
    }
    val position by (controller?.positionMs ?: remember { MutableStateFlow(0L) }).collectAsState()
    var shown by remember(hit) { mutableStateOf(hit.text) }
    val cues = captions?.cues.orEmpty()
    val cueIndex = findCueIndex(cues, position)
    // The clip's own sentence stays while it plays and after it stops; the player always stops slightly late.
    val inClip = position in hit.startMs..hit.endMs + STOP_DELAY_MS
    LaunchedEffect(hit, cueIndex, cues, inClip) { if (inClip) shown = hit.text else cues.getOrNull(cueIndex)?.let { shown = it.text } }
    LaunchedEffect(shown, translationOn) { if (translationOn) translations.load(shown) }
    val subtitle = buildAnnotatedString {
        append(shown)
        pronunciationMatch(shown, query, lang.distinctAccents)?.words?.forEach { addStyle(SpanStyle(fontWeight = FontWeight.Bold, background = MaterialTheme.colorScheme.primaryContainer), it.first, it.last + 1) }
    }
    // Fixed height so a longer or shorter line never moves the controls.
    Column(Modifier.fillMaxWidth().height(SUBTITLE_BOX_HEIGHT).verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        Text(subtitle, style = MaterialTheme.typography.titleMedium.merge(contentStyle(shown)), textAlign = TextAlign.Left, modifier = Modifier.fillMaxWidth())
        if (translationOn) translations.states[shown]?.text?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium.merge(contentStyle(it)), color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = if (meaningIsPersian) TextAlign.Right else TextAlign.Left, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        }
    }
}

private val SUBTITLE_BOX_HEIGHT = 170.dp

/** Playback starts a little before the cue so the first word is not cut off by caption timing drift. */
private const val LEAD_IN_MS = 1000L
private const val STOP_DELAY_MS = 600L
