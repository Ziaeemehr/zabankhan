package com.ziaee.zabankhan.speech.tinyvoca

import ai.onnxruntime.*
import android.content.Context
import java.io.File
import java.nio.LongBuffer
import java.nio.FloatBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal lateinit var tinyVocaContext: Context
internal fun initializeTinyVoca(context: Context) { tinyVocaContext=context.applicationContext }
actual val tinyVocaSupported: Boolean = true
actual fun createTinyVocaRuntime(modelPath:String):TinyVocaRuntime? = runCatching { AndroidTinyVocaRuntime(modelPath) }.onFailure { android.util.Log.w("TinyVoca","runtime create failed",it) }.getOrNull()

private class AndroidTinyVocaRuntime(modelPath:String):TinyVocaRuntime {
    private val env=OrtEnvironment.getEnvironment()
    private val session=env.createSession(modelPath,OrtSession.SessionOptions())
    private val lock=Mutex()
    private val initialized= synchronized(EspeakNative::class.java) {
        val data=File(tinyVocaContext.filesDir,"espeak-ng-data")
        val marker=File(data,".zabankhan-version")
        if(!marker.exists() || marker.readText()!="1") {
            data.deleteRecursively(); data.mkdirs()
            tinyVocaContext.assets.list("espeak-ng-data").orEmpty().forEach { copyAssetTree("espeak-ng-data/$it",File(data,it)) }
            marker.writeText("1")
        }
        EspeakNative.init(data.absolutePath)
    }
    override suspend fun phonemize(piece:String):String=withContext(Dispatchers.Default) { check(initialized); lock.withLock { EspeakNative.phonemize(piece) } }
    override suspend fun infer(ids:IntArray,stress:IntArray,voice:Int,speed:Float):FloatArray=withContext(Dispatchers.Default) { lock.withLock {
        val tokens=longTensor(ids.map(Int::toLong).toLongArray(),longArrayOf(1,ids.size.toLong()))
        val stressTensor=longTensor(stress.map(Int::toLong).toLongArray(),longArrayOf(1,stress.size.toLong()))
        val voiceTensor=longTensor(longArrayOf(voice.toLong()),longArrayOf(1))
        val speedTensor=floatTensor(floatArrayOf(speed.coerceIn(.7f,1.4f)),longArrayOf(1))
        val shift=floatTensor(floatArrayOf(0f),longArrayOf(1)); val range=floatTensor(floatArrayOf(1f),longArrayOf(1))
        val result=session.run(mapOf("tokens" to tokens,"stress" to stressTensor,"voice" to voiceTensor,"speed" to speedTensor,"pitch_shift" to shift,"pitch_range" to range))
        try { val value=result["audio"].orElseThrow() as OnnxTensor; value.floatBuffer.let { b->FloatArray(b.remaining()).also(b::get) } }
        finally { result.close(); tokens.close();stressTensor.close();voiceTensor.close();speedTensor.close();shift.close();range.close() }
    } }
    private fun longTensor(values:LongArray,shape:LongArray)=OnnxTensor.createTensor(env,LongBuffer.wrap(values),shape)
    private fun floatTensor(values:FloatArray,shape:LongArray)=OnnxTensor.createTensor(env,FloatBuffer.wrap(values),shape)
    override fun close(){session.close()}
    private fun copyAssetTree(asset:String,target:File) {
        val children=tinyVocaContext.assets.list(asset).orEmpty()
        if(children.isEmpty()) { target.parentFile?.mkdirs(); tinyVocaContext.assets.open(asset).use { input->target.outputStream().use(input::copyTo) } }
        else { target.mkdirs(); children.forEach { copyAssetTree("$asset/$it",File(target,it)) } }
    }
}
