package com.ziaee.zabankhan.speech.tinyvoca

object EspeakNative {
    init {
        System.loadLibrary("espeakjni")
    }

    external fun init(dataDir: String): Boolean

    external fun phonemize(text: String): String
}
