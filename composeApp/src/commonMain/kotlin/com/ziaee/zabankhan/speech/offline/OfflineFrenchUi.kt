package com.ziaee.zabankhan.speech.offline

fun shouldOfferOfflineDownload(flagOn: Boolean, offline: Boolean, modelPresent: Boolean, laterCount: Int, isDebug: Boolean): Boolean =
    isDebug && flagOn && offline && !modelPresent && laterCount < 2

expect fun createOfflineFrenchTts(): com.ziaee.zabankhan.speech.Tts?
expect fun offlineFrenchInternetAvailable(): Boolean
expect fun offlineFrenchModelPresent(): Boolean
expect fun isOnWifi(): Boolean
@androidx.compose.runtime.Composable expect fun OfflineFrenchSettings(enabled: Boolean, alwaysUse: Boolean, onEnabled: (Boolean) -> Unit, onAlwaysUse: (Boolean) -> Unit)
@androidx.compose.runtime.Composable expect fun OfflineFrenchPromptDownload(onStarted: () -> Unit)
