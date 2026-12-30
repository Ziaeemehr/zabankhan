package com.ziaee.zabankhan.speech

import kotlin.math.log10
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal const val WAVE_BARS = 60
private const val BARS_PER_SECOND = 20
private const val QUIET_DB = -38f
private const val LOUD_DB = -6f

/** What the running take sounds like: its words so far and the last [WAVE_BARS] loudness bars (0..1). Audio threads write to it. */
class LiveSpeech {
    private val mutableText = MutableStateFlow("")
    val text: StateFlow<String> = mutableText.asStateFlow()
    private val mutableLevels = MutableStateFlow<List<Float>>(emptyList())
    val levels: StateFlow<List<Float>> = mutableLevels.asStateFlow()
    private var energy = 0.0
    private var counted = 0

    fun reset() { energy = 0.0; counted = 0; mutableText.value = ""; mutableLevels.value = emptyList() }

    /** Engines send an empty guess between two phrases; the words already shown stay. */
    fun heard(words: String) { if (words.isNotBlank()) mutableText.value = words.trim() }

    fun level(value: Float) { mutableLevels.value = (mutableLevels.value + value.coerceIn(0f, 1f)).takeLast(WAVE_BARS) }

    /** [sample] gives -1..1. Buffers differ per device, so bars are cut by time and not by buffer. */
    fun audio(count: Int, sampleRate: Int, sample: (Int) -> Float) {
        val barSamples = sampleRate / BARS_PER_SECOND
        for (i in 0 until count) {
            val s = sample(i)
            energy += s * s
            if (++counted >= barSamples) {
                val db = 20 * log10(sqrt(energy / counted).coerceAtLeast(1e-6)).toFloat()
                level((db - QUIET_DB) / (LOUD_DB - QUIET_DB))
                energy = 0.0; counted = 0
            }
        }
    }
}
