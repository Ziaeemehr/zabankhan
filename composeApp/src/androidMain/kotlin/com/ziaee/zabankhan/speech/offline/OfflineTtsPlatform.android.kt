package com.ziaee.zabankhan.speech.offline

import android.content.Context
import com.ziaee.zabankhan.speech.Tts
import com.ziaee.zabankhan.speech.speechContext

actual fun createOfflineTts(): Tts? = OfflineTtsEngine(offlineTtsFilesDir(), speechContext.cacheDir)
actual fun offlineInternetAvailable(): Boolean {
    val manager = speechContext.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
    val network = manager.activeNetwork ?: return false
    val caps = manager.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}
actual fun offlineModelPresent(langCode: String): Boolean =
    OfflineVoicePolicy.supportsLanguage(langCode) && OfflineModelStore.get(offlineTtsFilesDir(), langCode).isReady
actual fun isOnWifi(): Boolean {
    val manager = speechContext.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
    val network = manager.activeNetwork ?: return false
    val caps = manager.getNetworkCapabilities(network) ?: return false
    return caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ||
        caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)
}
internal actual fun offlineTtsFilesDir(): java.io.File = speechContext.filesDir
