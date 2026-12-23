package com.ziaee.zabankhan.speech

import com.ziaee.zabankhan.data.DesktopOs
import com.ziaee.zabankhan.data.desktopExecutable
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.ln
import kotlin.math.roundToInt

private val deviceTts by lazy { ActivityTts(DesktopDeviceTts()) }
actual fun createDeviceTts(): Tts = deviceTts

private class DesktopDeviceTts : Tts {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    override val speakingRange = MutableStateFlow<IntRange?>(null)
    override val isSpeaking = MutableStateFlow(false)
    private var selectedVoice: String? = null
    private var job: Job? = null
    private data class Voice(val name: String, val language: String)

    private val espeak by lazy { desktopExecutable("espeak-ng") ?: desktopExecutable("espeak") }
    private val dispatcher by lazy { desktopExecutable("spd-say") }
    private val installedVoices by lazy {
        runCatching {
            when (DesktopOs.current) {
                DesktopOs.MAC -> output(listOf("/usr/bin/say", "-v", "?")).lineSequence().mapNotNull { line ->
                    val match = Regex("^(.+?)\\s+([a-z]{2,3}[_-][A-Z]{2})\\s+#").find(line) ?: return@mapNotNull null
                    Voice(match.groupValues[1].trim(), match.groupValues[2])
                }.toList()
                DesktopOs.WINDOWS -> output(powershell("""
                    foreach (${'$'}voice in ${'$'}synth.GetInstalledVoices()) {
                        if (${'$'}voice.Enabled) { [Console]::WriteLine(${'$'}voice.VoiceInfo.Name + [char]9 + ${'$'}voice.VoiceInfo.Culture.Name) }
                    }
                """)).lineSequence().mapNotNull { line ->
                    val fields = line.trim().split('\t')
                    if (fields.size != 2) null else Voice(fields[0], fields[1])
                }.toList()
                DesktopOs.LINUX -> if (espeak != null) {
                    output(listOf(requireNotNull(espeak).absolutePath, "--voices")).lineSequence().drop(1).mapNotNull {
                        val fields = it.trim().split(Regex("\\s+"))
                        if (fields.size < 5) null else Voice(fields[1], fields[1])
                    }.distinct().toList()
                } else dispatcher?.let { executable ->
                    output(listOf(executable.absolutePath, "--list-synthesis-voices")).lineSequence().mapNotNull {
                        val fields = it.trim().split(Regex("\\s+"))
                        if (fields.size < 2 || !fields[1].matches(Regex("[a-z]{2,3}([-_][A-Za-z]+)?"))) null
                        else Voice(fields[0], fields[1])
                    }.toList()
                }.orEmpty()
            }
        }.getOrDefault(emptyList())
    }

    private fun voicesFor(locale: String): List<Voice> {
        val requested = Locale.forLanguageTag(locale)
        return installedVoices.filter { Locale.forLanguageTag(it.language.replace('_', '-')).language == requested.language }
            .sortedByDescending { it.language.replace('_', '-').equals(locale, ignoreCase = true) }
    }
    override fun voices(langCode: String): List<TtsVoice> = voicesFor(learningSpeechLanguage(langCode).ttsLocale)
        .map { TtsVoice(it.name, it.name) }.distinctBy { it.id }

    override fun setVoice(id: String?) { selectedVoice = id }

    override fun speak(text: String, langCode: String, rate: Float, onError: () -> Unit, onDone: () -> Unit) {
        stop()
        isSpeaking.value = true
        val voiceId = selectedVoice
        job = scope.launch {
            val result = try {
                runInterruptible(Dispatchers.IO) {
                    val locale = learningSpeechLanguage(langCode).ttsLocale
                    val speed = rate.takeIf(Float::isFinite)?.coerceIn(.5f, 2f) ?: 1f
                    val available = voicesFor(locale)
                    val voice = available.find { it.name == voiceId } ?: available.firstOrNull()
                    speakWithSystem(text, locale, voice?.name, speed)
                }
                true
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { false }
            isSpeaking.value = false
            job = null
            if (result) onDone() else onError()
        }
    }

    override fun stop() {
        job?.cancel()
        job = null
        isSpeaking.value = false
    }

    private fun speakWithSystem(text: String, locale: String, voice: String?, rate: Float) {
        val command: List<String>
        val payload: String
        when (DesktopOs.current) {
            DesktopOs.MAC -> {
                requireNotNull(voice) { "No macOS voice for $locale" }
                command = listOf("/usr/bin/say", "-v", voice, "-r", (180 * rate).roundToInt().toString())
                payload = text
            }
            DesktopOs.WINDOWS -> {
                command = powershell("""
                    ${'$'}request = [Console]::In.ReadToEnd() | ConvertFrom-Json
                    if (${'$'}request.voice) { ${'$'}synth.SelectVoice(${'$'}request.voice) }
                    else { ${'$'}synth.SelectVoiceByHints([System.Speech.Synthesis.VoiceGender]::NotSet,
                        [System.Speech.Synthesis.VoiceAge]::NotSet, 0,
                        [System.Globalization.CultureInfo]::GetCultureInfo(${'$'}request.locale)) }
                    ${'$'}synth.Rate = ${'$'}request.rate
                    ${'$'}synth.Speak(${'$'}request.text)
                """)
                payload = JsonObject(mapOf(
                    "text" to JsonPrimitive(text), "locale" to JsonPrimitive(locale), "voice" to JsonPrimitive(voice),
                    "rate" to JsonPrimitive((ln(rate) / ln(2f) * 10).roundToInt()),
                )).toString()
            }
            DesktopOs.LINUX -> {
                val language = Locale.forLanguageTag(locale).language
                val speechDispatcher = dispatcher
                val synthesis = espeak
                command = when {
                    synthesis != null -> listOf(synthesis.absolutePath, "--stdin", "-v", voice ?: language, "-s",
                        (175 * rate).roundToInt().toString())
                    speechDispatcher != null -> buildList {
                        addAll(listOf(speechDispatcher.absolutePath, "--wait", "--pipe-mode", "--language", language,
                            "--rate", ((rate - 1f) * 100).roundToInt().toString()))
                        if (voice != null) addAll(listOf("--synthesis-voice", voice))
                    }
                    else -> throw UnsupportedOperationException("Install espeak-ng or speech-dispatcher for device speech.")
                }
                payload = if (synthesis != null) text else text.replace('\n', ' ').replace('\r', ' ') + "\n"
            }
        }
        val process = ProcessBuilder(command).redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        try {
            process.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(payload) }
            check(process.waitFor() == 0) { "Device speech failed" }
        } finally { if (process.isAlive) process.destroyForcibly() }
    }

    private fun output(command: List<String>): String {
        val file = File.createTempFile("zabankhan-voices-", ".txt")
        try {
            val process = ProcessBuilder(command).redirectOutput(file).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            try {
                process.outputStream.close()
                check(process.waitFor(5, TimeUnit.SECONDS) && process.exitValue() == 0)
                return file.readText()
            } finally { if (process.isAlive) process.destroyForcibly() }
        } finally { file.delete() }
    }

    private fun powershell(script: String): List<String> = listOf("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", """
        ${'$'}ErrorActionPreference = 'Stop'
        [Console]::InputEncoding = [System.Text.Encoding]::UTF8
        [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
        Add-Type -AssemblyName System.Speech
        ${'$'}synth = New-Object System.Speech.Synthesis.SpeechSynthesizer
        try { $script } finally { ${'$'}synth.Dispose() }
    """.trimIndent())
}
