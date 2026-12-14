package com.ziaee.zabankhan.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.speech.Tts
import com.ziaee.zabankhan.speech.pronounce
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
internal fun rememberCardAudio(tts: Tts): CardAudio {
    val scope = rememberCoroutineScope()
    val audio = remember(tts, scope) { CardAudio(tts, scope) }
    DisposableEffect(audio) { onDispose { audio.stop() } }
    return audio
}

/** Plays card words and examples with the voice chosen in Settings (online, offline or system). */
internal class CardAudio(private val tts: Tts, private val scope: CoroutineScope) {
    private var pending: Job? = null

    fun play(text: String, lang: String, settings: AppSettings, toggle: Boolean = false) {
        val wasPlaying = pending?.isActive == true || tts.isSpeaking.value
        stop()
        if (text.isBlank() || (toggle && wasPlaying)) return
        pending = scope.launch { tts.pronounce(text, lang, settings) }
    }

    fun stop() {
        pending?.cancel()
        tts.stop()
    }
}
