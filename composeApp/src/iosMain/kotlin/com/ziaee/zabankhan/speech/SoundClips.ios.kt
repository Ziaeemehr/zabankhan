@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
package com.ziaee.zabankhan.speech

import platform.AVFAudio.AVAudioPlayer
import platform.Foundation.NSURL

actual fun createSoundClips(paths: List<String>): SoundClips = object : SoundClips {
    private val players = paths.map { path ->
        AVAudioPlayer(contentsOfURL = NSURL.fileURLWithPath(path), error = null).apply { prepareToPlay() }
    }
    override fun play(index: Int, volume: Float) {
        val player = players[index]
        player.currentTime = 0.0
        player.volume = volume
        player.play()
    }
    override fun release() = players.forEach { it.stop() }
}
