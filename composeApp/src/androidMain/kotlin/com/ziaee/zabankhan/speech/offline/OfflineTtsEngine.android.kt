package com.ziaee.zabankhan.speech.offline

import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig

internal actual fun newSherpaTts(p: OfflineVoiceModel.Paths, rate: Float): OfflineTts {
    val vits = OfflineTtsVitsModelConfig(p.model.toString(), "", p.tokens.toString(), p.dataDir.toString(), "", 0.667f, 0.8f, 1f / rate.coerceIn(.5f, 2f))
    val config = OfflineTtsConfig(OfflineTtsModelConfig(vits = vits, numThreads = 2, provider = "cpu"))
    return OfflineTts(null, config)
}
