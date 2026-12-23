package com.ziaee.zabankhan.speech.local

import com.ziaee.zabankhan.data.DesktopDirs
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Duration
import java.util.Base64
import java.util.HexFormat
import java.util.Properties
import java.util.UUID

internal data class XttsVoices(val speaker: String = "", val names: List<String> = emptyList()) {
    val selected get() = speaker.takeIf { it in names }
        ?: "Ana Florence".takeIf { it in names } ?: names.firstOrNull()
}

internal data class XttsSettings(
    val remote: Boolean = !XttsInstall.supported,
    val url: String = "",
    val token: String = "",
    val computer: XttsVoices = XttsVoices(),
    val server: XttsVoices = XttsVoices(),
) {
    val voices get() = if (remote) server else computer
    fun withVoices(voices: XttsVoices) = if (remote) copy(server = voices) else copy(computer = voices)
    fun sameSource(other: XttsSettings) = remote == other.remote && (!remote || (url == other.url && token == other.token))
}

internal object XttsPrefs {
    private val file = DesktopDirs.data.resolve("xtts.properties")
    private val state = MutableStateFlow(read())
    val settings = state.asStateFlow()

    private fun read(): XttsSettings = runCatching {
        val props = Properties()
        if (file.isFile) file.inputStream().use { props.load(it) }
        fun voices(prefix: String) = XttsVoices(
            props.getProperty("$prefix.speaker", ""),
            props.getProperty("$prefix.speakers")?.let(::parseXttsSpeakers).orEmpty(),
        )
        XttsSettings(
            !XttsInstall.supported || props.getProperty("source") == "server",
            props.getProperty("url", ""), props.getProperty("token", ""), voices("computer"), voices("server"),
        )
    }.getOrElse { XttsSettings() }

    @Synchronized
    fun update(transform: (XttsSettings) -> XttsSettings) {
        val before = settings.value
        val after = transform(before)
        if (before == after) return
        val props = Properties().apply {
            setProperty("source", if (after.remote) "server" else "computer")
            setProperty("url", after.url)
            setProperty("token", after.token)
            fun writeVoices(prefix: String, voices: XttsVoices) {
                setProperty("$prefix.speaker", voices.speaker)
                setProperty("$prefix.speakers", JsonArray(voices.names.map(::JsonPrimitive)).toString())
            }
            writeVoices("computer", after.computer)
            writeVoices("server", after.server)
        }
        writeXttsFile(file) { temp -> temp.outputStream().use { props.store(it, null) } }
        state.value = after
    }
}

private fun parseXttsSpeakers(body: String): List<String> =
    Json.parseToJsonElement(body).jsonArray.map { it.jsonPrimitive.content }.filter(String::isNotBlank).distinct()

internal fun moveXttsFile(from: File, to: File) {
    Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
}

internal fun writeXttsFile(file: File, write: (File) -> Unit) {
    Files.createDirectories(file.parentFile.toPath())
    val temp = Files.createTempFile(file.parentFile.toPath(), ".xtts-", ".part").toFile()
    try {
        write(temp)
        moveXttsFile(temp, file)
    } finally {
        temp.delete()
    }
}

private val externalHttp = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build()
private val loopbackHttp = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY)
    .connectTimeout(Duration.ofSeconds(2)).build()

internal class XttsClient private constructor(private val base: URI, private val token: String, private val local: Boolean) {
    companion object {
        fun remote(url: String, token: String): XttsClient {
            val base = URI(url.trim().trimEnd('/'))
            require((base.scheme.equals("http", true) || base.scheme.equals("https", true)) &&
                base.host != null && base.rawUserInfo == null && base.rawQuery == null && base.rawFragment == null
            ) { "Enter an HTTP or HTTPS XTTS server address" }
            return XttsClient(base, token.trim(), false)
        }

        fun loopback(port: Int, key: String) = XttsClient(URI("http://127.0.0.1:$port"), key, true)
    }

    private suspend fun request(path: String, timeoutSeconds: Long, body: String? = null): HttpResponse<ByteArray> {
        val request = HttpRequest.newBuilder(URI("$base/$path")).timeout(Duration.ofSeconds(timeoutSeconds)).apply {
            if (token.isNotEmpty()) header("X-Token", token)
            if (body != null) header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body))
        }.build()
        return runInterruptible(Dispatchers.IO) {
            (if (local) loopbackHttp else externalHttp).send(request, HttpResponse.BodyHandlers.ofByteArray())
        }
    }

    suspend fun healthy(): Boolean = try {
        val reply = request("health", 2)
        reply.statusCode() == 200 && reply.body().decodeToString() == """{"ok":true}"""
    } catch (_: IOException) {
        false
    }

    suspend fun speakers(): List<String> {
        val response = request("speakers", 5)
        check(response.statusCode() in 200..299) { "XTTS speakers returned HTTP ${response.statusCode()}" }
        return parseXttsSpeakers(response.body().decodeToString())
    }

    suspend fun synthesize(text: String, speaker: String, rate: Int, language: String): ByteArray {
        val body = buildJsonObject {
            put("text", text)
            put("speaker", speaker)
            put("rate_percent", rate)
            put("language", language)
        }
        val response = request("synthesize", 180, body.toString())
        check(response.statusCode() in 200..299) { "XTTS synthesis returned HTTP ${response.statusCode()}" }
        return if (local) {
            val bytes = response.body()
            check(bytes.size > 44 && bytes.decodeToString(0, 4) == "RIFF" && bytes.decodeToString(8, 12) == "WAVE") {
                "XTTS returned invalid WAV audio"
            }
            bytes
        } else {
            val encoded = Json.parseToJsonElement(response.body().decodeToString()).jsonObject.getValue("audio_b64")
            Base64.getMimeDecoder().decode(encoded.jsonPrimitive.content).also { check(it.isNotEmpty()) { "XTTS returned empty audio" } }
        }
    }
}

internal object XttsServer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val processLock = Any()
    private data class Server(val process: Process, val client: XttsClient, var ready: Boolean = false)
    private var server: Server? = null
    private var idle: Job? = null
    private var shuttingDown = false

    init {
        Runtime.getRuntime().addShutdownHook(Thread({
            synchronized(processLock) {
                shuttingDown = true
                stopLocked()
            }
        }, "zabankhan-xtts-shutdown"))
    }

    val ready: Boolean get() = synchronized(processLock) { server?.let { it.ready && it.process.isAlive } == true }

    suspend fun <T> use(block: suspend (XttsClient) -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            idle?.cancel()
            try {
                block(load())
            } finally {
                idle = scope.launch {
                    delay(10 * 60 * 1000L)
                    mutex.withLock { synchronized(processLock) { stopLocked() } }
                }
            }
        }
    }

    suspend fun stopAndWait() {
        synchronized(processLock) { stopLocked() }
        mutex.withLock { idle?.cancel() }
    }

    private suspend fun load(): XttsClient {
        val candidate = synchronized(processLock) {
            check(!shuttingDown && XttsInstall.state.value == XttsInstallState.Ready) { "XTTS is not installed" }
            server?.takeIf { it.process.isAlive } ?: startLocked()
        }
        if (!candidate.ready) {
            val ready = withTimeoutOrNull(90 * 60 * 1000L) { // Also covers a model that has to be downloaded again.
                while (candidate.process.isAlive) {
                    if (candidate.client.healthy()) return@withTimeoutOrNull true
                    delay(500)
                }
                false
            }
            if (ready != true) {
                synchronized(processLock) { if (server === candidate) stopLocked() }
                error("XTTS model failed to load")
            }
            candidate.ready = true
            runCatching {
                val speakers = candidate.client.speakers()
                XttsPrefs.update { it.copy(computer = it.computer.copy(names = speakers)) }
            }.onFailure { if (it is CancellationException) throw it }
        }
        return candidate.client
    }

    private fun startLocked(): Server {
        val port = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        val key = UUID.randomUUID().toString()
        val directory = XttsInstall.directory
        val script = XttsInstall.writeServerScript()
        val process = ProcessBuilder(XttsInstall.python.absolutePath, "-u", script.absolutePath, port.toString())
            .directory(directory).redirectErrorStream(true).redirectOutput(directory.resolve("server.log")).apply {
                environment()["XTTS_TOKEN"] = key
                environment()["TTS_HOME"] = XttsInstall.modelHome.absolutePath
            }.start()
        return Server(process, XttsClient.loopback(port, key)).also { server = it }
    }

    private fun stopLocked() {
        server?.process?.let { process ->
            runCatching { process.outputStream.close() }
            if (process.isAlive) process.destroyForcibly().waitFor()
        }
        server = null
    }
}

internal fun xttsAudioFile(
    cache: File, settings: XttsSettings, speaker: String, language: String, rate: Int, text: String,
): File {
    val source = if (settings.remote) "${settings.url.trim().trimEnd('/')}|${settings.token.trim()}" else "computer"
    val hash = MessageDigest.getInstance("SHA-256").digest("$source|$speaker|$language|$rate|$text".encodeToByteArray())
    return cache.resolve("${HexFormat.of().formatHex(hash)}.${if (settings.remote) "mp3" else "wav"}")
}

internal fun trimXttsCache(directory: File) {
    val limit = 500L * 1024 * 1024
    var retained = 0L
    directory.listFiles().orEmpty().filter { it.isFile && it.extension in setOf("mp3", "wav") }
        .sortedByDescending(File::lastModified).forEach {
            retained += it.length()
            if (retained > limit) it.delete()
        }
}
