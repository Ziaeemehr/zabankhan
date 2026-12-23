package com.ziaee.zabankhan.speech

import javazoom.jl.decoder.Bitstream
import javazoom.jl.decoder.Decoder
import javazoom.jl.decoder.SampleBuffer
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

actual fun createAudioPlayer(): AudioPlayer = DesktopAudioPlayer()

internal data class DesktopPcm(val samples: ShortArray, val sampleRate: Int, val channels: Int) {
    val format get() = AudioFormat(sampleRate.toFloat(), 16, channels, true, false)
}
internal fun ShortArray.pcmBytes(): ByteArray =
    ByteBuffer.allocate(size * 2).order(ByteOrder.LITTLE_ENDIAN).also { it.asShortBuffer().put(this) }.array()

private fun readWav(file: File): DesktopPcm = AudioSystem.getAudioInputStream(file).use { input ->
    val format = AudioFormat(input.format.sampleRate, 16, input.format.channels, true, false)
    AudioSystem.getAudioInputStream(format, input).use { decoded ->
        val bytes = decoded.readAllBytes()
        val samples = ShortArray(bytes.size / 2)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
        DesktopPcm(samples, format.sampleRate.toInt(), format.channels)
    }
}

private suspend fun readMp3(file: File): DesktopPcm = file.inputStream().buffered().use { input ->
    val stream = Bitstream(input)
    val decoder = Decoder()
    var rate = 0
    var channels = 0
    val bytes = ByteArrayOutputStream()
    try {
        while (true) {
            currentCoroutineContext().ensureActive()
            val header = stream.readFrame() ?: break
            try {
                val samples = decoder.decodeFrame(header, stream) as SampleBuffer
                if (rate == 0) {
                    rate = samples.sampleFrequency
                    channels = samples.channelCount
                }
                check(rate == samples.sampleFrequency && channels == samples.channelCount) { "MP3 audio format changed midstream" }
                for (i in 0 until samples.bufferLength) {
                    val sample = samples.buffer[i].toInt()
                    bytes.write(sample and 255)
                    bytes.write(sample ushr 8 and 255)
                }
            } finally { stream.closeFrame() }
        }
    } finally { stream.close() }
    check(rate > 0 && channels > 0) { "Empty MP3 audio" }
    val raw = bytes.toByteArray()
    val samples = ShortArray(raw.size / 2)
    ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples)
    DesktopPcm(samples, rate, channels)
}

private class DesktopAudioPlayer : AudioPlayer {
    private val lock = Any()
    private val mutablePosition = MutableStateFlow(0L)
    override val position = mutablePosition.asStateFlow()
    private var current: Playback? = null

    private class Playback(val rate: Float) {
        var line: SourceDataLine? = null
        var paused = false
        var startFrame = 0L
        var lineStart = 0L
        var nextFrame = 0L
        var frameCount = 0L
        var sampleRate = 0
        fun heardFrames() = (startFrame + ((line?.longFramePosition ?: lineStart) - lineStart)).coerceIn(0, frameCount)
        fun sourceMs() = if (sampleRate == 0) 0 else (heardFrames() * (1000.0 * rate / sampleRate)).toLong()
    }

    override suspend fun play(path: String) = playFrom(path, 0, 1f)
    override suspend fun playFrom(path: String, startMs: Long) = playFrom(path, startMs, 1f)
    override suspend fun playFrom(path: String, startMs: Long, rate: Float) {
        val playback = synchronized(lock) {
            stop()
            mutablePosition.value = startMs.coerceAtLeast(0)
            Playback(rate.takeIf(Float::isFinite)?.coerceIn(.5f, 2f) ?: 1f).also { current = it }
        }
        try {
            withContext(Dispatchers.IO) {
                val file = File(path)
                val pcm = if (file.extension.equals("mp3", ignoreCase = true)) readMp3(file) else readWav(file)
                val stretched = timeStretch(pcm.samples, pcm.sampleRate, pcm.channels, playback.rate).pcmBytes()
                val size = pcm.format.frameSize
                val line = AudioSystem.getSourceDataLine(pcm.format)
                try {
                    synchronized(lock) {
                        if (current !== playback) return@withContext
                        line.open(pcm.format, (pcm.sampleRate / 10).coerceAtLeast(1) * size)
                        playback.line = line
                        playback.frameCount = (stretched.size / size).toLong()
                        playback.sampleRate = pcm.sampleRate
                        seek(playback, startMs)
                    }
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val finished = synchronized(lock) {
                            if (current !== playback) return@withContext
                            mutablePosition.value = playback.sourceMs()
                            if (playback.paused) false
                            else if (playback.heardFrames() >= playback.frameCount) true
                            else {
                                val offset = playback.nextFrame.toInt() * size
                                val count = minOf(line.available() / size * size, stretched.size - offset)
                                if (count > 0) playback.nextFrame += line.write(stretched, offset, count) / size
                                false
                            }
                        }
                        if (finished) break
                        delay(8)
                    }
                } finally {
                    synchronized(lock) {
                        if (playback.line === line) playback.line = null
                        line.close()
                    }
                }
            }
        } finally {
            synchronized(lock) { if (current === playback) current = null }
        }
    }

    private fun seek(playback: Playback, ms: Long) {
        val line = checkNotNull(playback.line)
        line.stop()
        line.flush()
        val frame = (ms * (playback.sampleRate / (1000.0 * playback.rate))).toLong().coerceIn(0, playback.frameCount)
        playback.startFrame = frame
        playback.nextFrame = frame
        playback.lineStart = line.longFramePosition
        mutablePosition.value = playback.sourceMs()
        if (!playback.paused) line.start()
    }

    override fun seekBy(deltaMs: Long): Boolean = synchronized(lock) {
        val playback = current?.takeIf { it.line != null } ?: return false
        seek(playback, playback.sourceMs() + deltaMs)
        true
    }
    override fun pause(): Boolean = synchronized(lock) {
        val playback = current?.takeUnless { it.paused } ?: return false
        playback.paused = true
        playback.line?.let { it.stop(); mutablePosition.value = playback.sourceMs() }
        true
    }
    override fun resume(): Boolean = synchronized(lock) {
        val playback = current?.takeIf { it.paused } ?: return false
        playback.paused = false
        playback.line?.start()
        true
    }
    override fun stop() = synchronized(lock) {
        current?.line?.close()
        current = null
        mutablePosition.value = 0
    }
}
