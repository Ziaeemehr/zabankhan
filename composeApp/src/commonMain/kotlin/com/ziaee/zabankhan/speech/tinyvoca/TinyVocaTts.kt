package com.ziaee.zabankhan.speech.tinyvoca

import com.ziaee.zabankhan.pdf.AppFiles
import com.ziaee.zabankhan.speech.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.ByteString.Companion.encodeUtf8
import okio.BufferedSink

class TinyVocaTts(private val scope:CoroutineScope, private val http:io.ktor.client.HttpClient, private val settings:com.ziaee.zabankhan.data.SettingsRepository):Tts {
    private val manager=TinyVocaModelManager(); private val player=createAudioPlayer(); private val guard=Mutex()
    private val range=MutableStateFlow<IntRange?>(null); private val speaking=MutableStateFlow(false); private val status=MutableStateFlow(SpeechAudioStatus.IDLE); private val progress=MutableStateFlow<Float?>(null)
    override val speakingRange=range.asStateFlow(); override val isSpeaking=speaking.asStateFlow(); override val audioStatus=status.asStateFlow(); override val synthesisProgress=progress.asStateFlow()
    private var job:Job?=null; private var generation=0; private var selected="0"
    init { scope.launch { settings.settings.collect { selected=it.ttsVoices["tinyvoca"]?.takeIf { id -> id=="0"||id=="1" } ?: "0" } } }
    override fun voices(langCode:String):List<TtsVoice> = if(manager.isInstalled() && tinyVocaSupported) listOf(TtsVoice("0","زن"),TtsVoice("1","مرد")) else emptyList()
    override fun setVoice(id:String?) { selected=id?.takeIf { it=="0"||it=="1" } ?: "0"; scope.launch { settings.setTtsVoice("tinyvoca",selected) } }
    override suspend fun prepare(text:String,langCode:String,rate:Float): Result<Unit> =
        runCatching { synthesize(text, rate, selected); Unit }
    override fun speak(text:String,langCode:String,rate:Float,onError:()->Unit,onDone:()->Unit) {
        stop(); val token=generation; val voice=selected; status.value=SpeechAudioStatus.PREPARING; speaking.value=true
        job=scope.launch { try { val file=withContext(Dispatchers.IO) { synthesize(text,rate,voice) }; if(token!=generation)return@launch; status.value=SpeechAudioStatus.READY; player.play(file) ; onDone() }
            catch(e:CancellationException){throw e} catch(e:Throwable){println("TinyVoca speak failed: $e"); status.value=SpeechAudioStatus.ERROR;onError()} finally {if(token==generation){speaking.value=false;range.value=null;progress.value=null}} }
    }
    override fun stop(){generation++;job?.cancel();job=null;player.stop();speaking.value=false;range.value=null;progress.value=null}
    private suspend fun synthesize(text:String,rate:Float,voice:String):String=guard.withLock {
        check(manager.isInstalled()) { "Tiny-voca model is not installed" }
        val key="$voice|${rate.coerceIn(.7f,1.4f)}|$text".encodeUtf8().sha256().hex(); val cache="${AppFiles.cacheDir}/tinyvoca/$key.wav".toPath(); val fs=FileSystem.SYSTEM
        if(fs.exists(cache)) return@withLock cache.toString()
        val runtime=createTinyVocaRuntime(manager.modelPath) ?: error("Tiny-voca is not supported on this platform")
        try {
            val output=mutableListOf<FloatArray>()
            for(sentence in TinyVocaFrontend.sentences(TinyVocaFrontend.finished(text))) {
                for(phones in TinyVocaFrontend.fit(sentence,{piece->TinyVocaFrontend.phonemize(piece){runtime.phonemize(it)} })) {
                    output+=runtime.infer(phones.ids,phones.stress,voice.toInt(),rate.coerceIn(.7f,1.4f))
                }
            }
            check(output.isNotEmpty()) { "Nothing to pronounce" }
            val length=output.sumOf { it.size }; val joined=FloatArray(length); var offset=0
            output.forEach { samples -> samples.copyInto(joined,offset); offset+=samples.size }
            val audio=TinyVocaFrontend.limitPeak(joined)
            fs.createDirectories(requireNotNull(cache.parent)); fs.write(cache){ writeWav(audio) }; cache.toString()
        } finally { runtime.close() }
    }
    private fun okio.BufferedSink.writeWav(samples:FloatArray) {
        val dataBytes=samples.size*2
        writeUtf8("RIFF"); writeIntLe(36+dataBytes); writeUtf8("WAVEfmt "); writeIntLe(16); writeShortLe(1); writeShortLe(1); writeIntLe(24000); writeIntLe(48000); writeShortLe(2); writeShortLe(16); writeUtf8("data"); writeIntLe(dataBytes)
        samples.forEach { val pcm=(it.coerceIn(-1f,1f)*32767f).toInt(); writeShortLe(pcm) }
    }
}
