package com.ziaee.zabankhan.speech

import android.media.AudioAttributes
import android.media.SoundPool

actual fun createSoundClips(paths: List<String>): SoundClips = object : SoundClips {
    private val pool = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
    ).build()
    private val sounds = paths.map { pool.load(it, 1) }
    override fun play(index: Int, volume: Float) { pool.play(sounds[index], volume, volume, 1, 0, 1f) }
    override fun release() = pool.release()
}
