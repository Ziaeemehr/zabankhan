package com.ziaee.zabankhan.speech.tinyvoca

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Swift installs the ONNX Runtime and eSpeak implementations during app startup. */
object IosTinyVocaBridge {
    var load: ((String) -> Boolean)? = null
    var phonemize: ((String) -> String)? = null
    var infer: ((List<Int>, List<Int>, Int, Float) -> List<Float>)? = null
    var close: (() -> Unit)? = null

    val installed: Boolean
        get() = load != null && phonemize != null && infer != null && close != null
}

actual val tinyVocaSupported: Boolean
    get() = IosTinyVocaBridge.installed

actual fun createTinyVocaRuntime(modelPath: String): TinyVocaRuntime? {
    if (!IosTinyVocaBridge.installed) return null
    return IosTinyVocaRuntime(modelPath)
}

private class IosTinyVocaRuntime(private val modelPath: String) : TinyVocaRuntime {
    private val mutex = Mutex()
    private var closed = false
    private var loaded = false

    override suspend fun phonemize(piece: String): String = withContext(Dispatchers.Default) {
        mutex.withLock {
            ensureLoaded()
            requireNotNull(IosTinyVocaBridge.phonemize) { "eSpeak bridge is unavailable" }(piece)
        }
    }

    override suspend fun infer(
        ids: IntArray,
        stress: IntArray,
        voice: Int,
        speed: Float,
    ): FloatArray = withContext(Dispatchers.Default) {
        require(ids.size == stress.size) { "Token and stress arrays must have equal lengths" }
        mutex.withLock {
            ensureLoaded()
            val output = requireNotNull(IosTinyVocaBridge.infer) { "ONNX Runtime bridge is unavailable" }(
                ids.toList(), stress.toList(), voice, speed.coerceIn(0.7f, 1.4f),
            )
            FloatArray(output.size) { output[it] }
        }
    }

    override fun close() {
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            mutex.withLock {
                if (!closed) {
                    closed = true
                    if (loaded) IosTinyVocaBridge.close?.invoke()
                }
            }
        }
    }

    private fun ensureLoaded() {
        check(!closed) { "Tiny-voca runtime is closed" }
        if (!loaded) {
            val load = requireNotNull(IosTinyVocaBridge.load) { "ONNX Runtime bridge is unavailable" }
            check(load(modelPath)) { "Could not load Tiny-voca model or eSpeak data" }
            loaded = true
        }
    }
}
