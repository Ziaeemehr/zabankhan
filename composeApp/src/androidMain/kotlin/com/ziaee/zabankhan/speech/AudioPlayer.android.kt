package com.ziaee.zabankhan.speech

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private class AndroidAudioPlayer : AudioPlayer {
    private val current = MutableStateFlow(0L)
    override val position = current.asStateFlow()
    private var player: ExoPlayer? = null
    private var paused = false
    private var playback: CancellableContinuation<Unit>? = null
    override suspend fun play(path: String) = playFrom(path, 0)
    override suspend fun playFrom(path: String, startMs: Long) = playFrom(path, startMs, 1f)
    override suspend fun playFrom(path: String, startMs: Long, rate: Float) = withContext(Dispatchers.Main.immediate) {
        stop()
        // Edge produces constant-bitrate MP3s that may have no embedded seek table.
        val extractors = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
        val engine = ExoPlayer.Builder(speechContext)
            .setMediaSourceFactory(DefaultMediaSourceFactory(speechContext, extractors))
            .build().also { player = it }
        val polling = launch {
            while (isActive && player === engine) {
                if (!paused) current.value = engine.currentPosition.coerceAtLeast(0)
                delay(30)
            }
        }
        try {
            suspendCancellableCoroutine<Unit> { continuation ->
                playback = continuation
                engine.addListener(object : Player.Listener {
                    override fun onPlaybackStateChanged(state: Int) {
                        if (state == Player.STATE_ENDED && continuation.isActive) continuation.resume(Unit)
                    }
                    override fun onPlayerError(error: PlaybackException) {
                        if (continuation.isActive) continuation.resumeWithException(error)
                    }
                })
                engine.setMediaItem(MediaItem.fromUri(Uri.fromFile(java.io.File(path))), startMs.coerceAtLeast(0))
                engine.setPlaybackSpeed(rate)
                engine.prepare()
                engine.play()
            }
        } finally {
            polling.cancel()
            if (player === engine) {
                player = null
                playback = null
                paused = false
                current.value = 0
            }
            engine.release()
        }
    }
    override fun seekBy(deltaMs: Long): Boolean {
        val engine = player?.takeIf { !paused && it.isCurrentMediaItemSeekable && it.duration > 0 } ?: return false
        engine.seekTo((engine.currentPosition + deltaMs).coerceIn(0, engine.duration))
        return true
    }
    override fun pause(): Boolean {
        val engine = player?.takeIf { it.isPlaying } ?: return false
        engine.pause()
        paused = true
        current.value = engine.currentPosition.coerceAtLeast(0)
        return true
    }
    override fun resume(): Boolean {
        val engine = player?.takeIf { paused } ?: return false
        engine.play()
        paused = false
        return true
    }
    override fun stop() {
        val continuation = playback
        playback = null
        player?.stop()
        player = null
        paused = false
        current.value = 0
        continuation?.cancel()
    }
}
actual fun createAudioPlayer(): AudioPlayer = AndroidAudioPlayer()
