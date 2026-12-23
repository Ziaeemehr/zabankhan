package com.ziaee.zabankhan.speech.offline

import android.content.Context
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.lang.splitSentences
import com.ziaee.zabankhan.speech.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import okio.Path.Companion.toPath
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger

class OfflineTtsEngine(private val context: Context, private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) : Tts {
    private val player = createAudioPlayer()
    private val range = MutableStateFlow<IntRange?>(null)
    private val speaking = MutableStateFlow(false)
    private val status = MutableStateFlow(SpeechAudioStatus.IDLE)
    private val progress = MutableStateFlow<Float?>(null)
    override val speakingRange = range.asStateFlow()
    override val isSpeaking = speaking.asStateFlow()
    override val audioStatus = status.asStateFlow()
    override val synthesisProgress = progress.asStateFlow()
    private val generation = AtomicInteger()
    private var job: Job? = null
    private val engines = mutableMapOf<String, OfflineTts>()
    private val cacheDir = File(context.cacheDir, "offline_tts")

    override fun voices(langCode: String): List<TtsVoice> {
        val model = Languages.byCode(offlineTtsBaseCode(langCode))?.offlineTtsModel ?: return emptyList()
        return listOf(TtsVoice(model.voiceId, model.voiceLabel))
    }
    override fun setVoice(id: String?) {}
    override suspend fun prepare(text: String, langCode: String, rate: Float): Result<Unit> = runCatching { withContext(Dispatchers.Default) { load(langCode, rate) } }
    override fun speak(text: String, langCode: String, rate: Float, onError: () -> Unit, onDone: () -> Unit) {
        stop(); val token = generation.get(); status.value = SpeechAudioStatus.PREPARING
        job = scope.launch {
            speaking.value = true
            try {
                val sentences = if (offlineTtsBaseCode(langCode) == Languages.GERMAN.code) {
                    splitSentences(text, Languages.GERMAN)
                } else splitSentences(text)
                require(sentences.isNotEmpty()) { "No text to speak" }
                val tts = withContext(Dispatchers.Default) { load(langCode) }
                cacheDir.mkdirs()
                for ((index, sentence) in sentences.withIndex()) {
                    ensureActive(); if (token != generation.get()) return@launch
                    val wav = withContext(Dispatchers.Default) {
                        val output = tts.generate(text.substring(sentence.first, sentence.last + 1), sid = 0, speed = rate.coerceIn(.5f, 2f))
                        val file = File(cacheDir, "$token-$index.wav")
                        writeWav(file, output.samples, output.sampleRate); file
                    }
                    if (index == 0) status.value = SpeechAudioStatus.READY
                    range.value = sentence
                    player.play(wav.absolutePath)
                    range.value = null
                }
                if (token == generation.get()) onDone()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { status.value = SpeechAudioStatus.ERROR; onError() }
            finally { if (token == generation.get()) { speaking.value = false; range.value = null; progress.value = null; cacheDir.listFiles()?.filter { it.name.startsWith("$token-") }?.forEach(File::delete) } }
        }
    }
    override fun pause(): Boolean {
        if (!speaking.value || !player.pause()) return false
        speaking.value = false
        return true
    }
    override fun resume(): Boolean {
        if (!player.resume()) return false
        speaking.value = true
        return true
    }
    override fun stop() { generation.incrementAndGet(); job?.cancel(); job = null; player.stop(); speaking.value = false; range.value = null; progress.value = null; cacheDir.listFiles()?.forEach(File::delete) }
    fun release() {
        stop()
        synchronized(engines) {
            engines.values.forEach { it.release() }
            engines.clear()
        }
    }

    private fun load(langCode: String, rate: Float = 1f): OfflineTts = synchronized(engines) {
        val code = offlineTtsBaseCode(langCode)
        val store = OfflineModelStore.get(context, code)
        check(store.isReady) { "Offline voice model for language $langCode is not installed" }
        engines.getOrPut(code) {
            val p = OfflineVoiceModel.paths(store.modelDir.absolutePath.toPath(), store.model)
            val vits = OfflineTtsVitsModelConfig(p.model.toString(), "", p.tokens.toString(), p.dataDir.toString(), "", 0.667f, 0.8f, 1f / rate.coerceIn(.5f, 2f))
            val config = OfflineTtsConfig(OfflineTtsModelConfig(vits = vits, numThreads = 2, provider = "cpu"))
            OfflineTts(null, config)
        }
    }

    private fun writeWav(file: File, samples: FloatArray, sampleRate: Int) {
        val pcm = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach { pcm.putShort((it.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()) }
        FileOutputStream(file).use { out ->
            val dataSize = pcm.position()
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray()); header.putInt(36 + dataSize); header.put("WAVEfmt ".toByteArray()); header.putInt(16); header.putShort(1); header.putShort(1); header.putInt(sampleRate); header.putInt(sampleRate * 2); header.putShort(2); header.putShort(16); header.put("data".toByteArray()); header.putInt(dataSize)
            out.write(header.array()); out.write(pcm.array(), 0, dataSize)
        }
    }
}
