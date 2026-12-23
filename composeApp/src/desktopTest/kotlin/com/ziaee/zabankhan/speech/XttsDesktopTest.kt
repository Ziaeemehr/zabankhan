package com.ziaee.zabankhan.speech

import com.sun.net.httpserver.HttpServer
import com.ziaee.zabankhan.data.DesktopOs
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.speech.edge.EdgeProtocol
import com.ziaee.zabankhan.speech.local.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.*
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

class XttsDesktopTest {
    @Test
    fun requestsOrderedChunksAndReusesAudioFromDisk() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val cache = Files.createTempDirectory("xtts-audio-test").toFile()
        val requests = CopyOnWriteArrayList<Pair<String?, JsonObject>>()
        val speakerToken = CompletableDeferred<String?>()
        val secondRequest = CompletableDeferred<Unit>()
        val count = AtomicInteger()
        server.createContext("/tts/speakers") { exchange ->
            speakerToken.complete(exchange.requestHeaders.getFirst("X-Token"))
            val body = """["Other","Ana Florence"]""".encodeToByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.createContext("/tts/synthesize") { exchange ->
            val body = exchange.requestBody.bufferedReader().use { Json.parseToJsonElement(it.readText()).jsonObject }
            requests += exchange.requestHeaders.getFirst("X-Token") to body
            if (count.incrementAndGet() == 2) secondRequest.complete(Unit)
            val payload = """{"audio_b64":"AQID"}""".encodeToByteArray()
            exchange.sendResponseHeaders(200, payload.size.toLong())
            exchange.responseBody.use { it.write(payload) }
        }
        server.start()
        try {
            val url = "http://127.0.0.1:${server.address.port}/tts"
            val names = XttsClient.remote(url, "test-key").speakers()
            assertEquals("test-key", speakerToken.await())
            val prefs = XttsSettings(remote = true, url = url, token = "test-key", server = XttsVoices(names = names))
            val text = "  ${"Une longue histoire ".repeat(8).trim()}. ${"Une autre histoire ".repeat(8).trim()}."
            val chunks = EdgeProtocol.chunks(text, Languages.FRENCH, 220)
            assertEquals(2, chunks.size)
            val ranges = mutableListOf<IntRange?>()
            val files = mutableListOf<File>()
            val played = CompletableDeferred<Unit>()
            val firstStarted = CompletableDeferred<Unit>()
            lateinit var engine: DesktopLocalTts
            val player = object : AudioPlayer {
                override val position = MutableStateFlow(0L)
                override fun stop() = Unit
                override suspend fun play(path: String) {
                    ranges += engine.speakingRange.value
                    files += File(path)
                    if (files.size == 1) {
                        firstStarted.complete(Unit)
                        played.await()
                    }
                }
            }

            engine = DesktopLocalTts(this, player, { prefs }, { cache })
            val first = CompletableDeferred<Boolean>()
            engine.speak(text, Languages.FRENCH.code, 1.25f, { first.complete(false) }, { first.complete(true) })
            try {
                withTimeout(5_000) {
                    firstStarted.await()
                    secondRequest.await()
                }
            } finally {
                played.complete(Unit)
            }
            assertTrue(withTimeout(5_000) { first.await() })
            assertEquals(chunks.map { it.start until (it.start + it.text.length) }, ranges.filterNotNull())
            assertEquals(chunks.map { it.text }, requests.map { it.second.getValue("text").jsonPrimitive.content })
            requests.forEach { (header, body) ->
                assertEquals("test-key", header)
                assertEquals("Ana Florence", body.getValue("speaker").jsonPrimitive.content)
                assertEquals(Languages.FRENCH.code, body.getValue("language").jsonPrimitive.content)
                assertEquals(25, body.getValue("rate_percent").jsonPrimitive.int)
            }
            assertTrue(files.all { it.extension == "mp3" && it.readBytes().contentEquals(byteArrayOf(1, 2, 3)) })
            engine = DesktopLocalTts(this, player, { prefs }, { cache })
            val second = CompletableDeferred<Boolean>()
            engine.speak(text, Languages.FRENCH.code, 1.25f, { second.complete(false) }, { second.complete(true) })
            assertTrue(withTimeout(5_000) { second.await() })
            assertEquals(2, requests.size)
            assertEquals(4, files.size)
        } finally {
            server.stop(0)
            cache.deleteRecursively()
        }
    }

    @Test
    fun httpErrorCallsOnError() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val cache = Files.createTempDirectory("xtts-error-test").toFile()
        server.createContext("/synthesize") {
            it.requestBody.close()
            it.sendResponseHeaders(503, -1)
            it.close()
        }
        server.start()
        try {
            val prefs = XttsSettings(remote = true, url = "http://127.0.0.1:${server.address.port}",
                server = XttsVoices(names = listOf("Speaker")))
            val player = object : AudioPlayer {
                override val position = MutableStateFlow(0L)
                override fun stop() = Unit
                override suspend fun play(path: String) = error("Unexpected playback")
            }
            val engine = DesktopLocalTts(this, player, { prefs }, { cache })
            val outcome = CompletableDeferred<Boolean>()
            engine.speak("Bonjour.", Languages.FRENCH.code, 1f, { outcome.complete(false) }, { outcome.complete(true) })
            assertFalse(withTimeout(5_000) { outcome.await() })
            assertEquals(SpeechAudioStatus.ERROR, engine.audioStatus.value)
            assertFalse(engine.isSpeaking.value)
            assertNull(engine.speakingRange.value)
        } finally {
            server.stop(0)
            cache.deleteRecursively()
        }
    }

    @Test
    fun constructsInstallCommandsPerPlatform() {
        val directory = File("xtts test").absoluteFile
        val mac = assertNotNull(xttsInstallPlan(DesktopOs.MAC, arm64 = true, nvidia = false, directory))
        val win = assertNotNull(xttsInstallPlan(DesktopOs.WINDOWS, arm64 = false, nvidia = true, directory))
        val linux = assertNotNull(xttsInstallPlan(DesktopOs.LINUX, arm64 = false, nvidia = false, directory))
        val linuxArm = assertNotNull(xttsInstallPlan(DesktopOs.LINUX, arm64 = true, nvidia = false, directory))
        assertNull(xttsInstallPlan(DesktopOs.MAC, arm64 = false, nvidia = false, directory))
        assertEquals("uv-aarch64-apple-darwin.tar.gz", mac.archive)
        assertEquals("uv-x86_64-pc-windows-msvc.zip", win.archive)
        assertEquals("uv-x86_64-unknown-linux-gnu.tar.gz", linux.archive)
        assertEquals("uv-aarch64-unknown-linux-gnu.tar.gz", linuxArm.archive)
        assertEquals(directory.resolve("env/Scripts/python.exe"), win.python)
        assertEquals(directory.resolve("env/bin/python"), mac.python)
        assertEquals(directory.resolve("uv.exe").absolutePath, win.venv.first())
        assertFalse(mac.packages.any { it.startsWith("--torch-backend") })
        assertTrue("--torch-backend=auto" in win.packages)
        val linuxGpu = assertNotNull(xttsInstallPlan(DesktopOs.LINUX, arm64 = false, nvidia = true, directory))
        assertTrue("--torch-backend=auto" in linuxGpu.packages)
        assertTrue("--torch-backend=cpu" in linux.packages)
        for (plan in listOf(mac, win, linux, linuxArm)) {
            assertEquals(listOf("venv", "--python", "3.12", directory.resolve("env").absolutePath), plan.venv.drop(1))
            assertEquals(listOf("pip", "install", "--python", plan.python.absolutePath), plan.packages.drop(1).take(4))
            assertEquals(listOf("coqui-tts==0.27.5", "torch==2.14.1", "torchaudio==2.11.0", "transformers==4.57.6",
                "numpy==2.5.3", "six==1.17.0"), plan.packages.takeLast(6))
            assertTrue(Regex("[0-9a-f]{64}").matches(plan.sha256))
        }
    }
}
