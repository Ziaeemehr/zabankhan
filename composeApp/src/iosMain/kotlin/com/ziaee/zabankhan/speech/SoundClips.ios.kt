@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package com.ziaee.zabankhan.speech

import platform.AVFAudio.AVAudioPlayer
import platform.Foundation.NSURL

actual fun createSoundClips(paths: List<String>): SoundClips = object : SoundClips {
    // Two players per sound, so a quick second key does not cut off the first.
    private val players = paths.map { path ->
        List(2) { AVAudioPlayer(contentsOfURL = NSURL.fileURLWithPath(path), error = null).apply { prepareToPlay() } }
    }
    override fun play(index: Int, volume: Float) {
        val player = players[index].firstOrNull { !it.playing } ?: players[index].first().apply { currentTime = 0.0 }
        player.volume = volume
        player.play()
    }
    override fun release() = players.flatten().forEach { it.stop() }
}
