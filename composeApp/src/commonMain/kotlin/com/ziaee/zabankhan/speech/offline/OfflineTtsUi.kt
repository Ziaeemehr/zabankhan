package com.ziaee.zabankhan.speech.offline

import kotlinx.coroutines.CoroutineScope

fun shouldOfferOfflineDownload(platformSupported: Boolean, offline: Boolean, modelPresent: Boolean, laterCount: Int): Boolean =
    platformSupported && offline && !modelPresent && laterCount < 2

expect fun createOfflineTts(): com.ziaee.zabankhan.speech.Tts?
expect fun offlineInternetAvailable(): Boolean
expect fun offlineModelPresent(langCode: String): Boolean
expect fun isOnWifi(): Boolean
/** Deletes the downloaded offline voice of [langCode], if there is one. */
internal expect fun deleteOfflineVoice(langCode: String)
@androidx.compose.runtime.Composable expect fun OfflineTtsSettings(langCode: String, downloadScope: CoroutineScope)
@androidx.compose.runtime.Composable expect fun OfflineTtsPromptDownload(langCode: String, onStarted: () -> Unit)
