package com.ziaee.zabankhan.watch

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.contentStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource

/** Plays real-speech clips of [query] from YouTube inside the app, with previous / replay / next. */
@Composable
fun PronunciationClipsDialog(repository: VideoPronunciationRepository, lang: LanguageSpec, query: String, onDismiss: () -> Unit) {
    var hits by remember(lang.code, query) { mutableStateOf<List<PronunciationHit>?>(null) }
    var failed by remember(lang.code, query) { mutableStateOf(false) }
    LaunchedEffect(lang.code, query) {
        try { hits = repository.search(lang, query) } catch (e: CancellationException) { throw e } catch (e: Exception) { failed = true }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth().padding(12.dp), shape = RoundedCornerShape(16.dp), tonalElevation = 6.dp) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(query, style = MaterialTheme.typography.titleMedium.merge(contentStyle(query)), modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, stringResource(Res.string.accessibility_close)) }
                }
                val loaded = hits
                when {
                    failed -> Text(stringResource(Res.string.pronunciation_error))
                    loaded == null -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                    loaded.isEmpty() -> Text(stringResource(Res.string.pronunciation_none))
                    else -> ClipPlayer(loaded)
                }
            }
        }
    }
}

@Composable
private fun ClipPlayer(hits: List<PronunciationHit>) {
    var index by remember(hits) { mutableIntStateOf(0) }
    var replay by remember(hits) { mutableIntStateOf(0) }
    val hit = hits[index]
    // A new player per video; the next clip of the same video only seeks.
    key(hit.videoId) {
        var controller by remember { mutableStateOf<VideoController?>(null) }
        YoutubePlayer(hit.videoId, onController = { controller = it }, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f))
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
    Text(hit.text, style = MaterialTheme.typography.bodyLarge.merge(contentStyle(hit.text)), modifier = Modifier.padding(top = 8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(hit.channel, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
        IconButton(onClick = { index-- }, enabled = index > 0) { Icon(Icons.Default.SkipPrevious, stringResource(Res.string.pronunciation_previous)) }
        IconButton(onClick = { replay++ }) { Icon(Icons.Default.Replay, stringResource(Res.string.pronunciation_replay)) }
        Text("${index + 1} / ${hits.size}", style = MaterialTheme.typography.labelLarge)
        IconButton(onClick = { index++ }, enabled = index < hits.lastIndex) { Icon(Icons.Default.SkipNext, stringResource(Res.string.pronunciation_next)) }
    }
}

/** Playback starts a little before the cue so the first word is not cut off by caption timing drift. */
private const val LEAD_IN_MS = 1000L
