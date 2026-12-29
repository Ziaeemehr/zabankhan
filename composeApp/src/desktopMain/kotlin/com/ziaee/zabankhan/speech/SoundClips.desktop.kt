package com.ziaee.zabankhan.speech

import java.io.File
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import javax.sound.sampled.FloatControl
import kotlin.math.log10

actual fun createSoundClips(paths: List<String>): SoundClips = object : SoundClips {
    private val clips: List<Clip?> = paths.map { path ->
        runCatching { AudioSystem.getAudioInputStream(File(path)).use { input -> AudioSystem.getClip().apply { open(input) } } }.getOrNull()
    }
    override fun play(index: Int, volume: Float) {
        val clip = clips[index] ?: return
        clip.stop()
        clip.framePosition = 0
        if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
            (clip.getControl(FloatControl.Type.MASTER_GAIN) as FloatControl).value = 20 * log10(volume.coerceIn(.01f, 1f))
        }
        clip.start()
    }
    override fun release() = clips.forEach { it?.close() }
}
