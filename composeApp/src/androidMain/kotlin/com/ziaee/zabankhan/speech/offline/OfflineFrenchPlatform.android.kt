package com.ziaee.zabankhan.speech.offline

import android.content.Context
import com.ziaee.zabankhan.speech.Tts
import com.ziaee.zabankhan.speech.speechContext

actual fun createOfflineFrenchTts(): Tts? = OfflineFrenchTts(speechContext, OfflineModelStore.get(speechContext))
actual fun offlineFrenchInternetAvailable(): Boolean {
    val manager = speechContext.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
    val network = manager.activeNetwork ?: return false
    val caps = manager.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}
actual fun offlineFrenchModelPresent(): Boolean = OfflineModelStore.get(speechContext).isReady
actual fun isOnWifi(): Boolean = isOnWifi(speechContext)
