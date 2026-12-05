package com.ziaee.zabankhan.speech.offline

import kotlinx.coroutines.CoroutineScope

fun shouldOfferOfflineDownload(platformSupported: Boolean, offline: Boolean, modelPresent: Boolean, laterCount: Int): Boolean =
    platformSupported && offline && !modelPresent && laterCount < 2

expect fun createOfflineFrenchTts(): com.ziaee.zabankhan.speech.Tts?
expect fun offlineFrenchInternetAvailable(): Boolean
expect fun offlineFrenchModelPresent(): Boolean
expect fun isOnWifi(): Boolean
@androidx.compose.runtime.Composable expect fun OfflineFrenchSettings(downloadScope: CoroutineScope)
@androidx.compose.runtime.Composable expect fun OfflineFrenchPromptDownload(onStarted: () -> Unit)
