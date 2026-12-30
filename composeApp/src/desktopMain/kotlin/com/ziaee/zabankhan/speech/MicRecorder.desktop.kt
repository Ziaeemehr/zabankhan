package com.ziaee.zabankhan.speech

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.SourceDataLine
import javax.sound.sampled.TargetDataLine
import kotlin.concurrent.thread
import kotlinx.coroutines.*

private const val MAX_BYTES = SAMPLE_RATE * 62 * 2
private val micFormat = AudioFormat(SAMPLE_RATE.toFloat(), 16, 1, true, false)
internal fun desktopMicAvailable(): Boolean = AudioSystem.isLineSupported(DataLine.Info(TargetDataLine::class.java, micFormat))

private fun ByteArray.toSamples(count: Int) = ShortArray(count / 2).also {
    ByteBuffer.wrap(this, 0, count).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it)
}

actual class MicRecorder {
    private var line: TargetDataLine? = null
    private var worker: Thread? = null
    private val bytes = ByteArrayOutputStream()
    @Volatile private var running = false
    @Volatile private var failure: Exception? = null

    actual fun start(onChunk: ((ShortArray, Int) -> Unit)?) {
        if (running) return
        val input = AudioSystem.getTargetDataLine(micFormat)
        bytes.reset()
        failure = null
        try {
            input.open(micFormat, 4096)
            input.start()
        } catch (e: Exception) {
            input.close()
            throw e
        }
        line = input
        running = true
        worker = thread(name = "zabankhan-microphone", isDaemon = true) {
            val chunk = ByteArray(1024)
            try {
                while (running && bytes.size() < MAX_BYTES) {
                    val count = input.read(chunk, 0, minOf(chunk.size, MAX_BYTES - bytes.size()))
                    if (count > 0) {
                        bytes.write(chunk, 0, count)
                        onChunk?.invoke(chunk.toSamples(count), count / 2)
                    }
                    else if (!input.isOpen) break
                }
            } catch (e: Exception) { if (running) failure = e }
        }
    }

    private fun closeLine() {
        running = false
        line?.close()
        line = null
        worker?.join()
        worker = null
    }
    actual fun stop(): ShortArray {
        closeLine()
        failure?.let { throw it }
        return bytes.toByteArray().let { it.toSamples(it.size) }
    }
    actual fun cancel() { closeLine(); bytes.reset() }
}

actual object PcmPlayer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var line: SourceDataLine? = null

    @Synchronized actual fun play(pcm: ShortArray) {
        stop()
        job = scope.launch(start = CoroutineStart.LAZY) {
            val output = runCatching { AudioSystem.getSourceDataLine(micFormat) }.getOrNull() ?: return@launch
            try {
                val runningJob = currentCoroutineContext()[Job]
                synchronized(this@PcmPlayer) {
                    if (job !== runningJob) return@launch
                    output.open(micFormat)
                    output.start()
                    line = output
                }
                val bytes = pcm.pcmBytes()
                output.write(bytes, 0, bytes.size)
                output.drain()
            } catch (_: javax.sound.sampled.LineUnavailableException) {
                // Replay has no error callback. Unavailable audio lines leave playback stopped.
            } finally {
                synchronized(this@PcmPlayer) {
                    if (line === output) line = null
                    output.close()
                }
            }
        }.also { it.start() }
    }

    @Synchronized actual fun stop() { job?.cancel(); job = null; line?.close(); line = null }
}
