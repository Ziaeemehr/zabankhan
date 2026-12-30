package com.ziaee.zabankhan.speech.offline

import androidx.compose.runtime.Composable
import com.ziaee.zabankhan.speech.Tts

actual fun createOfflineTts(): Tts? = null
actual fun offlineInternetAvailable(): Boolean = true
actual fun offlineModelPresent(langCode: String): Boolean = false
actual fun isOnWifi(): Boolean = true
internal actual fun deleteOfflineVoice(langCode: String) {}
@Composable actual fun OfflineTtsSettings(langCode: String, downloadScope: kotlinx.coroutines.CoroutineScope) {}
@Composable actual fun OfflineTtsPromptDownload(langCode: String, onStarted: () -> Unit) {}
