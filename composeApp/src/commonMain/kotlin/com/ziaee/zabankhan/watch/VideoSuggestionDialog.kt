package com.ziaee.zabankhan.watch

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.resources.*
import kotlinx.coroutines.flow.first
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.stringResource

// Process-wide: the popup shows at most once per app launch.
private var shownThisLaunch = false

/** Home-screen popup suggesting one unwatched video from the best-ranked channel for the local hour and watch history. */
@Composable
fun VideoSuggestionDialog(vm: AppViewModel, settings: AppSettings, lang: LanguageSpec, watch: (String) -> Unit) {
    var video by remember { mutableStateOf<Pair<VideoChannel, ChannelVideo>?>(null) }
    LaunchedEffect(lang, settings.videoSuggestionCardOff) {
        if (shownThisLaunch || settings.videoSuggestionCardOff) return@LaunchedEffect
        val personal = vm.container.database.videoChannels().observe(lang.code).first().map { VideoChannel(it.channelId, it.title, it.level, category = it.category, personal = true) }
        val hour = kotlin.time.Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).hour
        val seen = WatchHistory(vm.container.cache).read(lang)
        val seenIds = seen.mapTo(mutableSetOf()) { it.videoId }
        for (channel in suggestChannels(mergeVideoChannels(VideoCatalog.channels(lang), personal), seen, hour)) {
            val pick = runCatching { fetchChannelVideos(vm.container.http, channel.channelId) }.getOrNull()?.firstOrNull { it.videoId !in seenIds }
            if (pick != null) { shownThisLaunch = true; video = channel to pick; return@LaunchedEffect }
        }
    }
    val (channel, pick) = video ?: return
    AlertDialog(
        onDismissRequest = { video = null },
        title = { Text(stringResource(Res.string.videos_suggested)) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            VideoThumbnail(Modifier.fillMaxWidth().clickable { video = null; watch(pick.videoId) }, vm.container.videoThumbnails, pick.videoId)
            Text(pick.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Text(channel.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(nudge(channel.category)), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { video = null; vm.action { vm.container.settings.setVideoSuggestionCardOff(true) } }, contentPadding = PaddingValues(0.dp)) {
                Text(stringResource(Res.string.videos_suggest_stop), style = MaterialTheme.typography.labelMedium)
            }
        } },
        confirmButton = { Button(onClick = { video = null; watch(pick.videoId) }) { Text(stringResource(Res.string.watch_play)) } },
        dismissButton = { TextButton(onClick = { video = null }) { Text(stringResource(Res.string.videos_suggest_later)) } },
    )
}

private fun nudge(category: String) = when (category) {
    "news" -> Res.string.videos_nudge_news
    "education" -> Res.string.videos_nudge_education
    "documentaries" -> Res.string.videos_nudge_documentaries
    "films" -> Res.string.videos_nudge_films
    else -> Res.string.videos_nudge_other
}
