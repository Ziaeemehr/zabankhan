package com.ziaee.zabankhan.watch

import androidx.compose.ui.window.Dialog
import com.ziaee.zabankhan.learning.DictationScreen
import com.ziaee.zabankhan.learning.DictationSentence
import com.ziaee.zabankhan.learning.interactiveLessonColors
import com.ziaee.zabankhan.ui.keyboardDialogProperties
import com.ziaee.zabankhan.ui.TranslationSourceIcon
import com.ziaee.zabankhan.translate.ExampleTranslation

import androidx.compose.animation.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.data.*
import com.ziaee.zabankhan.lang.*
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.srs.*
import com.ziaee.zabankhan.ui.*
import com.ziaee.zabankhan.speech.*
import com.ziaee.zabankhan.ui.reader.*
import com.ziaee.zabankhan.ui.theme.DarkColors
import com.ziaee.zabankhan.translate.TranslationOverrides
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import okio.FileSystem
import okio.Path.Companion.toPath
import org.jetbrains.compose.resources.stringResource
import kotlin.time.TimeSource
import com.ziaee.zabankhan.ui.FilledIconButton
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable fun WatchScreen(vm: AppViewModel, settings: AppSettings, videoId: String, path: String, subs: String, shadowMode: Boolean = false, startMs: Long = 0L, onFullscreenChanged: (Boolean) -> Unit = {}, openDictation: (subs: String) -> Unit = {}, back: () -> Unit) {
    val lang = Languages.learnable.firstOrNull { it.code == settings.learningLang } ?: return
    val identity = path.ifBlank { videoId }
    var dictationSentence by remember(identity) { mutableStateOf<DictationSentence?>(null) }
    var videoFullscreen by rememberSaveable(identity) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val clock = remember { TimeSource.Monotonic.markNow() }
    fun now() = clock.elapsedNow().inWholeMilliseconds
    var subtitlePath by remember(identity) { mutableStateOf(subs) }
    var controller by remember(identity) { mutableStateOf<VideoController?>(null) }
    var originalCaptions by remember(identity, lang) { mutableStateOf<VideoCaptions?>(null) }
    var correction by remember(identity, lang, subtitlePath) { mutableStateOf<CaptionCorrection?>(null) }
    var confirmCorrection by remember(identity, lang, subtitlePath) { mutableStateOf(false) }
    var showCorrectionReport by remember(identity, lang, subtitlePath) { mutableStateOf(false) }
    var correctionWorking by remember(identity, lang, subtitlePath) { mutableStateOf(false) }
    val correctionCache = remember(vm) { CaptionCorrectionCache(vm.container.cache) }
    val captions = remember(originalCaptions, correction) {
        originalCaptions?.let { original ->
            correction?.takeIf { it.enabled }?.applyTo(original) ?: original
        }
    }
    val transcriptIdentity = if (correction?.enabled == true) "$identity:corrected" else identity
    var document by remember(transcriptIdentity, lang) { mutableStateOf<TextDocument?>(null) }
    var loading by remember(identity) { mutableStateOf(true) }
    var failed by remember(identity) { mutableStateOf(false) }
    var attempt by remember(identity) { mutableIntStateOf(0) }
    var shadowIndex by remember(identity) { mutableStateOf<Int?>(null) }
    var practiced by remember(identity, lang) { mutableStateOf(false) }
    var practicePosition by remember(identity, lang) { mutableLongStateOf(0L) }
    var autoPauseShadow by remember(identity) { mutableStateOf(true) }
    var shadowCueEntered by remember(identity, shadowIndex) { mutableStateOf(false) }
    var previousShadowPosition by remember(identity, shadowIndex) { mutableLongStateOf(0L) }
    var previousShadowSampleAt by remember(identity, shadowIndex) { mutableLongStateOf(now()) }
    var restoredPosition by remember(controller, identity, lang) { mutableStateOf(false) }
    var openedShadow by remember(identity, lang) { mutableStateOf(false) }
    var selection by remember(identity) { mutableStateOf<ReaderSelection?>(null) }
    var idiomMatcher by remember(lang) { mutableStateOf(IdiomMatcher(InMemoryIdiomLexicon(emptyList()), lang)) }
    val words by remember(lang) { vm.container.vocab.observeAll(lang.code) }.collectAsState(emptyList())
    val savedVideos by remember(lang) { vm.container.database.savedVideos().observeFavorites(lang.code) }.collectAsState(emptyList())
    val savedVideoRepository = remember(vm) { SavedVideoRepository(vm.container.database) }
    val favoriteKey = remember(lang, videoId, path) {
        if (videoId.isNotBlank() || path.isNotBlank()) savedVideoStableKey(lang.code, videoId, path) else ""
    }
    val isFavorite = savedVideos.any { it.stableKey == favoriteKey }
    var playlistDialog by remember(identity) { mutableStateOf(false) }
    val playlistRepository = remember(vm) { VideoPlaylistRepository(vm.container.database) }
    if (playlistDialog && favoriteKey.isNotBlank()) VideoPlaylistMembershipDialog(playlistRepository, lang.code, favoriteKey) { playlistDialog = false }
    val highlighter = remember(words, lang) { VocabHighlighter(words.map { SavedVocab(it.word, it.srsState().status()) }, lang) }
    val history = remember { WatchHistory(vm.container.cache) }
    val cueList = captions?.cues.orEmpty()
    val list = rememberLazyListState()
    val wideDesktop = isWideDesktop()
    val desktop = LocalDesktopLayout.current
    val desktopFullscreen = desktop && videoFullscreen
    // Around the video there is room for the full transcript and the dictionary, each where the learner wants it.
    val panels = !shadowMode && (desktopFullscreen || wideDesktop)
    val transcriptShown = panels && wideDesktop && settings.watchTranscriptBeside
    val transcriptBelow = transcriptShown && settings.watchTranscriptPlace == WatchPlace.BELOW
    val captionBelow = panels && !transcriptBelow
    var captionArea by remember { mutableStateOf(IntSize.Zero) }
    val listViewport by remember { derivedStateOf { list.layoutInfo.viewportSize } }
    val viewportSize = if (captionBelow) captionArea else listViewport
    val viewport = viewportSize.height
    val density = LocalDensity.current
    val padding = with(density) { transcriptEdgePadding(listViewport.height, 8.dp.roundToPx()).toDp() }
    val sizes = remember { listOf(85, 100, 115, 130, 150, 175) }
    val percent = settings.watchSubtitleSizePercent
    val scale = percent / 100f * if (captionBelow) 1.3f else 1f
    val subtitleStyle = MaterialTheme.typography.bodyLarge.let { it.copy(fontSize = it.fontSize * scale, lineHeight = it.lineHeight * scale, textDirection = TextDirection.Content) }
    val translationStyle = MaterialTheme.typography.bodyMedium.let { it.copy(fontSize = it.fontSize * scale, lineHeight = it.lineHeight * scale) }
    // The list beside the enlarged caption keeps the normal text size.
    val listScale = if (captionBelow) 1 / 1.3f else 1f
    fun TextStyle.forList() = copy(fontSize = fontSize * listScale, lineHeight = lineHeight * listScale)
    val textMeasurer = rememberTextMeasurer()
    val subtitleWidth = with(density) { (viewportSize.width - (if (desktop && !captionBelow) 56.dp else 24.dp).roundToPx()).coerceAtLeast(0) }
    // Leaves room for the card padding, its divider and the faded list edges.
    val usableCaptionHeight = (viewport - with(density) { (if (captionBelow) 24.dp else 100.dp).roundToPx() }).coerceAtLeast(0)
    val translationWidth = (subtitleWidth - with(density) { 24.dp.roundToPx() }).coerceAtLeast(0)
    val translationOn = settings.watchTranslationEnabled
    val activeTranslationStyle = translationStyle.copy(fontWeight = FontWeight.Medium)
    val shadowUnits = remember(cueList, lang) { mergePlaybackSentences(cueList, lang) }
    val shadowSentences = shadowUnits.units
    val merged = remember(cueList, lang, shadowMode, shadowUnits, subtitleWidth, usableCaptionHeight, translationOn, subtitleStyle, activeTranslationStyle, textMeasurer) {
        if (shadowMode) shadowUnits
        else mergePlaybackSentences(cueList, lang) { text ->
            if (subtitleWidth == 0) text.length <= 140
            else {
                val source = textMeasurer.measure(text, style = subtitleStyle.copy(fontWeight = FontWeight.Bold),
                    maxLines = if (translationOn) 3 else 6, constraints = Constraints(maxWidth = subtitleWidth), skipCache = true)
                // The translation is not known yet: reserve the source's own length plus one line.
                val translationHeight = if (!translationOn || source.hasVisualOverflow) 0 else textMeasurer.measure(text,
                    style = activeTranslationStyle, constraints = Constraints(maxWidth = translationWidth), skipCache = true)
                    .let { it.size.height + it.size.height / it.lineCount }
                !source.hasVisualOverflow && source.size.height + translationHeight <= usableCaptionHeight
            }
        }
    }
    val sentences = merged.units
    val offsets = remember(sentences) { transcriptOffsets(sentences) }
    val dictionaryDocument = remember(document, sentences) {
        val body = transcriptBody(sentences)
        document?.let { if (it.body == body) it else it.copy(id = -1, body = body) }
    }
    val position by (controller?.positionMs ?: remember { kotlinx.coroutines.flow.MutableStateFlow(0L) }).collectAsState()
    val duration by (controller?.durationMs ?: remember { kotlinx.coroutines.flow.MutableStateFlow(0L) }).collectAsState()
    val playing by (controller?.isPlaying ?: remember { kotlinx.coroutines.flow.MutableStateFlow(false) }).collectAsState()
    val latestPlaying by rememberUpdatedState(playing)
    com.ziaee.zabankhan.statistics.TrackActivity(vm.container, identity, lang.code, com.ziaee.zabankhan.statistics.ActivityKind.WATCHING, playing)
    val playerError by ((controller as? VideoStatus)?.error ?: remember { kotlinx.coroutines.flow.MutableStateFlow<String?>(null) }).collectAsState()
    val unavailable = playerError in setOf("100", "101", "150")
    val latestUnavailable by rememberUpdatedState(unavailable)
    var rate by remember(identity) { mutableFloatStateOf(1f) }
    var freeze by remember(identity) { mutableStateOf(PlaybackFreeze()) }
    var gestureActive by remember(identity) { mutableStateOf(false) }
    var playingBeforeTouch by remember(identity) { mutableStateOf(false) }
    var resumeAfterDictionary by remember(identity) { mutableStateOf(false) }
    var following by remember(identity) { mutableStateOf(true) }
    var lastTouch by remember(identity) { mutableLongStateOf(-1L) }
    // Resting the mouse on the subtitle holds the video at the end of that sentence until the mouse leaves.
    val subtitleHover = remember(identity) { MutableInteractionSource() }
    val subtitleHovered by subtitleHover.collectIsHoveredAsState()
    var hoverPaused by remember(identity) { mutableStateOf(false) }
    var heldSentence by remember(identity) { mutableIntStateOf(-1) }
    var lastSeekAt by remember(identity) { mutableLongStateOf(-HOVER_SEEK_SETTLE_MS) }
    val shownTime = freeze.cueTimeMs ?: position
    val active = findCueIndex(cueList, shownTime).takeIf { it >= 0 } ?: cueList.indexOfLast { it.endMs <= shownTime }
    val sentenceIndex = merged.unitIndex(active)
    val shadowSentenceIndex = shadowUnits.unitIndex(active)
    val activeRange = merged.cueTextRanges.getOrNull(active)
    val spokenRange = activeRange?.let { range ->
        val cue = cueList[active]
        val text = sentences.getOrNull(sentenceIndex)?.text?.substring(range) ?: return@let range
        val clause = clauseRangeAt(text, (shownTime - cue.startMs).toFloat() / (cue.endMs - cue.startMs).coerceAtLeast(1))
        (range.first + clause.first)..(range.first + clause.last)
    }
    val highlightedRange = activeRange?.let { range ->
        val cue = cueList[active]
        val sentence = sentences.getOrNull(sentenceIndex)
        if (cue.timedWords.isEmpty()) spokenRange
        else if (sentence?.text?.substring(range) != cue.text) range
        else cue.wordRangeAt(shownTime)?.let { (range.first + it.first)..(range.first + it.last) } ?: range
    }
    val heights = remember(sentences) { mutableStateMapOf<Int, Int>() }
    val captionLayouts = remember(sentences) { mutableStateMapOf<Int, TextLayoutResult>() }
    val listLayouts = remember(sentences) { mutableStateMapOf<Int, TextLayoutResult>() }
    val meaningLang = Languages.byCode(settings.meaningLang)?.takeIf { it in listOf(Languages.PERSIAN, Languages.ENGLISH) } ?: Languages.PERSIAN
    val repository = vm.container.translations(settings)
    val translations = remember(identity, lang.code, meaningLang.code, repository, settings.cloudTranslationEnabled) {
        WatchTranslations(TranslationOverrides(vm.container.cache), lang.code, meaningLang.code, translateWithSource = { repository.translateTextWithSource(it, lang.code, meaningLang.code) }) { text -> repository.translateText(text, lang.code, meaningLang.code) }
    }
    if (!shadowMode && subtitleWidth > 0 && settings.watchTranslationEnabled) {
        val windowStart = sentenceIndex.coerceAtLeast(0)
        val windowEnd = (windowStart + 5).coerceAtMost(sentences.size)
        val texts = sentences.subList(windowStart, windowEnd).map { it.text }.distinct()
        for (text in texts) {
            // Keep in-flight translations when the playback window moves forward.
            key(text) {
                LaunchedEffect(translations) { translations.load(text) }
            }
        }
    }
    var editingTranslation by remember(identity) { mutableStateOf<String?>(null) }
    var exportOpen by remember(identity) { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val addedMessage = stringResource(Res.string.watch_added)
    val subtitlePicker = rememberMediaPicker(MediaFileKind.SUBTITLES) { it?.let { subtitlePath = it } }
    val correctionError = stringResource(Res.string.watch_correct_failed)
    fun updateCorrection(generate: Boolean) {
        val original = originalCaptions?.takeIf { it.autoGenerated == true && subtitlePath.isBlank() } ?: return
        val current = correction
        if (correctionWorking || (generate && !repository.canCorrectCaptions)) return
        correctionWorking = true
        scope.launch {
            try {
                val updated = if (generate) {
                    correctCaptions(original, lang) { lines, before, after ->
                        repository.correctCaptionLines(lines, before, after, lang.code)
                    }
                } else current?.copy(enabled = !current.enabled) ?: return@launch
                correctionCache.write(videoId, lang, original, updated)
                if (originalCaptions == original) {
                    correction = updated
                    shadowIndex = null
                    following = true
                    if (generate) showCorrectionReport = true
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                snackbar.showSnackbar(correctionError)
            } finally {
                correctionWorking = false
            }
        }
    }
    if (confirmCorrection || showCorrectionReport) CoversVideo()
    if (confirmCorrection) AlertDialog(
        onDismissRequest = { confirmCorrection = false },
        title = { Text(stringResource(Res.string.watch_correct_captions)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Default.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(stringResource(Res.string.watch_correct_confirm), Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Text(stringResource(Res.string.watch_correct_confirm_preserve), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = {
            Button(onClick = { confirmCorrection = false; updateCorrection(generate = true) }) {
                Text(stringResource(Res.string.watch_correct_start))
            }
        },
        dismissButton = { TextButton(onClick = { confirmCorrection = false }) { Text(stringResource(Res.string.cancel)) } },
    )
    if (showCorrectionReport) {
        val original = originalCaptions
        val updated = correction
        if (original != null && updated != null) {
            val changed = remember(original, updated) { updated.changedCount(original) }
            AlertDialog(
                onDismissRequest = { showCorrectionReport = false },
                title = { Text(stringResource(Res.string.watch_correct_report)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(Res.string.watch_correct_report_changed, changed))
                        Text(stringResource(Res.string.watch_correct_report_unchanged, updated.lines.size - changed))
                        Text(stringResource(Res.string.watch_correct_report_saved))
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showCorrectionReport = false }) { Text(stringResource(Res.string.close)) }
                },
            )
        }
    }
    LaunchedEffect(controller, rate) { controller?.setRate(rate) }
    SectionTour(TourSection.VIDEO, ready = !shadowMode && !loading && controller != null && sentences.isNotEmpty() && selection == null && shadowIndex == null && !videoFullscreen && !unavailable)
    // The player may start on its own after the balloons have opened.
    val touring = LocalTour.current?.active == true
    LaunchedEffect(touring, playing) { if (touring && playing) controller?.pause() }
    LaunchedEffect(identity, lang, subtitlePath, attempt) {
        loading = true; failed = false
        try {
            val result = if (path.isNotBlank() || subtitlePath.isNotBlank()) withContext(Dispatchers.IO) {
                val title = runCatching { FileSystem.SYSTEM.read((path + ".title").toPath()) { readUtf8() } }.getOrDefault(path.toPath().name)
                VideoCaptions(captions?.title ?: title.ifBlank { videoId }, if (subtitlePath.isBlank()) emptyList() else parseSubtitleFile(subtitlePath, FileSystem.SYSTEM.read(subtitlePath.toPath()) { readUtf8() }, lang))
            } else CaptionCache(vm.container.cache).load(videoId, lang, YoutubeCaptionFetcher(vm.container.http))
            if (path.isBlank() && subtitlePath.isNotBlank() && result.cues.isNotEmpty()) CaptionCache(vm.container.cache).write(videoId, lang, result, "file")
            correction = if (result.autoGenerated == true) {
                try { correctionCache.read(videoId, lang, result) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { null }
            } else null
            originalCaptions = result
            if (result.cues.isEmpty() && subtitlePath.isNotBlank()) failed = true
        } catch (e: CancellationException) { throw e } catch (_: Exception) { failed = true }
        finally { loading = false }
    }
    LaunchedEffect(lang) {
        val pack = com.ziaee.zabankhan.datapack.LanguageDataPacks.load(lang.code)
        idiomMatcher = if (pack == null) IdiomMatcher(InMemoryIdiomLexicon(emptyList()), lang)
            else IdiomMatcher(pack.idioms, lang, pack.lemmas)
    }
    LaunchedEffect(transcriptIdentity, captions, lang) {
        val value = captions ?: return@LaunchedEffect
        document = loadTranscriptDocument(vm.container.texts, transcriptIdentity, lang, value.title,
            if (path.isBlank()) "https://www.youtube.com/watch?v=$videoId" else null, sentences)
    }
    LaunchedEffect(controller, identity, lang, shadowMode, captions, sentences) {
        val player = controller ?: return@LaunchedEffect
        if (captions == null) return@LaunchedEffect
        val saved = if (shadowMode) history.readShadow(lang)?.takeIf {
            (it.videoId.isNotBlank() || !it.path.isNullOrBlank()) && savedVideoStableKey(lang.code, it.videoId, it.path.orEmpty()) == favoriteKey
        } else history.read(lang).firstOrNull { (it.path ?: it.videoId) == identity }
        if (!restoredPosition) { if (startMs > 0) player.seekTo(startMs) else saved?.let { player.seekTo(it.positionMs) }; restoredPosition = true }
        if (shadowMode && !openedShadow && sentences.isNotEmpty()) {
            player.pause()
            shadowIndex = merged.unitIndex(findCueIndex(cueList, saved?.positionMs ?: 0L).coerceAtLeast(0)).coerceAtLeast(0)
            openedShadow = true
        }
        while (true) {
            if (!latestUnavailable) captions?.let { c ->
                val entry = RecentVideo(videoId, c.title, c.channel, player.positionMs.value, path.takeIf { it.isNotBlank() }, subtitlePath.takeIf { it.isNotBlank() })
                history.record(lang, entry)
                if (practiced) history.recordShadow(lang, entry.copy(positionMs = practicePosition))
            }
            delay(5_000)
        }
    }
    LaunchedEffect(unavailable, identity, lang) {
        if (unavailable) history.removeUnplayable(lang, RecentVideo(videoId, "", "", 0L, path.takeIf { it.isNotBlank() }))
    }
    val latestCaptions by rememberUpdatedState(captions)
    val latestSubtitles by rememberUpdatedState(subtitlePath)
    val latestPracticed by rememberUpdatedState(practiced)
    val latestPracticePosition by rememberUpdatedState(practicePosition)
    LaunchedEffect(shadowIndex, position, playing, autoPauseShadow, shadowSentences) {
        val cue = shadowIndex?.let(shadowSentences::getOrNull) ?: return@LaunchedEffect
        practiced = true
        practicePosition = cue.startMs
        val sampleAt = now()
        if (!continuousShadowPlayback(previousShadowPosition, position, sampleAt - previousShadowSampleAt, rate)) shadowCueEntered = false
        previousShadowPosition = position
        previousShadowSampleAt = sampleAt
        if (position in cue.startMs until cue.endMs) shadowCueEntered = true
        if (shouldPauseShadowCue(autoPauseShadow, playing, shadowCueEntered, position, cue.endMs)) {
            shadowCueEntered = false
            controller?.pause()
        }
    }
    DisposableEffect(controller, identity, lang) {
        val player = controller
        onDispose {
            player?.pause()
            createTts().stop()
            val c = latestCaptions; val currentSubs = latestSubtitles
            if (player != null && c != null && !latestUnavailable) vm.action {
                val entry = RecentVideo(videoId, c.title, c.channel, player.positionMs.value, path.takeIf { it.isNotBlank() }, currentSubs.takeIf { it.isNotBlank() })
                history.record(lang, entry)
                if (latestPracticed) history.recordShadow(lang, entry.copy(positionMs = latestPracticePosition))
            }
        }
    }
    var previousTime by remember(identity) { mutableLongStateOf(position) }
    LaunchedEffect(position) {
        freeze = freeze.onTime(previousTime, position, if (playing) 1 else 2, shadowIndex != null, now())
        previousTime = position
    }
    LaunchedEffect(playing) {
        if (playing) {
            if (freeze.guardsPlaying(gestureActive, now())) controller?.pause()
            else { freeze = freeze.resume(); following = true; hoverPaused = false }
        }
    }
    LaunchedEffect(subtitleHovered, position, playing, sentenceIndex, shadowIndex) {
        if (!subtitleHovered || !playing || shadowMode || shadowIndex != null || sentenceIndex == heldSentence) return@LaunchedEffect
        // Right after a seek the player may still report the old position.
        if (now() - lastSeekAt < HOVER_SEEK_SETTLE_MS || position < (hoverStopMs(sentences, sentenceIndex, rate) ?: return@LaunchedEffect)) return@LaunchedEffect
        heldSentence = sentenceIndex
        hoverPaused = true
        freeze = PlaybackFreeze(position, now())
        controller?.pause()
    }
    LaunchedEffect(subtitleHovered) {
        if (subtitleHovered) return@LaunchedEffect
        heldSentence = -1
        if (hoverPaused) { hoverPaused = false; freeze = freeze.resume(); following = true; controller?.play() }
    }
    LaunchedEffect(list) { list.interactionSource.interactions.collect { if (it is DragInteraction.Start) following = false } }
    LaunchedEffect(lastTouch, gestureActive) {
        if (lastTouch >= 0 && !gestureActive) { delay(4_000); following = true }
    }
    fun activeLinesIn(layouts: Map<Int, TextLayoutResult>): Pair<Int, Int>? {
        val layout = layouts[sentenceIndex] ?: return null
        val range = highlightedRange ?: return null
        val lastOffset = layout.layoutInput.text.lastIndex
        if (lastOffset < 0) return null
        val first = layout.getLineForOffset(range.first.coerceIn(0, lastOffset))
        val last = layout.getLineForOffset(range.last.coerceIn(0, lastOffset))
        return layout.getLineTop(first).toInt() to layout.getLineBottom(last).toInt()
    }
    val activeLines = activeLinesIn(listLayouts)
    val listShown = !panels || transcriptShown
    // The dictionary can take half of the transcript's place; the sentence of the looked-up word stays in view.
    val lookupIndex = selection?.takeIf { transcriptShown }?.let { lookup -> offsets.indexOfFirst { it == lookup.range.first } } ?: -1
    val listIndex = if (lookupIndex >= 0) lookupIndex else sentenceIndex
    LaunchedEffect(listShown, listIndex, activeLines, following, gestureActive, listViewport.height, heights[listIndex], percent,
        settings.watchTranslationEnabled, translations.states[sentences.getOrNull(listIndex)?.text], selection) {
        if (listShown && following && !gestureActive && (selection == null || transcriptShown) && listIndex in sentences.indices && listViewport.height > 0) {
            withFrameNanos { }
            if (list.layoutInfo.visibleItemsInfo.none { it.index == listIndex }) list.animateScrollToItem(listIndex)
            val info = snapshotFlow { list.layoutInfo }.first { layout -> layout.visibleItemsInfo.any { it.index == listIndex } }
            val item = info.visibleItemsInfo.first { it.index == listIndex }
            val offset = if (item.size > info.viewportSize.height && activeLines != null && listIndex == sentenceIndex) {
                val topPadding = with(density) { 10.dp.roundToPx() }
                info.beforeContentPadding + transcriptActiveOffset(
                    topPadding + activeLines.first, topPadding + activeLines.second,
                    info.viewportSize.height, item.size)
            } else transcriptCenterOffset(info.viewportSize.height, item.size, info.beforeContentPadding)
            list.animateScrollToItem(listIndex, offset)
        }
    }
    /** Practice moves along when the playback buttons, which stay visible on a computer, move the video. */
    fun followShadow(ms: Long) {
        if (shadowIndex == null || shadowMode) return
        shadowUnits.unitIndex(findCueIndex(cueList, ms)).takeIf { it >= 0 }?.let { shadowIndex = it }
    }
    fun seekToLine(index: Int, startPlayback: Boolean = false) {
        val sentence = sentences.getOrNull(index) ?: return
        freeze = freeze.resume(); gestureActive = false; following = true; lastTouch = -1
        shadowCueEntered = false
        heldSentence = -1; lastSeekAt = now()
        followShadow(sentence.startMs)
        controller?.seekTo(sentence.startMs)
        if (startPlayback) controller?.play()
    }
    fun seekToTime(ms: Long) {
        freeze = freeze.resume(); gestureActive = false; following = true; lastTouch = -1
        shadowCueEntered = false
        heldSentence = -1; lastSeekAt = now()
        followShadow(ms)
        controller?.seekTo(ms.coerceAtLeast(0))
    }
    fun skip(delta: Long) = seekToTime(position + delta)
    fun closeDictionary() {
        selection = null; following = true; lastTouch = -1
        if (resumeAfterDictionary && shadowIndex == null) { freeze = freeze.resume(); gestureActive = false; controller?.play() }
        resumeAfterDictionary = false
    }
    if (desktopFullscreen) {
        val reportFullscreen by rememberUpdatedState(onFullscreenChanged)
        DisposableEffect(Unit) {
            reportFullscreen(true)
            onDispose { reportFullscreen(false) }
        }
    }
    fun togglePlayback() {
        if (desktop && selection != null) resumeAfterDictionary = false
        if (playing) controller?.pause()
        else { freeze = freeze.resume(); gestureActive = false; following = true; controller?.play() }
    }
    fun toggleTranscript() { scope.launch { vm.container.settings.setWatchTranscriptBeside(!settings.watchTranscriptBeside) } }
    DesktopShortcuts { event ->
        if (event.commandPressed || event.isAltPressed) return@DesktopShortcuts false
        when (event.key) {
            Key.Spacebar -> togglePlayback()
            Key.DirectionLeft -> skip(-5_000)
            Key.DirectionRight -> skip(5_000)
            Key.T -> if (wideDesktop && !shadowMode) toggleTranscript()
            Key.F -> if (identity.isNotBlank()) videoFullscreen = !videoFullscreen
            Key.Escape -> when {
                selection != null -> closeDictionary()
                videoFullscreen -> videoFullscreen = false
                shadowIndex != null && !shadowMode -> { controller?.pause(); shadowIndex = null }
                else -> back()
            }
            else -> return@DesktopShortcuts false
        }
        true
    }
    BackHandler(enabled = videoFullscreen) { videoFullscreen = false }
    BackHandler(enabled = selection != null) { closeDictionary() }
    FullscreenEffect(videoFullscreen)
    val clipboard = LocalClipboardManager.current
    val playerView: @Composable (Modifier) -> Unit = { size ->
        if (path.isNotBlank()) LocalVideoPlayer(path, { controller = it }, size)
        else YoutubePlayer(videoId, { controller = it }, size)
    }
    val stablePlayer = if (desktop) remember(path, videoId) { movableContentOf(playerView) } else playerView
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screenHeight = maxHeight
        val playerHeight = if (settings.watchCompactPlayer) 96.dp else maxOf(96.dp, minOf(maxWidth * 9f / 16f, maxHeight * if (shadowMode) .26f else .35f))
        val playerWidth = if (settings.watchCompactPlayer) minOf(playerHeight * 16f / 9f, maxWidth * .55f) else minOf(maxWidth, playerHeight * 16f / 9f)
        val layoutMenu: @Composable (Boolean, () -> Unit) -> Unit = { open, dismiss ->
            WatchLayoutMenu(open, settings, dismiss,
                onTranscript = { shown -> scope.launch { vm.container.settings.setWatchTranscriptBeside(shown) } },
                onTranscriptPlace = { place -> scope.launch { vm.container.settings.setWatchTranscriptPlace(place) } },
                onDictionaryPlace = { place -> scope.launch { vm.container.settings.setWatchDictionaryPlace(place) } })
        }
        val dictionary: @Composable () -> Unit = {
            val lookup = selection
            val doc = dictionaryDocument
            if (lookup != null && doc != null) {
                DictionaryPane(
                    vm, settings, doc, lookup, words, emptyList(),
                    dismiss = ::closeDictionary,
                    modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                    compactControls = true,
                )
            }
        }
        Column(Modifier.fillMaxSize()) {
            var optionsOpen by remember { mutableStateOf(false) }
            if (!videoFullscreen) Surface(color = MaterialTheme.colorScheme.background) {
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { if (selection != null) closeDictionary() else back() }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.back), Modifier.size(24.dp))
                    }
                    val captionStatus = when {
                        loading -> Res.string.watch_loading_captions
                        correctionWorking -> Res.string.watch_correct_working
                        correction?.enabled == true -> Res.string.watch_correct_showing_corrected
                        cueList.isEmpty() -> Res.string.watch_no_captions
                        else -> null
                    }
                    Text(captionStatus?.let { stringResource(it) }.orEmpty(), Modifier.weight(1f).padding(horizontal = 8.dp),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(enabled = favoriteKey.isNotBlank(), onClick = {
                        val currentTitle = captions?.title?.takeIf { it.isNotBlank() }
                            ?: document?.title?.takeIf { it.isNotBlank() } ?: path.takeIf(String::isNotBlank)?.toPath()?.name ?: videoId
                        vm.action {
                            savedVideoRepository.toggleFavorite(lang.code, videoId, path, subtitlePath, currentTitle,
                                captions?.channel.orEmpty())
                        }
                    }, modifier = Modifier.size(48.dp)) {
                        val label = stringResource(if (isFavorite) Res.string.watch_favorite_remove else Res.string.watch_favorite_add)
                        Icon(if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, label, Modifier.size(24.dp))
                    }
                    IconButton(enabled = favoriteKey.isNotBlank(), onClick = {
                        scope.launch {
                            val currentTitle = captions?.title?.takeIf { it.isNotBlank() } ?: document?.title.orEmpty().ifBlank { path.takeIf(String::isNotBlank)?.toPath()?.name ?: videoId }
                            savedVideoRepository.setFavorite(lang.code, videoId, path, subtitlePath, currentTitle, captions?.channel.orEmpty(), isFavorite)
                            playlistDialog = true
                        }
                    }, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.PlaylistAdd, stringResource(Res.string.video_playlist_choose)) }
                    IconButton(
                        onClick = { videoFullscreen = true },
                        enabled = identity.isNotBlank(),
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(Icons.Default.Fullscreen, stringResource(Res.string.watch_fullscreen))
                    }
                    Box {
                        IconButton(onClick = { optionsOpen = true }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.MoreVert, stringResource(Res.string.more_actions), Modifier.size(24.dp))
                        }
                        EditorialActionMenu(optionsOpen, onDismissRequest = { optionsOpen = false }) {
                            if (!wideDesktop) DropdownMenuItem(
                                text = {
                                    Text(stringResource(if (settings.watchCompactPlayer) Res.string.watch_full_player else Res.string.watch_compact_player))
                                },
                                onClick = {
                                    optionsOpen = false
                                    scope.launch { vm.container.settings.setWatchCompactPlayer(!settings.watchCompactPlayer) }
                                },
                            )
                            if (!wideDesktop) ActionMenuDivider()
                            DropdownMenuItem(text = { Text(stringResource(Res.string.watch_subtitle_size_percent, percent)) }, enabled = false, onClick = {})
                            fun setSize(size: Int) { scope.launch { vm.container.settings.setWatchSubtitleSizePercent(size) }; following = true; optionsOpen = false }
                            DropdownMenuItem(text = { Text("A−   ${stringResource(Res.string.watch_subtitle_smaller)}") }, enabled = percent > sizes.first(), onClick = { setSize(sizes.lastOrNull { it < percent } ?: sizes.first()) })
                            DropdownMenuItem(text = { Text("A+   ${stringResource(Res.string.watch_subtitle_larger)}") }, enabled = percent < sizes.last(), onClick = { setSize(sizes.firstOrNull { it > percent } ?: sizes.last()) })
                            if (!shadowMode && subtitlePath.isBlank() && originalCaptions?.autoGenerated == true) {
                                ActionMenuDivider()
                                val label = when {
                                    correctionWorking -> Res.string.watch_correct_working
                                    correction?.enabled == true -> Res.string.watch_correct_show_original
                                    correction != null -> Res.string.watch_correct_show_corrected
                                    !repository.canCorrectCaptions -> Res.string.watch_correct_configure
                                    else -> Res.string.watch_correct_captions
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(label)) },
                                    enabled = !loading && !correctionWorking && (correction != null || repository.canCorrectCaptions),
                                    onClick = {
                                        optionsOpen = false
                                        if (correction != null) updateCorrection(generate = false) else confirmCorrection = true
                                    },
                                )
                                if (correction != null) DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.watch_correct_report)) },
                                    enabled = !loading && !correctionWorking,
                                    onClick = { optionsOpen = false; showCorrectionReport = true },
                                )
                            }
                            ActionMenuDivider()
                            listOf(.75f, 1f, 1.25f).forEach { speed ->
                                DropdownMenuItem(text = { Text("${stringResource(Res.string.watch_rate)}: $speed×") },
                                    leadingIcon = { if (rate == speed) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary) },
                                    onClick = { rate = speed; optionsOpen = false })
                            }
                        }
                    }
                }
            }
            val player: @Composable () -> Unit = {
                val playerFrame = if (videoFullscreen) {
                    Modifier.fillMaxSize().background(Color.Black)
                } else {
                    Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        .then(if (wideDesktop) Modifier.heightIn(max = screenHeight * .72f) else Modifier)
                }
                Box(playerFrame, contentAlignment = Alignment.Center) {
                    val playerSize = when {
                        videoFullscreen -> Modifier.fillMaxSize()
                        wideDesktop -> Modifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp))
                        settings.watchCompactPlayer -> Modifier.size(playerWidth, playerHeight)
                        else -> Modifier.size(playerWidth, playerHeight).clip(RoundedCornerShape(16.dp))
                    }
                    val fullscreenButtons: @Composable (Modifier) -> Unit = { place ->
                        val buttonColors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.6f), contentColor = Color.White)
                        // The left corner holds the title that YouTube draws over the picture.
                        Row(place.safeDrawingPadding().then(if (desktop) Modifier.padding(8.dp) else Modifier), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(onClick = { videoFullscreen = false }, colors = buttonColors) {
                                Icon(Icons.Default.FullscreenExit, stringResource(Res.string.watch_fullscreen_close))
                            }
                            if (wideDesktop && !shadowMode) {
                                IconButton(onClick = ::toggleTranscript, colors = buttonColors) {
                                    Icon(Icons.Default.ViewSidebar, stringResource(Res.string.watch_transcript_beside),
                                        tint = if (transcriptShown) DarkColors.primary else Color.White)
                                }
                                Box {
                                    var open by remember { mutableStateOf(false) }
                                    IconButton(onClick = { open = true }, colors = buttonColors) {
                                        Icon(Icons.Default.Dashboard, stringResource(Res.string.watch_layout_menu))
                                    }
                                    layoutMenu(open) { open = false }
                                }
                            }
                        }
                    }
                    // Nothing can be drawn over a native video, so its buttons get a bar of their own.
                    if (videoFullscreen && path.isBlank() && LocalNativeVideo.current) Column(Modifier.fillMaxSize()) {
                        fullscreenButtons(Modifier.align(AbsoluteAlignment.Right))
                        stablePlayer(Modifier.weight(1f).fillMaxWidth())
                    } else {
                        stablePlayer(playerSize)
                        if (videoFullscreen) fullscreenButtons(Modifier.align(if (desktop) AbsoluteAlignment.TopRight else Alignment.TopStart))
                    }
                }
            }
            val actions: @Composable () -> Unit = {
                if (!shadowMode) FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                        WatchActionButton(Icons.Default.Subtitles, stringResource(Res.string.watch_toolbar_subtitles), false, !loading && !correctionWorking, onClick = subtitlePicker)
                        WatchActionButton(Icons.Default.Translate, stringResource(Res.string.watch_toolbar_translate), settings.watchTranslationEnabled, true, Modifier.tourTarget(TourTarget.TRANSLATE)) {
                            val enable = !settings.watchTranslationEnabled
                            scope.launch { vm.container.settings.setWatchTranslationEnabled(enable) }
                        }
                        WatchEngineMenu(vm, settings, translations.states[sentences.getOrNull(listIndex)?.text]?.provenance)
                    WatchActionButton(Icons.Default.RecordVoiceOver, stringResource(Res.string.watch_toolbar_shadow), shadowIndex != null, shadowSentenceIndex >= 0, Modifier.tourTarget(TourTarget.PRACTICE)) {
                            if (shadowIndex == null) { controller?.pause(); shadowIndex = shadowSentenceIndex } else shadowIndex = null
                        }
                        WatchActionButton(Icons.Default.Keyboard, stringResource(Res.string.dictation_title), false, sentences.isNotEmpty() && !unavailable) {
                            controller?.pause()
                            openDictation(subtitlePath)
                        }
                        if (shadowIndex != null) WatchActionButton(Icons.Default.PauseCircle, stringResource(Res.string.watch_shadow_auto_pause), autoPauseShadow, true) {
                            autoPauseShadow = !autoPauseShadow
                        }
                        if (wideDesktop) {
                            WatchActionButton(Icons.Default.ViewSidebar, stringResource(Res.string.watch_transcript_beside), settings.watchTranscriptBeside, true, onClick = ::toggleTranscript)
                            Box {
                                var open by remember { mutableStateOf(false) }
                                WatchActionButton(Icons.Default.Dashboard, stringResource(Res.string.watch_layout_menu), false, true) { open = true }
                                layoutMenu(open) { open = false }
                            }
                        }
                        WatchActionButton(Icons.Default.IosShare, stringResource(Res.string.watch_toolbar_export), false, cueList.isNotEmpty()) { exportOpen = true }
                }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (shadowMode && !loading && sentences.isEmpty()) Text(stringResource(Res.string.watch_shadow_no_captions), Modifier.padding(12.dp))
                if (failed) Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.watch_caption_error), Modifier.weight(1f))
                    TextButton(onClick = { attempt++ }) { Text(stringResource(Res.string.retry)) }
                }
                playerError?.let { Text(if (unavailable) stringResource(Res.string.watch_video_unavailable) else stringResource(Res.string.watch_player_error, it), Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.error) }
            }
            val pauseGuard = Modifier.pointerInput(identity) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                    playingBeforeTouch = (hoverPaused || latestPlaying && freeze.cueTimeMs == null) && shadowIndex == null
                                    // After a click the learner decides when the video goes on, not the leaving mouse.
                                    hoverPaused = false
                                    gestureActive = true; lastTouch = now()
                                    try {
                                        do { val event = awaitPointerEvent(PointerEventPass.Initial); lastTouch = now() } while (event.changes.any { it.pressed })
                                    } finally { lastTouch = now(); gestureActive = false }
                                }
                            }
            val sentenceBody: @Composable (Int, SubtitleCue, Boolean, TextAlign?) -> Unit = { index, sentence, current, align ->
                val inCaption = align != null
                val layouts = if (inCaption) captionLayouts else listLayouts
                fun lookup(query: String) {
                    resumeAfterDictionary = playingBeforeTouch; playingBeforeTouch = false
                    controller?.pause()
                    selection = ReaderSelection(query, sentence.text, offsets[index] until offsets[index] + sentence.text.length, false)
                }
                TranscriptSentence(sentence.text, lang, highlighter, idiomMatcher, settings.savedWordColor, if (align != null) subtitleStyle.copy(textAlign = align) else subtitleStyle.forList(), current,
                    if (current) highlightedRange else null, onLayout = { layouts[index] = it }, onLookup = ::lookup,
                    onCopy = if (!current) null else ({
                        clipboard.setText(AnnotatedString(sentence.text))
                        if (playingBeforeTouch && shadowIndex == null) { freeze = freeze.resume(); gestureActive = false; controller?.play() }
                        playingBeforeTouch = false
                    }))
                if (current && settings.watchTranslationEnabled) {
                    val state = translations.states[sentence.text]
                    val sourceHeight = layouts[index]?.size?.height ?: 0
                    // contentStyle carries the ambient font size, so the subtitle size must be merged over it.
                    val base = contentStyle(state?.text.orEmpty()).merge(if (align != null) activeTranslationStyle.copy(textAlign = align) else activeTranslationStyle.forList())
                    // Only the place the sentences were split for has a height to fit into; a list beside it scrolls.
                    val fitted = inCaption == captionBelow
                    val fittedStyle = if (!fitted) base else remember(state?.text, sourceHeight, usableCaptionHeight, translationWidth, base) {
                        val text = state?.text.orEmpty()
                        // One long cue cannot be split without word timings, so its translation shrinks a little instead.
                        val options = listOf(1f, .92f, .85f).map { base.copy(fontSize = base.fontSize * it, lineHeight = base.lineHeight * it) }
                        options.firstOrNull {
                            textMeasurer.measure(text, style = it.copy(fontWeight = FontWeight.Bold), constraints = Constraints(maxWidth = translationWidth)).size.height <= usableCaptionHeight - sourceHeight
                        } ?: options.last()
                    }
                    if (align != null) Spacer(Modifier.height(6.dp))
                    else HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = .15f))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (state?.text != null) {
                            if (!state.corrected) TranslationSourceIcon(state.provenance)
                            val ink = MaterialTheme.colorScheme.onSurface
                            val spoken = spokenRange?.let { translationRange(sentence.text, it, state.text) }
                            val shown = remember(state.text, spoken, ink) {
                                buildAnnotatedString {
                                    append(state.text)
                                    spoken?.let { addStyle(SpanStyle(color = ink, fontWeight = FontWeight.Bold), it.first, it.last + 1) }
                                }
                            }
                            Text(shown, Modifier.weight(1f).pointerInput(sentence.text) {
                                detectTapGestures(onLongPress = { controller?.pause(); editingTranslation = sentence.text })
                            }, style = fittedStyle, color = if (spoken == null) ink else ink.copy(alpha = .7f))
                        } else if (state?.failed == true) TextButton(onClick = { scope.launch { translations.load(sentence.text, retry = true) } }) {
                            Text(stringResource(Res.string.retry))
                        }
                        if (state?.loading == true) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    }
                }
            }
            val caption: @Composable (Modifier) -> Unit = { modifier ->
                val edge = with(density) { CAPTION_EDGE.roundToPx() }
                Box(modifier.tourTarget(TourTarget.SUBTITLE).onSizeChanged { captionArea = IntSize((it.width - 2 * edge).coerceAtLeast(0), it.height) }.then(pauseGuard), contentAlignment = Alignment.TopCenter) {
                    val index = sentenceIndex.takeIf { it in sentences.indices }
                    if (index != null) Box(Modifier.fillMaxWidth().hoverable(subtitleHover)) {
                        key(index) {
                            val scroll = rememberScrollState()
                            val lines = activeLinesIn(captionLayouts)
                            LaunchedEffect(lines) { lines?.let { scroll.animateScrollTo(it.first) } }
                            Column(Modifier.fillMaxWidth().padding(horizontal = CAPTION_EDGE).verticalScroll(scroll).padding(vertical = 8.dp)) {
                                sentenceBody(index, sentences[index], true, TextAlign.Center)
                            }
                        }
                        // The text is centred, so the button follows the left edge of its longest line.
                        val textLeft = captionLayouts[index]?.let { layout -> (0 until layout.lineCount).minOf(layout::getLineLeft) } ?: 0f
                        SentencePlayButton(Modifier.align(AbsoluteAlignment.CenterLeft).absoluteOffset { IntOffset((edge + textLeft - 44.dp.toPx()).toInt(), 0) }) { seekToLine(index, startPlayback = true) }
                    } else if (sentences.isEmpty() && !loading) Text(stringResource(Res.string.watch_no_captions))
                }
            }
            val transcript: @Composable (Modifier) -> Unit = { modifier ->
                Box(modifier) {
                    if (shadowMode) {
                        if (sentences.isNotEmpty()) {
                            val shadowIdx = (shadowIndex ?: sentenceIndex).coerceIn(0, sentences.lastIndex)
                            ShadowStage(
                                vm.container, lang, document?.id?.takeIf { it > 0 }, sentences.map { it.text }, shadowIdx,
                                onIndexChange = { next ->
                                    shadowIndex = next; following = true
                                    controller?.pause(); controller?.seekTo(sentences[next].startMs)
                                },
                                replay = { i -> shadowIndex = i; val cue = sentences[i]; replayShadowCue(checkNotNull(controller), cue.startMs, cue.endMs, rate) },
                                rate = rate, onRateChange = { rate = it },
                                translationOn = settings.watchTranslationEnabled,
                                onTranslationToggle = { val enable = !settings.watchTranslationEnabled; scope.launch { vm.container.settings.setWatchTranslationEnabled(enable) } },
                                pauseOriginal = { controller?.pause() },
                                onDictation = {
                                    val unit = sentences[shadowIdx]
                                    dictationSentence = DictationSentence(unit.text, translations.states[unit.text]?.text.orEmpty(), videoId = videoId, path = path,
                                        startMs = unit.startMs, endMs = unit.endMs, meaningLocale = meaningLang.code)
                                },
                                sentenceContent = { text, wordColors ->
                                    val unit = sentences[shadowIdx]
                                    val mi = merged.unitIndex(findCueIndex(cueList, unit.startMs).coerceAtLeast(0)).coerceIn(0, (sentences.size - 1).coerceAtLeast(0))
                                    // A long sentence must leave room for its translation, the wave and the result.
                                    val size = if (text.length > 70) MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, lineHeight = 26.sp) else MaterialTheme.typography.titleLarge
                                    val big = size.copy(textAlign = TextAlign.Center, textDirection = TextDirection.Content)
                                    val spoken = highlightedRange.takeIf { playing && sentenceIndex == shadowIdx }
                                    TranscriptSentence(text, lang, highlighter, idiomMatcher, settings.savedWordColor, big, true, spoken, onLayout = {}, onLookup = { query ->
                                        controller?.pause()
                                        sentences.getOrNull(mi)?.let { selection = ReaderSelection(query, it.text, offsets[mi] until offsets[mi] + it.text.length, false) }
                                    }, onCopy = null, restAlpha = if (spoken == null) 1f else .85f, wordColors = wordColors)
                                },
                                translation = { text ->
                                    LaunchedEffect(text, settings.watchTranslationEnabled) { if (settings.watchTranslationEnabled) translations.load(text) }
                                    val state = translations.states[text]
                                    if (settings.watchTranslationEnabled && state?.text != null) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                        Text(state.text, Modifier.weight(1f, fill = false), textAlign = TextAlign.Center,
                                            style = translationStyle.merge(contentStyle(state.text)), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (!state.corrected) { Spacer(Modifier.width(6.dp)); TranslationSourceIcon(state.provenance) }
                                    }
                                    else if (settings.watchTranslationEnabled && state?.failed == true) TextButton(onClick = { scope.launch { translations.load(text, retry = true) } }) { Text(stringResource(Res.string.retry)) }
                                },
                            )
                        }
                    } else LazyColumn(state = list, contentPadding = PaddingValues(vertical = padding), verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp)
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                val edge = minOf(32.dp.toPx(), size.height / 2f)
                                if (size.height > 0) drawRect(Brush.verticalGradient(0f to Color.Transparent, edge / size.height to Color.Black,
                                    1f - edge / size.height to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
                            }.then(pauseGuard).pointerInput(identity) {
                                awaitPointerEventScope {
                                    // The wheel is not a drag, but it also means the learner is looking elsewhere in the text.
                                    while (true) if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Scroll) {
                                        following = false; lastTouch = now()
                                    }
                                }
                            }) {
                        if (sentences.isEmpty()) item {
                            Text(stringResource(Res.string.watch_no_captions))
                        }
                        itemsIndexed(sentences) { index, sentence ->
                            val current = index == sentenceIndex
                            val playButton = current && desktop
                            Box(if (playButton) Modifier.hoverable(subtitleHover) else Modifier) {
                            Column(
                                Modifier.fillMaxWidth()
                                    .tourTarget(TourTarget.SUBTITLE, enabled = !captionBelow && index == sentenceIndex.coerceAtLeast(0), maxHeight = 180.dp)
                                    .then(if (current) Modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.secondaryContainer) else Modifier)
                                    .padding(horizontal = if (current) 12.dp else 4.dp, vertical = if (current) 10.dp else 2.dp)
                                    .absolutePadding(left = if (playButton) 32.dp else 0.dp)
                                    .onSizeChanged { heights[index] = it.height }
                            ) {
                                if (!current) Text(videoTime(sentence.startMs), Modifier.clickable { seekToLine(index, startPlayback = true) }.padding(vertical = 2.dp),
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .6f))
                                sentenceBody(index, sentence, current, null)
                            }
                            if (playButton) SentencePlayButton(Modifier.align(AbsoluteAlignment.CenterLeft).absolutePadding(left = 4.dp)) { seekToLine(index, startPlayback = true) }
                            }
                        }
                    }
                }
            }
            val controls: @Composable () -> Unit = {
                if (!shadowMode && shadowIndex != null && selection == null) {
                    val start = shadowIndex ?: shadowSentenceIndex
                    ShadowingPanel(
                        vm.container, settings, lang, document?.id?.takeIf { it > 0 }, shadowSentences.map { it.text }, start,
                        dismiss = { controller?.pause(); shadowIndex = null },
                        replay = { index ->
                            val cue = shadowSentences[index]
                            replayShadowCue(checkNotNull(controller), cue.startMs, cue.endMs, rate)
                        },
                        rate = rate,
                        onRateChange = { rate = it },
                        pauseOriginal = { controller?.pause() },
                        onStep = { next ->
                            if (next in shadowSentences.indices) {
                                shadowIndex = next
                                following = true
                                controller?.pause()
                                controller?.seekTo(shadowSentences[next].startMs)
                            }
                        },
                        modifier = Modifier,
                    )
                }
                // YouTube's own controls already have a seek bar on a computer.
                if ((selection == null || wideDesktop) && (shadowIndex == null || desktop) && !shadowMode) WatchPlaybackBar(seekable = !desktop || path.isNotBlank(), position, duration, ::seekToTime, playing, sentenceIndex > 0, sentenceIndex < sentences.lastIndex && sentences.isNotEmpty(),
                    previous = { seekToLine(sentenceIndex - 1) }, backward = { skip(-5_000) },
                    playPause = ::togglePlayback,
                    forward = { skip(5_000) }, next = { seekToLine(sentenceIndex + 1) })
            }
            when {
                desktopFullscreen || panels -> {
                    val direction = LocalLayoutDirection.current
                    val dictionaryPlace = settings.watchDictionaryPlace
                    val dictionaryOpen = selection != null && wideDesktop
                    val transcriptPlace = settings.watchTranscriptPlace.takeIf { transcriptShown }
                    val bothSides = dictionaryOpen && setOf(transcriptPlace, dictionaryPlace) == setOf(WatchPlace.LEFT, WatchPlace.RIGHT)
                    var dragged by remember { mutableStateOf<WatchSides?>(null) }
                    val sides = dragged ?: WatchSides(settings.watchSideFraction, settings.watchDictionaryFraction)
                    val totalWidth by rememberUpdatedState(this@BoxWithConstraints.constraints.maxWidth.toFloat())
                    val fitted = sides.fitted(bothSides)
                    // On the black full-screen background the panels use the dark palette.
                    val palette = if (desktopFullscreen) DarkColors else MaterialTheme.colorScheme
                    val transcriptPanel: @Composable (Modifier) -> Unit = { modifier ->
                        MaterialTheme(colorScheme = palette) { Surface(modifier, color = palette.background) { transcript(Modifier.fillMaxSize()) } }
                    }
                    val side: @Composable (WatchPlace) -> Unit = { place ->
                        val withTranscript = transcriptPlace == place
                        val withDictionary = dictionaryOpen && dictionaryPlace == place
                        if (withTranscript || withDictionary) {
                            val divider: @Composable () -> Unit = {
                                WatchPanelDivider(
                                    onDrag = { delta ->
                                        val step = (if (place == WatchPlace.LEFT) delta else -delta) / totalWidth.coerceAtLeast(1f)
                                        dragged = (dragged ?: sides).resized(withTranscript, step, bothSides)
                                    },
                                    onDragEnd = { dragged?.let { fraction -> scope.launch { vm.container.settings.setWatchSides(fraction) } } },
                                )
                            }
                            if (place == WatchPlace.RIGHT) divider()
                            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                                Column(Modifier.width(this@BoxWithConstraints.maxWidth * (if (withTranscript) fitted.transcript else fitted.dictionary)).fillMaxHeight()) {
                                    if (withTranscript) transcriptPanel(Modifier.weight(if (withDictionary) .42f else 1f).fillMaxWidth())
                                    if (withTranscript && withDictionary) HorizontalDivider()
                                    if (withDictionary) Surface(Modifier.weight(if (withTranscript) .58f else 1f).fillMaxWidth()) { dictionary() }
                                }
                            }
                            if (place == WatchPlace.LEFT) divider()
                        }
                    }
                    // Left and right mean the screen, whatever the direction of the interface language.
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(Modifier.fillMaxSize().then(if (desktopFullscreen) Modifier.background(Color.Black) else Modifier)) {
                            side(WatchPlace.LEFT)
                            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                                Column(Modifier.weight(1f).fillMaxHeight()) {
                                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { player() }
                                    if (transcriptPlace == WatchPlace.BELOW) transcriptPanel(Modifier.weight(.6f).fillMaxWidth())
                                    else if (captionBelow && desktopFullscreen) {
                                        if (sentences.isNotEmpty()) MaterialTheme(colorScheme = DarkColors) {
                                            // A narrower picture leaves room for more lines, so sentences stay whole.
                                            caption(Modifier.fillMaxWidth().height((if (transcriptShown) 184.dp else 132.dp) * maxOf(1f, percent / 100f)))
                                        }
                                    } else if (captionBelow) caption(Modifier.fillMaxWidth().height(168.dp * maxOf(1f, percent / 100f)))
                                    if (!desktopFullscreen) { controls(); actions() }
                                }
                            }
                            side(WatchPlace.RIGHT)
                        }
                    }
                }
                wideDesktop -> Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(.6f).fillMaxHeight()) {
                        player()
                        controls()
                        actions()
                    }
                    VerticalDivider()
                    Box(Modifier.weight(.4f).fillMaxHeight()) {
                        if (selection != null) Surface(Modifier.fillMaxSize()) { dictionary() }
                        else transcript(Modifier.fillMaxSize())
                    }
                }
                else -> {
                    player()
                    if (!videoFullscreen) {
                        actions()
                        transcript(Modifier.weight(1f).fillMaxWidth())
                        controls()
                    }
                }
            }
        }
        if (!wideDesktop) androidx.compose.animation.AnimatedVisibility(visible = selection != null, enter = slideInVertically { it / 6 } + fadeIn(), exit = slideOutVertically { it / 6 } + fadeOut(), modifier = Modifier.fillMaxSize()) {
            CoversVideo()
            Surface(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures {} }, color = MaterialTheme.colorScheme.surface) {
                dictionary()
            }
        }
        else if (panels && selection != null && settings.watchDictionaryPlace == WatchPlace.FLOATING) WatchFloatingPanel(
            startAtLeft = transcriptShown && settings.watchTranscriptPlace == WatchPlace.RIGHT) { dictionary() }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))

    }
    editingTranslation?.let { text ->
        var draft by remember(text) { mutableStateOf(translations.states[text]?.text.orEmpty()) }
        EditorialBottomSheet(onDismissRequest = { editingTranslation = null }) {
            Column(
                Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Text(
                        text,
                        Modifier.fillMaxWidth().padding(12.dp),
                        style = MaterialTheme.typography.bodyMedium.merge(contentStyle(text)),
                    )
                }
                OutlinedTextField(draft, { draft = it }, Modifier.fillMaxWidth(), textStyle = MaterialTheme.typography.bodyLarge.merge(contentStyle(draft)), minLines = 2, maxLines = 6)
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    TextButton(onClick = { scope.launch { translations.save(text, null) }; editingTranslation = null }) { Text(stringResource(Res.string.watch_translation_automatic)) }
                    Button(onClick = { scope.launch { translations.save(text, draft.trim()) }; editingTranslation = null }, enabled = draft.isNotBlank()) { Text(stringResource(Res.string.save)) }
                }
            }
        }
    }
    dictationSentence?.let { sentence ->
        val close = { dictationSentence = null }
        Dialog(close, keyboardDialogProperties) {
            Surface(Modifier.fillMaxSize(), color = interactiveLessonColors().page) {
                Box(Modifier.fillMaxSize().safeDrawingPadding()) { DictationScreen(settings, example = sentence, back = close) }
            }
        }
    }
    if (exportOpen) captions?.let { value -> WatchExportSheet(vm, lang, transcriptIdentity, videoId, path, value, document,
        dismiss = { exportOpen = false }, added = { saved -> document = saved; scope.launch { snackbar.showSnackbar(addedMessage) } }) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun WatchPlaybackBar(seekable: Boolean, position: Long, duration: Long, seek: (Long) -> Unit, playing: Boolean, hasPrevious: Boolean, hasNext: Boolean, previous: () -> Unit, backward: () -> Unit,
    playPause: () -> Unit, forward: () -> Unit, next: () -> Unit) {
    Surface(Modifier.tourTarget(TourTarget.SENTENCES), color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 2.dp) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp)) {
                // The video moves only when the finger lifts, so dragging does not load every point on the way.
                var dragged by remember { mutableStateOf<Float?>(null) }
                val shown = dragged ?: position.toFloat()
                val seekLabel = stringResource(Res.string.watch_seek)
                if (seekable) Row(Modifier.fillMaxWidth().height(32.dp).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlaybackTime(shown.toLong())
                    Slider(
                        value = shown.coerceIn(0f, duration.coerceAtLeast(1).toFloat()), onValueChange = { dragged = it },
                        modifier = Modifier.weight(1f).semantics { contentDescription = seekLabel }, enabled = duration > 0,
                        onValueChangeFinished = { dragged?.let { seek(it.toLong()) }; dragged = null },
                        valueRange = 0f..duration.coerceAtLeast(1).toFloat(),
                        thumb = { Box(Modifier.size(14.dp).background(MaterialTheme.colorScheme.primary, CircleShape)) },
                        track = { SliderDefaults.Track(it, Modifier.height(4.dp), thumbTrackGapSize = 0.dp, drawStopIndicator = null) },
                    )
                    if (duration > 0) PlaybackTime(duration)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = previous, enabled = hasPrevious, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.SkipPrevious, stringResource(Res.string.watch_previous_sentence), Modifier.size(28.dp)) }
                    IconButton(onClick = backward, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.Replay5, stringResource(Res.string.ed_seek_backward), Modifier.size(28.dp)) }
                    FilledIconButton(onClick = playPause, modifier = Modifier.size(56.dp)) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, stringResource(if (playing) Res.string.watch_pause else Res.string.watch_play), Modifier.size(28.dp)) }
                    IconButton(onClick = forward, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.Forward5, stringResource(Res.string.ed_seek_forward), Modifier.size(28.dp)) }
                    IconButton(onClick = next, enabled = hasNext, modifier = Modifier.size(48.dp)) { Icon(Icons.Default.SkipNext, stringResource(Res.string.watch_next_sentence), Modifier.size(28.dp)) }
                }
            }
        }
    }
}

private val CAPTION_EDGE = 52.dp
private const val HOVER_SEEK_SETTLE_MS = 700L

/** Faint beside the subtitle until the mouse is on it. */
@Composable internal fun SentencePlayButton(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val pointer = remember { MutableInteractionSource() }
    val hovered by pointer.collectIsHoveredAsState()
    IconButton(onClick, modifier.size(36.dp).hoverable(pointer).alpha(if (hovered) 1f else .35f)) {
        Icon(Icons.Default.PlayArrow, stringResource(Res.string.watch_play_sentence), Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable private fun PlaybackTime(ms: Long) = Text(videoTime(ms), style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)

@Composable
private fun WatchActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(40.dp).semantics { contentDescription = label },
        shape = RoundedCornerShape(12.dp),
        color = if (selected) colors.secondaryContainer else Color.Transparent,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = if (selected && enabled) colors.onSecondaryContainer else if (enabled) colors.onSurfaceVariant else colors.onSurfaceVariant.copy(alpha = .38f), modifier = Modifier.size(20.dp))
        }
    }
}
