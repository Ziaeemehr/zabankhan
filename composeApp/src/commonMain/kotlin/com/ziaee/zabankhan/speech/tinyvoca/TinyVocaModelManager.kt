package com.ziaee.zabankhan.speech.tinyvoca

import com.ziaee.zabankhan.pdf.AppFiles
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.contentLength
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.ByteString.Companion.toByteString
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

class TinyVocaModelManager(private val fs: FileSystem = FileSystem.SYSTEM) {
    val modelPath = "${AppFiles.filesDir}/tinyvoca/model.onnx"
    private val path get() = modelPath.toPath()
    fun isInstalled(): Boolean = fs.exists(path) && runCatching { fs.metadata(path).size == MODEL_SIZE }.getOrDefault(false)
    fun sizeBytes(): Long = if (fs.exists(path)) fs.metadata(path).size ?: 0L else 0L
    suspend fun download(http: HttpClient, onProgress: (Float)->Unit) = mutex.withLock { withContext(Dispatchers.IO) {
        val parent=requireNotNull(path.parent); fs.createDirectories(parent); val part=parent/"model.onnx.part"
        try {
            http.prepareGet(URL).execute { response ->
                check(response.status.value==200) { "HTTP ${response.status.value}" }
                val total=response.contentLength(); require(total==null || total==MODEL_SIZE) { "Unexpected model size: $total" }
                var done=0L; val channel=response.bodyAsChannel()
                fs.write(part) { val buffer=ByteArray(64*1024); while(true) { coroutineContext.ensureActive(); val n=channel.readAvailable(buffer); if(n<0)break; write(buffer,0,n); done+=n; require(done<=MODEL_SIZE); onProgress((done.toFloat()/MODEL_SIZE).coerceIn(0f,1f)) } }
                check(done==MODEL_SIZE) { "Incomplete model download: $done bytes" }
            }
            val digest=fs.read(part) { readByteArray().toByteString().sha256().hex() }
            check(digest==SHA256) { "Tiny-voca model checksum mismatch" }
            val old=parent/"model.onnx.old"; fs.delete(old,mustExist=false)
            if(fs.exists(path)) fs.atomicMove(path,old)
            try { fs.atomicMove(part,path); fs.delete(old,mustExist=false) }
            catch(error:Throwable) { if(fs.exists(old)) fs.atomicMove(old,path); throw error }
        } finally { fs.delete(part,mustExist=false) }
    } }
    suspend fun delete()=mutex.withLock { withContext(Dispatchers.IO) { fs.delete(path,mustExist=false) } }
    companion object {
        const val MODEL_SIZE=21368019L
        const val SHA256="698249cf63768ecd6011d9ddc4137ed16b4d2856a3bc3ba1ab7e1e4e153fc727"
        const val URL="https://huggingface.co/DanielSuncost/tiny-voca-fr/resolve/main/onnx/model.onnx"
        private val mutex=Mutex()
    }
}
