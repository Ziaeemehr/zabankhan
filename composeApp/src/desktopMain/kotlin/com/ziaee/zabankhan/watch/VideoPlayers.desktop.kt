package com.ziaee.zabankhan.watch

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.WindowPlacement
import com.ziaee.zabankhan.LocalDesktopWindowState
import com.ziaee.zabankhan.data.DesktopOs
import com.ziaee.zabankhan.files.FileKind
import com.ziaee.zabankhan.files.rememberFilePicker
import com.ziaee.zabankhan.web.LocalBrowserHost
import io.github.kdroidfilter.composemediaplayer.InitialPlayerState
import io.github.kdroidfilter.composemediaplayer.VideoPlayerError
import io.github.kdroidfilter.composemediaplayer.VideoPlayerState
import io.github.kdroidfilter.composemediaplayer.VideoPlayerSurface
import io.github.kdroidfilter.composemediaplayer.rememberVideoPlayerState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import javax.swing.Timer

@Composable
actual fun FullscreenEffect(active: Boolean) {
    val state = LocalDesktopWindowState.current ?: return
    // Present on Linux only.
    val window = LocalBrowserHost.current
    DisposableEffect(state, active) {
        val prior = state.placement
        if (active) {
            window?.isResizable = true // The pause below may still be running.
            state.placement = WindowPlacement.Fullscreen
        }
        onDispose {
            if (active) {
                // On leaving, Java asks once more for the size of the screen, which GNOME takes as a wish for
                // full screen. It does not do so for a window of fixed size, and then restores the earlier bounds.
                // Without a pause, a maximized window would lose that state.
                window?.apply {
                    isResizable = false
                    graphicsConfiguration.device.fullScreenWindow = null
                    Timer(250) { isResizable = true }.apply { isRepeats = false }.start()
                }
                state.placement = prior
            }
        }
    }
}

@Composable
actual fun LocalVideoPlayer(path: String, onController: (VideoController) -> Unit, modifier: Modifier) {
    key(path) {
        val player = rememberVideoPlayerState()
        val controller = remember(player) { DesktopVideoController(player) }
        val callback by rememberUpdatedState(onController)
        LaunchedEffect(controller) {
            player.openUri(File(path).absolutePath, InitialPlayerState.PAUSE)
            callback(controller)
            while (true) {
                controller.update()
                delay(50)
            }
        }
        VideoPlayerSurface(playerState = player, modifier = modifier)
    }
}

private class DesktopVideoController(private val player: VideoPlayerState) : VideoController, VideoStatus {
    override val positionMs = MutableStateFlow(0L)
    override val durationMs = MutableStateFlow(0L)
    override val isPlaying = MutableStateFlow(false)
    override val error = MutableStateFlow<String?>(null)
    private var pendingSeek: Long? = null
    private var pendingPlay: Boolean? = null
    private var pendingRate: Float? = null

    override fun play() { if (ready()) player.play() else pendingPlay = true }
    override fun pause() { if (ready()) player.pause() else pendingPlay = false }
    override fun seekTo(ms: Long) {
        pendingSeek = ms.coerceAtLeast(0)
        positionMs.value = pendingSeek!!
        applySeek()
    }
    override fun setRate(r: Float) {
        if (!r.isFinite() || r <= 0f) return
        val rate = r.coerceIn(.25f, 2f)
        if (ready()) player.playbackSpeed = rate else pendingRate = rate
    }

    private fun ready() = player.hasMedia && !player.isLoading

    // 0.8.7 publishes raw native duration units on macOS and Linux.
    private fun duration(): Double? = player.metadata.duration?.let {
        when (DesktopOs.current) {
            DesktopOs.LINUX -> it / 1_000_000.0
            DesktopOs.MAC -> it * 1000.0
            DesktopOs.WINDOWS -> it.toDouble()
        }
    }

    private fun applySeek() {
        val request = pendingSeek ?: return
        if (!ready()) return
        val duration = duration() ?: return
        if (duration <= 0) return
        player.seekTo((request * 1000.0 / duration).toFloat().coerceIn(0f, 1000f))
        pendingSeek = null
    }

    fun update() {
        error.value = when (val failure = player.error) {
            is VideoPlayerError.CodecError -> failure.message
            is VideoPlayerError.NetworkError -> failure.message
            is VideoPlayerError.SourceError -> failure.message
            is VideoPlayerError.UnknownError -> failure.message
            null -> null
        }
        if (!ready()) return
        durationMs.value = duration()?.toLong()?.coerceAtLeast(0) ?: 0
        if (pendingSeek == null) {
            val position = player.currentTime
            if (position.isFinite() && position >= 0) positionMs.value = (position * 1000).toLong()
        } else applySeek()
        pendingRate?.let { player.playbackSpeed = it; pendingRate = null }
        pendingPlay?.let { if (it) player.play() else player.pause(); pendingPlay = null }
        isPlaying.value = player.isPlaying
    }
}

@Composable actual fun rememberMediaPicker(kind: MediaFileKind, onPicked: (String?) -> Unit): () -> Unit =
    rememberFilePicker(listOf(if (kind == MediaFileKind.VIDEO) FileKind.VIDEO else FileKind.SUBTITLE)) { onPicked(it?.path) }
