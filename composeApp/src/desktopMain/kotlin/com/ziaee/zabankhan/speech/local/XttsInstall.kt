package com.ziaee.zabankhan.speech.local

import com.ziaee.zabankhan.assistant.downloadDesktopModel
import com.ziaee.zabankhan.data.DesktopDirs
import com.ziaee.zabankhan.data.DesktopOs
import com.ziaee.zabankhan.data.desktopExecutable
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.File
import java.io.InputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.time.Duration
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

internal data class XttsInstallPlan(
    val archive: String,
    val sha256: String,
    val python: File,
    val venv: List<String>,
    val packages: List<String>,
)

internal fun xttsInstallPlan(os: DesktopOs, arm64: Boolean, nvidia: Boolean, directory: File): XttsInstallPlan? {
    val (target, sha256) = when (os) {
        DesktopOs.MAC -> if (arm64) "aarch64-apple-darwin.tar.gz" to
            "9f29a3f22aff771cb5695eb5e3f77e359177e6d09ea0278b0aa3928ec6b63fb1" else return null
        DesktopOs.WINDOWS -> if (!arm64) "x86_64-pc-windows-msvc.zip" to
            "4599e5fcab7f4eb1c1524c2ead0a95f825971b5d32015cdc22477193b4b7e27f" else return null
        DesktopOs.LINUX -> if (arm64) "aarch64-unknown-linux-gnu.tar.gz" to
            "8c02faed8eca1fba99194a9ee56c4795ff78d894bb28559cc2898257d7a88fef" else
            "x86_64-unknown-linux-gnu.tar.gz" to
            "5ef099434875a9c9178db4c6d058b829f9b0619aaf9258ee38dec848acc216b9"
    }
    val windows = os == DesktopOs.WINDOWS
    val uv = directory.resolve(if (windows) "uv.exe" else "uv").absolutePath
    val env = directory.resolve("env")
    val python = env.resolve(if (windows) "Scripts/python.exe" else "bin/python")
    val packages = buildList {
        addAll(listOf(uv, "pip", "install", "--python", python.absolutePath))
        if (os != DesktopOs.MAC) add(if (nvidia) "--torch-backend=auto" else "--torch-backend=cpu")
        addAll(listOf("coqui-tts==0.27.5", "torch==2.14.1", "torchaudio==2.11.0", "transformers==4.57.6", "numpy==2.5.3"))
        // Coqui imports six without declaring it as a dependency.
        add("six==1.17.0")
    }
    return XttsInstallPlan("uv-$target", sha256, python, listOf(uv, "venv", "--python", "3.12", env.absolutePath), packages)
}

internal enum class XttsInstallStep { DOWNLOAD, PYTHON, PACKAGES, MODEL, REMOVE }

internal sealed interface XttsInstallState {
    data object NotInstalled : XttsInstallState
    data class Installing(val step: XttsInstallStep, val output: String = "") : XttsInstallState
    data object Ready : XttsInstallState
    data class Error(val message: String, val removing: Boolean = false) : XttsInstallState
}

internal object XttsInstall {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val directory = DesktopDirs.data.resolve("xtts")
    private val marker = directory.resolve("installed")
    private val plan = xttsInstallPlan(
        DesktopOs.current, DesktopOs.isArm64, DesktopOs.current != DesktopOs.MAC && desktopExecutable("nvidia-smi") != null,
        directory,
    )?.takeIf { DesktopOs.isArm64 || System.getProperty("os.arch") in setOf("amd64", "x86_64") }
    val supported = plan != null
    val python get() = checkNotNull(plan).python
    private val mutableState = MutableStateFlow<XttsInstallState>(
        if (marker.isFile && plan?.python?.isFile == true) XttsInstallState.Ready else XttsInstallState.NotInstalled,
    )
    val state = mutableState.asStateFlow()
    private var job: Job? = null
    private var process: Process? = null
    private var shuttingDown = false

    init {
        Runtime.getRuntime().addShutdownHook(Thread({
            synchronized(this) {
                shuttingDown = true
                process?.let(::killInstallProcess)
            }
        }, "zabankhan-xtts-install-shutdown"))
    }

    @Synchronized
    fun install() {
        val plan = plan ?: return
        if (job != null || state.value == XttsInstallState.Ready) return
        launch(XttsInstallStep.DOWNLOAD) {
            Files.deleteIfExists(marker.toPath())
            val archive = directory.resolve(plan.archive)
            val url = "https://github.com/astral-sh/uv/releases/download/0.14.0/${plan.archive}"
            // The download helper validates ranges against the release's exact size.
            val size = runInterruptible {
                val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                    .followRedirects(HttpClient.Redirect.NORMAL).build()
                val response = http.send(
                    HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(20))
                        .method("HEAD", HttpRequest.BodyPublishers.noBody()).build(),
                    HttpResponse.BodyHandlers.discarding(),
                )
                check(response.statusCode() in 200..299) { "uv download returned HTTP ${response.statusCode()}" }
                response.headers().firstValueAsLong("Content-Length").orElseThrow { error("uv download has no size") }
            }
            downloadDesktopModel(url, size, plan.sha256, directory.resolve("${plan.archive}.part"), archive) {
                output(XttsInstallStep.DOWNLOAD, "${(it * 100).toInt()}%")
            }
            extractUv(archive, File(plan.venv.first()))
            Files.deleteIfExists(archive.toPath())
            check(directory.resolve("env").deleteRecursively()) { "Could not remove the incomplete XTTS environment" }
            runCommand(XttsInstallStep.PYTHON, plan.venv)
            runCommand(XttsInstallStep.PACKAGES, plan.packages)
            check(directory.resolve("uv-cache").deleteRecursively()) { "Could not remove the uv cache" }
            // Fetch the voice model now, with progress, so the first "listen" does not silently wait for it.
            runCommand(XttsInstallStep.MODEL, listOf(plan.python.absolutePath, "-u", writeServerScript().absolutePath, "--download"))
            currentCoroutineContext().ensureActive()
            Files.createFile(marker.toPath())
        }
    }

    @Synchronized
    fun cancel() {
        if ((state.value as? XttsInstallState.Installing)?.step != XttsInstallStep.REMOVE) job?.cancel()
    }

    @Synchronized
    fun uninstall() {
        if (job != null) return
        launch(XttsInstallStep.REMOVE) {
            Files.deleteIfExists(marker.toPath())
            XttsServer.stopAndWait()
            check(directory.deleteRecursively()) { "Could not remove XTTS" }
        }
    }

    private fun launch(step: XttsInstallStep, work: suspend () -> Unit) {
        output(step)
        val removing = step == XttsInstallStep.REMOVE
        val task = scope.async(start = CoroutineStart.LAZY) { work() }
        job = task
        task.invokeOnCompletion { error ->
            synchronized(this) {
                job = null
                mutableState.value = when {
                    error == null -> if (removing) XttsInstallState.NotInstalled else XttsInstallState.Ready
                    error is CancellationException -> if (marker.isFile) XttsInstallState.Ready else XttsInstallState.NotInstalled
                    else -> XttsInstallState.Error(error.message ?: error.javaClass.simpleName, removing)
                }
            }
        }
        task.start()
    }

    private fun output(step: XttsInstallStep, line: String = "") {
        mutableState.value = XttsInstallState.Installing(step, line)
    }

    fun writeServerScript(): File = directory.resolve("server.py").also { script ->
        checkNotNull(javaClass.getResourceAsStream("/xtts/server.py")) { "Missing XTTS server resource" }.use { input ->
            writeXttsFile(script) { file -> file.outputStream().use { input.copyTo(it) } }
        }
    }

    val modelHome: File get() = directory.resolve("models")

    private suspend fun runCommand(step: XttsInstallStep, args: List<String>) = supervisorScope {
        output(step)
        val child = synchronized(this@XttsInstall) {
            ensureActive()
            check(!shuttingDown)
            ProcessBuilder(args).directory(directory).redirectErrorStream(true).apply {
                environment()["UV_PYTHON_INSTALL_DIR"] = directory.resolve("python").absolutePath
                environment()["UV_CACHE_DIR"] = directory.resolve("uv-cache").absolutePath
                environment()["UV_PYTHON_PREFERENCE"] = "only-managed"
                environment()["UV_LINK_MODE"] = "copy"
                environment()["UV_NO_PROGRESS"] = "1"
                environment()["TTS_HOME"] = modelHome.absolutePath
            }.start().also { process = it }
        }
        var lastLine = ""
        val reader = launch(Dispatchers.IO) {
            child.inputStream.bufferedReader().useLines { lines ->
                lines.filter(String::isNotBlank).forEach { line ->
                    if (step != XttsInstallStep.MODEL) output(step, line)
                    else {
                        // Python prints library warnings between the progress bars: keep them for an error, show only the percent.
                        lastLine = line
                        Regex("""^\s*(\d+)%\|""").find(line)?.let { output(step, "${it.groupValues[1]}%") }
                    }
                }
            }
        }
        try {
            val exit = runInterruptible { child.waitFor() }
            reader.join()
            val latest = lastLine.ifBlank { (state.value as? XttsInstallState.Installing)?.output.orEmpty() }
            check(exit == 0) { "exit code $exit. $latest".trim() }
        } finally {
            synchronized(this@XttsInstall) {
                if (child.isAlive) killInstallProcess(child)
                process = null
            }
        }
    }

    private fun killInstallProcess(child: Process) {
        child.descendants().use { descendants -> descendants.forEach { it.destroyForcibly() } }
        child.destroyForcibly().waitFor()
    }
}

private fun extractUv(archive: File, binary: File) {
    val partial = binary.resolveSibling("${binary.name}.part")
    fun copy(input: InputStream) {
        partial.outputStream().use { input.copyTo(it) }
        check(partial.setExecutable(true) || partial.canExecute()) { "Could not make uv executable" }
        moveXttsFile(partial, binary)
    }
    try {
        if (archive.extension == "zip") {
            ZipInputStream(archive.inputStream().buffered()).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    if (!entry.isDirectory && entry.name.substringAfterLast('/') == binary.name) return copy(input)
                }
            }
        } else {
            TarArchiveInputStream(GZIPInputStream(archive.inputStream().buffered())).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    if (entry.isFile && entry.name.substringAfterLast('/') == binary.name) return copy(input)
                }
            }
        }
        error("uv executable is missing from the archive")
    } finally {
        partial.delete()
    }
}
