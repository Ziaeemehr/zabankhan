@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package com.ziaee.zabankhan.speech

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import platform.AVFAudio.*
import platform.Foundation.NSURL

private class IosAudioPlayer : AudioPlayer {
    private val current = MutableStateFlow(0L)
    override val position = current.asStateFlow()
    private var player: AVAudioPlayer? = null
    private var paused = false
    override suspend fun play(path: String) = playFrom(path, 0)
    override suspend fun playFrom(path: String, startMs: Long) = playFrom(path, startMs, 1f)
    override suspend fun playFrom(path: String, startMs: Long, rate: Float) = withContext(Dispatchers.Main.immediate) {
        stop()
        val session = AVAudioSession.sharedInstance()
        check(session.setCategory(AVAudioSessionCategoryPlayback, error = null))
        check(session.setActive(true, error = null))
        val engine = AVAudioPlayer(contentsOfURL = NSURL.fileURLWithPath(path), error = null)
        player = engine
        try {
            engine.enableRate = rate != 1f
            engine.rate = rate
            engine.currentTime = (startMs.coerceAtLeast(0) / 1000.0).coerceAtMost(engine.duration)
            check(engine.prepareToPlay() && engine.play()) { "Audio playback unavailable" }
            do {
                if (!paused) current.value = (engine.currentTime * 1000).toLong()
                delay(30)
            } while (player === engine && (paused || engine.playing))
            if (player !== engine) throw CancellationException("Audio playback stopped")
            // AVAudioPlayer rewinds currentTime to 0 on a natural finish; an interruption leaves it mid-file.
            val finished = engine.currentTime == 0.0 || engine.currentTime + .1 >= engine.duration
            check(engine.duration > 0 && finished) { "Audio playback interrupted" }
        } finally {
            engine.stop()
            if (player === engine) {
                player = null
                paused = false
                current.value = 0
            }
        }
    }
    override fun seekBy(deltaMs: Long): Boolean {
        val engine = player?.takeIf { it.playing } ?: return false
        engine.currentTime = (engine.currentTime + deltaMs / 1000.0).coerceIn(0.0, engine.duration)
        return true
    }
    override fun pause(): Boolean {
        val engine = player?.takeIf { it.playing } ?: return false
        engine.pause()
        paused = true
        current.value = (engine.currentTime * 1000).toLong()
        return true
    }
    override fun resume(): Boolean {
        val engine = player?.takeIf { paused } ?: return false
        if (!engine.play()) return false
        paused = false
        return true
    }
    override fun stop() {
        player?.stop()
        player = null
        paused = false
        current.value = 0
    }
}
actual fun createAudioPlayer(): AudioPlayer = IosAudioPlayer()
