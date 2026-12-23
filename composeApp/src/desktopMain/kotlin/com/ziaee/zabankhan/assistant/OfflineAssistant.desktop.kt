package com.ziaee.zabankhan.assistant

import com.sun.management.OperatingSystemMXBean
import com.ziaee.zabankhan.data.DesktopDirs
import com.ziaee.zabankhan.data.DesktopOs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.addJsonObject
import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.lang.management.ManagementFactory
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
import java.util.HexFormat
import java.util.UUID
import kotlin.coroutines.resumeWithException

private const val GIB = 1024L * 1024 * 1024
private const val LOOPBACK = "127.0.0.1"

private data class Gguf(val model: OfflineModel, val sha256: String) {
    val filename get() = model.url.substringAfterLast('/')
}

private fun gguf(id: String, variant: String, size: Long, ram: Long, hash: String): Gguf {
    val name = "gemma-4-$variant-it"
    return Gguf(
        OfflineModel("gemma-4-$id", "Gemma 4 ${variant.substringBefore('-')}",
            "https://huggingface.co/ggml-org/$name-GGUF/resolve/main/$name-Q4_0.gguf", size, ram * GIB),
        hash,
    )
}

private val ggufModels = listOf(
    gguf("e2b", "E2B", 2841481184, 6, "8e30dff3ac4c8434c49a7036fa15564bdbb6044e42bf04550bf1a096ad7e6a52"),
    gguf("e4b", "E4B", 4590807392, 8, "a555b900214b477d8880e7832e0b8925e139b0159640036b09fe472b6f2097f2"),
    gguf("12b", "12B", 7219673216, 16, "3712b9bd32cae83a22f67ee7a4466d8d7a4f21646ac8a07d19bf9418e8767a70"),
    gguf("26b", "26B-A4B", 14618145824, 24, "d208665ab1cd3a69f7a9a4bc59430e8448c8093d9b06334f566ac59d6d504a03"),
    gguf("31b", "31B", 17992313088, 32, "031dc1c5fa9c5a0abbf3c39c5173fb2af65f5ac2dc2a090268561d3c72dcd834"),
)

/** Prints for example "glibc 2.31"; null where the command does not exist. */
private fun systemGlibc(): String? = runCatching {
    ProcessBuilder("getconf", "GNU_LIBC_VERSION").start().inputStream.bufferedReader().use { it.readText() }
}.getOrNull()

/** The official Linux build of llama.cpp is made on Ubuntu 22.04, which has glibc 2.35. */
internal fun needsCompatLlama(glibc: String?): Boolean {
    val (major, minor) = Regex("""(\d+)\.(\d+)""").find(glibc.orEmpty())?.destructured ?: return false
    return major.toInt() * 1000 + minor.toInt() < 2035
}

private class DesktopOfflineAssistant : OfflineAssistant {
    override val models = ggufModels.map(Gguf::model)
    private val os = DesktopOs.current
    private val directory = DesktopDirs.data.resolve("assistant")
    private val executable = System.getProperty("compose.application.resources.dir")?.takeIf(String::isNotBlank)?.let {
        // A package without the compatible engine hides the assistant there, because the file is missing.
        if (os == DesktopOs.LINUX && needsCompatLlama(systemGlibc())) File(it).resolve("llama-compat/llama-server")
        else File(it).resolve("llama").resolve(if (os == DesktopOs.WINDOWS) "llama-server.exe" else "llama-server")
    }

    override val deviceRamBytes: Long = runCatching {
        ManagementFactory.getPlatformMXBean(OperatingSystemMXBean::class.java).totalMemorySize
    }.getOrDefault(0).coerceAtLeast(0).let { bytes ->
        // The shared settings screen also uses this value for its RAM gate.
        if (os == DesktopOs.MAC) bytes else (bytes + GIB - 1) / GIB * GIB
    }
    override val isSupported: Boolean
        get() = executable?.let { it.isFile && it.canExecute() } == true && models.any(::fits)

    private fun fits(model: OfflineModel) = model.minRamBytes <= deviceRamBytes
    private fun modelFile(gguf: Gguf) = directory.resolve(gguf.filename)
    private fun partFile(gguf: Gguf) = directory.resolve("${gguf.filename}.part")
    private fun ready(gguf: Gguf) = modelFile(gguf).let { it.isFile && it.length() == gguf.model.sizeBytes }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val states = MutableStateFlow(ggufModels.associate {
        it.model.id to if (ready(it)) AssistantState.Ready else AssistantState.NotInstalled
    })
    override val modelStates = states.asStateFlow()
    private val active = MutableStateFlow(selectActive())
    override val activeModel = active.asStateFlow()
    override val state = combine(modelStates, activeModel, ::displayState)
        .stateIn(scope, SharingStarted.Eagerly, displayState(states.value, active.value))

    private fun selectActive() = models.filter { fits(it) && states.value[it.id] == AssistantState.Ready }
        .maxByOrNull(OfflineModel::sizeBytes)

    private fun displayState(states: Map<String, AssistantState>, active: OfflineModel?): AssistantState =
        active?.let { states[it.id] } ?: states.values.firstOrNull { it is AssistantState.Downloading }
            ?: states[(recommendedModel ?: models.first()).id] ?: AssistantState.NotInstalled

    private val jobs = mutableMapOf<String, Job>()
    private val deleting = mutableSetOf<String>()

    private fun update(modelId: String, state: AssistantState) {
        states.value = states.value + (modelId to state)
        active.value = selectActive()
    }

    override fun download(modelId: String) {
        val gguf = ggufModels.firstOrNull { it.model.id == modelId && fits(it.model) } ?: return
        val model = gguf.model
        val file = modelFile(gguf)
        val part = partFile(gguf)
        synchronized(jobs) {
            if (modelId in deleting || states.value[modelId].let { it is AssistantState.Downloading || it == AssistantState.Ready }) return
            val previous = jobs[modelId]
            update(modelId, AssistantState.Downloading((part.length().toDouble() / model.sizeBytes).coerceIn(0.0, 1.0).toFloat()))
            startJob(modelId) {
                // A cancelled download still owns the .part file until its I/O ends.
                withContext(NonCancellable) { previous?.join() }
                val job = currentCoroutineContext().job
                try {
                    downloadDesktopModel(model.url, model.sizeBytes, gguf.sha256, part, file) { progress ->
                        synchronized(jobs) {
                            if (jobs[modelId] == job && job.isActive) {
                                update(modelId, AssistantState.Downloading(progress))
                            }
                        }
                    }
                    synchronized(jobs) {
                        if (jobs[modelId] == job) update(modelId, AssistantState.Ready)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    synchronized(jobs) {
                        if (jobs[modelId] == job && job.isActive) {
                            update(modelId, AssistantState.Error(e.message ?: "Model download failed"))
                        }
                    }
                }
            }
        }
    }

    override fun cancelDownload(modelId: String) {
        synchronized(jobs) {
            if (modelId in deleting || states.value[modelId] !is AssistantState.Downloading) return
            jobs[modelId]?.cancel()
            update(modelId, AssistantState.NotInstalled)
        }
    }

    override fun delete(modelId: String) {
        val gguf = ggufModels.firstOrNull { it.model.id == modelId } ?: return
        synchronized(jobs) {
            if (!deleting.add(modelId)) return
            val previous = jobs[modelId]
            update(modelId, AssistantState.NotInstalled)
            startJob(modelId) {
                previous?.cancel()
                previous?.join()
                try {
                    serverMutex.withLock {
                        if (server?.modelId == modelId) stopServer()
                        Files.deleteIfExists(modelFile(gguf).toPath())
                        Files.deleteIfExists(partFile(gguf).toPath())
                    }
                } catch (e: Exception) {
                    synchronized(jobs) { update(modelId, AssistantState.Error(e.message ?: "Unable to delete model")) }
                }
            }
        }
    }

    // Register the job before it can publish state, and keep it registered until it releases the files.
    private fun startJob(modelId: String, work: suspend () -> Unit) {
        val job = scope.launch(start = CoroutineStart.LAZY) { work() }
        jobs[modelId] = job
        job.invokeOnCompletion {
            synchronized(jobs) {
                if (jobs[modelId] == job) {
                    jobs.remove(modelId)
                    deleting.remove(modelId)
                }
            }
        }
        job.start()
    }

    private data class Server(val modelId: String, val process: Process, val base: URI, val key: String)

    private val serverMutex = Mutex()
    private val processLock = Any()
    private var shuttingDown = false
    @Volatile private var server: Server? = null
    private var idleJob: Job? = null
    private val localHttp = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY)
        .connectTimeout(Duration.ofSeconds(2)).build()

    init {
        Runtime.getRuntime().addShutdownHook(Thread({
            synchronized(processLock) {
                shuttingDown = true
                stopServer()
            }
        }, "zabankhan-llama-shutdown"))
    }

    override fun ask(prompt: String): Flow<String> = flow {
        serverMutex.withLock {
            check(isSupported) { "Offline assistant requires a compatible llama-server and enough RAM" }
            val model = activeModel.value ?: error("Offline assistant model is not installed")
            val gguf = ggufModels.first { it.model == model }
            check(ready(gguf)) { "Offline assistant model is not installed" }
            idleJob?.cancel()
            val current = loadServer(gguf)
            try {
                emitAll(streamDesktopAnswer(localHttp, current.base.resolve("/v1/chat/completions"), current.key, prompt))
            } finally {
                idleJob = scope.launch {
                    delay(10 * 60 * 1000L)
                    serverMutex.withLock { stopServer() }
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun loadServer(gguf: Gguf): Server {
        server?.takeIf { it.modelId == gguf.model.id && it.process.isAlive }?.let { return it }
        stopServer()
        return try {
            startServer(gguf, cpuOnly = false)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            startServer(gguf, cpuOnly = true)
        }
    }

    private suspend fun startServer(gguf: Gguf, cpuOnly: Boolean): Server {
        val port = ServerSocket(0, 1, InetAddress.getByName(LOOPBACK)).use { it.localPort }
        val binary = checkNotNull(executable)
        val args = mutableListOf(
            binary.absolutePath, "-m", modelFile(gguf).absolutePath, "--host", LOOPBACK, "--port", port.toString(),
            "--ctx-size", "8192", "--parallel", "1", "--jinja", "--reasoning", "off",
            "--reasoning-budget", "0", "--reasoning-format", "deepseek", "--no-webui",
        )
        if (cpuOnly) args.addAll(listOf("-ngl", "0"))
        val key = UUID.randomUUID().toString()
        val base = URI("http://$LOOPBACK:$port")
        val candidate = synchronized(processLock) {
            check(!shuttingDown)
            val process = ProcessBuilder(args).directory(binary.parentFile)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .apply { environment()["LLAMA_API_KEY"] = key }
                .start()
            Server(gguf.model.id, process, base, key).also { server = it }
        }
        try {
            val health = HttpRequest.newBuilder(base.resolve("/health")).timeout(Duration.ofSeconds(2))
                .header("Authorization", "Bearer $key").build()
            val healthy = withTimeoutOrNull(120_000L) {
                while (candidate.process.isAlive) {
                    val status = try {
                        runInterruptible { localHttp.send(health, HttpResponse.BodyHandlers.discarding()).statusCode() }
                    } catch (_: java.io.IOException) {
                        0
                    }
                    if (status == 200 && candidate.process.isAlive) return@withTimeoutOrNull true
                    delay(250)
                }
                false
            }
            check(healthy == true) { "llama-server failed to start" }
            return candidate
        } catch (e: Exception) {
            stopServer()
            throw e
        }
    }

    private fun stopServer() {
        synchronized(processLock) {
            server?.process?.let { process ->
                if (process.isAlive) process.destroyForcibly().waitFor()
            }
            server = null
        }
    }
}

private val downloadHttp by lazy {
    HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15))
        .followRedirects(HttpClient.Redirect.NORMAL).build()
}

internal suspend fun downloadDesktopModel(
    url: String,
    size: Long,
    sha256: String,
    part: File,
    file: File,
    progress: (Float) -> Unit,
) {
    val directory = checkNotNull(file.parentFile)
    check(directory.isDirectory || directory.mkdirs() || directory.isDirectory) { "Unable to create model directory" }
    var offset = part.length()
    val buffer = ByteArray(256 * 1024)
    while (true) {
        check(directory.usableSpace >= (size - offset).coerceAtLeast(0)) { "Not enough disk space for model" }
        val request = HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(60))
            .header("Accept-Encoding", "identity")
            .apply { if (offset > 0) header("Range", "bytes=$offset-") }.build()
        val response = downloadHttp.openStream(request)
        val status = response.statusCode()
        response.body().use { input ->
            if (status == 416 && offset > 0) {
                Files.deleteIfExists(part.toPath())
                offset = 0
                progress(0f)
                return@use
            }
            check(status == 200 || status == 206) { "HTTP $status" }
            if (status == 206) {
                check(response.headers().firstValue("Content-Range").orElse("") == "bytes $offset-${size - 1}/$size") {
                    "Unexpected model download range"
                }
            } else {
                offset = 0
                check(directory.usableSpace + part.length() >= size) { "Not enough disk space for model" }
            }
            RandomAccessFile(part, "rw").use { output ->
                output.setLength(offset)
                output.seek(offset)
                var total = offset
                var shown = -1
                while (true) {
                    val count = withTimeoutOrNull(60_000L) { input.readCancellable { input.read(buffer) } }
                        ?: error("Model download timed out")
                    if (count < 0) break
                    check(total + count <= size) { "Unexpected model download size" }
                    output.write(buffer, 0, count)
                    total += count
                    val step = (total * 1000 / size).toInt()
                    if (step != shown) {
                        shown = step
                        progress(step / 1000f)
                    }
                }
            }
        }
        if (status != 416) break
    }
    check(part.length() == size) { "Downloaded model is incomplete" }
    val digest = MessageDigest.getInstance("SHA-256")
    part.inputStream().use { input ->
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = input.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    if (!HexFormat.of().formatHex(digest.digest()).equals(sha256, ignoreCase = true)) {
        Files.deleteIfExists(part.toPath())
        error("Model SHA-256 mismatch")
    }
    currentCoroutineContext().ensureActive()
    Files.move(part.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
}

internal fun streamDesktopAnswer(client: HttpClient, endpoint: URI, key: String, prompt: String): Flow<String> = flow {
    val payload = buildJsonObject {
        put("stream", true)
        put("temperature", 0.3)
        putJsonArray("messages") {
            addJsonObject {
                put("role", "user")
                put("content", prompt)
            }
        }
    }
    val request = HttpRequest.newBuilder(endpoint).header("Authorization", "Bearer $key")
        .header("Content-Type", "application/json").header("Accept", "text/event-stream")
        .POST(HttpRequest.BodyPublishers.ofString(payload.toString())).build()
    val response = client.openStream(request)
    val input = response.body()
    input.bufferedReader(Charsets.UTF_8).use { reader ->
        check(response.statusCode() in 200..299) { "llama-server returned HTTP ${response.statusCode()}" }
        val event = mutableListOf<String>()
        while (true) {
            val line = input.readCancellable(reader::readLine)
            if (line == null || line.isEmpty()) {
                val data = event.joinToString("\n")
                if (data == "[DONE]") break
                if (data.isNotEmpty()) answerDelta(data)?.let { emit(it) }
                event.clear()
                if (line == null) break
            } else if (line == "data" || line.startsWith("data:")) {
                event += line.substringAfter(':', "").removePrefix(" ")
            }
        }
    }
}.flowOn(Dispatchers.IO)

private fun answerDelta(data: String): String? {
    val event = Json.parseToJsonElement(data) as? JsonObject ?: return null
    check("error" !in event) { "llama-server could not generate an answer" }
    val choice = (event["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
    val delta = choice?.get("delta") as? JsonObject
    return (delta?.get("content") as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)
        ?.contentOrNull?.takeIf(String::isNotEmpty)
}

private suspend fun HttpClient.openStream(request: HttpRequest): HttpResponse<InputStream> =
    suspendCancellableCoroutine { continuation ->
        val response = sendAsync(request, HttpResponse.BodyHandlers.ofInputStream())
        continuation.invokeOnCancellation { response.cancel(true) }
        response.whenComplete { value, error ->
            if (error != null) continuation.resumeWithException(error)
            else continuation.resume(value) { _, undelivered, _ -> runCatching { undelivered.body().close() } }
        }
    }

// HttpClient's streaming body retries interrupted reads. Closing it cancels the subscription and wakes the reader.
private suspend fun <T> InputStream.readCancellable(read: () -> T): T = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { runCatching { close() } }
    if (continuation.isActive) continuation.resumeWith(runCatching(read))
}

private val assistant by lazy { DesktopOfflineAssistant() }
actual fun createOfflineAssistant(): OfflineAssistant = assistant
