package com.ziaee.zabankhan.speech

/** Short local sounds that must start at once and may overlap, such as typing keys. [AudioPlayer] is too slow for these. */
interface SoundClips {
    fun play(index: Int, volume: Float = 1f)
    fun release()
}

/** [paths] are WAV files; an unreadable one stays silent. */
expect fun createSoundClips(paths: List<String>): SoundClips
