package com.ziaee.zabankhan.speech.offline

import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import com.ziaee.zabankhan.data.DesktopDirs
import com.ziaee.zabankhan.speech.Tts
import java.net.NetworkInterface

internal actual fun offlineTtsFilesDir() = DesktopDirs.data
actual fun createOfflineTts(): Tts? = OfflineTtsEngine(DesktopDirs.data, DesktopDirs.cache)
actual fun offlineInternetAvailable(): Boolean = runCatching {
    NetworkInterface.networkInterfaces().anyMatch { it.isUp && !it.isLoopback }
}.getOrDefault(false)
actual fun offlineModelPresent(langCode: String): Boolean =
    OfflineVoicePolicy.supportsLanguage(langCode) && OfflineModelStore.get(DesktopDirs.data, langCode).isReady
actual fun isOnWifi(): Boolean = true

internal actual fun newSherpaTts(p: OfflineVoiceModel.Paths, rate: Float): OfflineTts {
    val vits = OfflineTtsVitsModelConfig.builder()
        .setModel(p.model.toString()).setTokens(p.tokens.toString()).setDataDir(p.dataDir.toString())
        .setNoiseScale(.667f).setNoiseScaleW(.8f).setLengthScale(1f / rate.coerceIn(.5f, 2f)).build()
    val model = OfflineTtsModelConfig.builder().setVits(vits).setNumThreads(2).setProvider("cpu").build()
    return OfflineTts(OfflineTtsConfig.builder().setModel(model).build())
}
