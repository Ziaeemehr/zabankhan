package com.ziaee.zabankhan.speech

import kotlinx.coroutines.flow.StateFlow

interface AudioPlayer {
    val position: StateFlow<Long>
    /** Suspends until playback completes; failure throws, cancellation stops playback. */
    suspend fun play(path: String)
    /** Start an already synthesized clip at its real audio position. */
    suspend fun playFrom(path: String, startMs: Long) = play(path)
    suspend fun playFrom(path: String, startMs: Long, rate: Float) = playFrom(path, startMs)
    fun seekBy(deltaMs: Long): Boolean = false
    /** Returns true when active audio was paused and can be resumed. */
    fun pause(): Boolean = false
    fun resume(): Boolean = false
    fun stop()
}
expect fun createAudioPlayer(): AudioPlayer
