package com.ziaee.zabankhan.speech.tinyvoca

interface TinyVocaRuntime {
    suspend fun phonemize(piece: String): String
    suspend fun infer(ids: IntArray, stress: IntArray, voice: Int, speed: Float): FloatArray
    fun close()
}
expect fun createTinyVocaRuntime(modelPath: String): TinyVocaRuntime?
expect val tinyVocaSupported: Boolean
