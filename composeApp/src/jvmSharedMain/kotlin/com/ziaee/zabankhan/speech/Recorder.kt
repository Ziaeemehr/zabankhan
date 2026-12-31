package com.ziaee.zabankhan.speech

const val SAMPLE_RATE = 16_000
internal fun durationMsOf(samples: Int): Long = samples * 1000L / SAMPLE_RATE

/** Records mono 16 kHz PCM into memory. Never touches disk. */
expect class MicRecorder() {
    /** [onChunk] gets each buffer with its sample count on the microphone thread; the buffer is reused. */
    fun start(onChunk: ((ShortArray, Int) -> Unit)? = null)
    fun stop(): ShortArray
    fun cancel()
}

/** Plays back an in-memory recording for "Replay mine". */
expect object PcmPlayer {
    fun play(pcm: ShortArray)
    fun stop()
}
