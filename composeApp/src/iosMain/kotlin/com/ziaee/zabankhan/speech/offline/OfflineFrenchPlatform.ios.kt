package com.ziaee.zabankhan.speech.offline

import androidx.compose.runtime.Composable
import com.ziaee.zabankhan.speech.Tts

actual fun createOfflineFrenchTts(): Tts? = null
actual fun offlineFrenchInternetAvailable(): Boolean = true
actual fun offlineFrenchModelPresent(): Boolean = false
actual fun isOnWifi(): Boolean = true
@Composable actual fun OfflineFrenchSettings(enabled: Boolean, alwaysUse: Boolean, onEnabled: (Boolean) -> Unit, onAlwaysUse: (Boolean) -> Unit) {}
@Composable actual fun OfflineFrenchPromptDownload(onStarted: () -> Unit) { onStarted() }
