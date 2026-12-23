package com.ziaee.zabankhan.speech.offline

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.lang.OfflineTtsModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okio.Path.Companion.toPath
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

sealed interface OfflineModelStatus {
    data object MISSING : OfflineModelStatus
    data class DOWNLOADING(val progress: Float) : OfflineModelStatus
    data object VERIFYING : OfflineModelStatus
    data object EXTRACTING : OfflineModelStatus
    data object READY : OfflineModelStatus
    data class ERROR(val message: String) : OfflineModelStatus
}

class OfflineModelStore private constructor(context: Context, code: String, val model: OfflineTtsModel) {
    companion object {
        private val stores = mutableMapOf<String, OfflineModelStore>()

        fun get(context: Context, langCode: String): OfflineModelStore {
            val code = offlineTtsBaseCode(langCode)
            return synchronized(stores) {
                stores.getOrPut(code) {
                    val model = requireNotNull(Languages.byCode(code)?.offlineTtsModel) {
                        "No offline voice model for language $langCode"
                    }
                    OfflineModelStore(context.applicationContext, code, model)
                }
            }
        }
    }

    val modelDir = File(context.filesDir, if (code == Languages.FRENCH.code) "offline_tts" else "offline_tts_$code")
    private val statusFlow = MutableStateFlow<OfflineModelStatus>(
        if (OfflineVoiceModel.isComplete(modelDir.absolutePath.toPath(), model)) OfflineModelStatus.READY
        else OfflineModelStatus.MISSING
    )
    val status = statusFlow.asStateFlow()
    val isReady get() = statusFlow.value == OfflineModelStatus.READY && OfflineVoiceModel.isComplete(modelDir.absolutePath.toPath(), model)

    suspend fun download() = withContext(Dispatchers.IO) {
        runCatching {
            modelDir.mkdirs()
            val archive = File(modelDir, "model.tar.bz2.part")
            val connection = URL(model.url).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 15000; connection.readTimeout = 60000; connection.connect()
                check(connection.responseCode in 200..299) { "HTTP ${connection.responseCode}" }
                val total = connection.contentLengthLong.takeIf { it > 0 } ?: model.sizeBytes
                connection.inputStream.use { input -> archive.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024); var count: Long = 0
                    while (true) { val n = input.read(buffer); if (n < 0) break; output.write(buffer, 0, n); count += n; statusFlow.value = OfflineModelStatus.DOWNLOADING((count.toFloat() / total).coerceIn(0f, 1f)) }
                } }
            } finally { connection.disconnect() }
            statusFlow.value = OfflineModelStatus.VERIFYING
            val digest = MessageDigest.getInstance("SHA-256")
            archive.inputStream().use { input -> val buffer = ByteArray(64 * 1024); while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) } }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            check(hash == model.sha256) { "Model checksum mismatch" }
            val staging = File(modelDir, "${model.dirName}.extracting").apply { deleteRecursively(); mkdirs() }
            statusFlow.value = OfflineModelStatus.EXTRACTING
            TarArchiveInputStream(BZip2CompressorInputStream(archive.inputStream().buffered())).use { tar ->
                while (true) {
                    val entry = tar.nextTarEntry ?: break
                    val name = entry.name.replace('\\', '/')
                    check(!name.startsWith('/') && name.split('/').none { it == ".." }) { "Unsafe archive entry" }
                    val destination = File(staging, name).canonicalFile
                    check(destination.startsWith(staging.canonicalFile)) { "Unsafe archive path" }
                    if (entry.isDirectory) destination.mkdirs() else {
                        destination.parentFile?.mkdirs()
                        destination.outputStream().use { tar.copyTo(it) }
                    }
                }
            }
            val extracted = staging.resolve(model.dirName).takeIf { it.isDirectory } ?: staging
            val final = File(modelDir, model.dirName)
            final.deleteRecursively(); check(extracted.renameTo(final)) { "Unable to install model files" }
            staging.deleteRecursively(); archive.delete(); statusFlow.value = OfflineModelStatus.READY
        }.onFailure { statusFlow.value = OfflineModelStatus.ERROR(it.message ?: "Model download failed") }
    }

    fun delete() { modelDir.deleteRecursively(); statusFlow.value = OfflineModelStatus.MISSING }
}

fun isOnWifi(context: Context): Boolean {
    val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    val network = manager.activeNetwork ?: return false
    val caps = manager.getNetworkCapabilities(network) ?: return false
    return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
}
