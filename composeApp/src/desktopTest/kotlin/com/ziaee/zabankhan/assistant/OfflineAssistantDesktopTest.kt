package com.ziaee.zabankhan.assistant

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.net.InetSocketAddress
import java.net.URI
import java.net.http.HttpClient
import java.nio.file.Files
import java.security.MessageDigest
import java.util.HexFormat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OfflineAssistantDesktopTest {
    @Test
    fun chatEmitsOnlyAnswerDeltasAndStopsAtDone() = runBlocking {
        withServer { server, url ->
            val headers = CopyOnWriteArrayList<String>()
            server.createContext("/v1/chat/completions") { exchange ->
                headers += exchange.requestHeaders.getFirst("Authorization")
                exchange.requestBody.close()
                val sse = """
                    : keepalive

                    data: {"choices":[{"delta":{"reasoning_content":"private"}}]}

                    data: {"choices":[{"delta":
                    data: {"content":"Hello "}}]}

                    data: {"choices":[{"delta":{"content":"world"}}]}

                    data: [DONE]

                    data: {"choices":[{"delta":{"content":"ignored"}}]}
                """.trimIndent().toByteArray()
                exchange.responseHeaders.set("Content-Type", "text/event-stream")
                exchange.sendResponseHeaders(200, sse.size.toLong())
                exchange.responseBody.use { it.write(sse) }
            }
            val chat = streamDesktopAnswer(HttpClient.newHttpClient(), URI("$url/v1/chat/completions"), "test-key", "Hi")
            assertEquals(listOf("Hello ", "world"), chat.toList())
            assertEquals(listOf("Bearer test-key"), headers.toList())
        }
    }

    @Test
    fun cancellingChatReleasesAnOpenResponse() = runBlocking {
        withServer { server, url ->
            val release = CountDownLatch(1)
            server.createContext("/v1/chat/completions") { exchange ->
                exchange.requestBody.close()
                exchange.sendResponseHeaders(200, 0)
                exchange.responseBody.use { body ->
                    body.write("data: {\"choices\":[{\"delta\":{\"content\":\"first\"}}]}\n\n".toByteArray())
                    body.flush()
                    release.await(10, TimeUnit.SECONDS)
                }
            }
            val first = CompletableDeferred<String>()
            val collector = launch {
                streamDesktopAnswer(HttpClient.newHttpClient(), URI("$url/v1/chat/completions"), "test-key", "Hi")
                    .collect { first.complete(it) }
            }
            try {
                assertEquals("first", withTimeout(3_000) { first.await() })
                withTimeout(3_000) { collector.cancelAndJoin() }
            } finally {
                release.countDown()
            }
        }
    }

    @Test
    fun resumesPartialDownloadBeforeInstallingVerifiedFile() = runBlocking {
        checkDownload(partial = "abc", expectedRanges = listOf("bytes=3-")) { range ->
            assertEquals("bytes=3-", range)
            Reply(206, "def", "bytes 3-5/6")
        }
    }

    @Test
    fun restartsAfterRangeRejection() = runBlocking {
        checkDownload(partial = "excess!", expectedRanges = listOf("bytes=7-", null)) { range ->
            if (range == null) Reply(200, "abcdef") else Reply(416)
        }
    }

    @Test
    fun restartsWhenServerIgnoresRange() = runBlocking {
        checkDownload(partial = "old", expectedRanges = listOf("bytes=3-")) { Reply(200, "abcdef") }
    }

    @Test
    fun rejectsWrongHashAndDiscardsCorruptPartial() = runBlocking {
        withServer { server, url ->
            respond(server) { Reply(200, "ABCDEF") }
            withModelFiles { part, file ->
                val error = assertFailsWith<IllegalStateException> {
                    downloadDesktopModel("$url/model", 6, hash("abcdef"), part, file) {}
                }
                assertEquals("Model SHA-256 mismatch", error.message)
                assertFalse(part.exists())
                assertFalse(file.exists())
            }
        }
    }

    @Test
    fun failsBeforeConnectingWhenDiskSpaceIsInsufficient() = runBlocking {
        withModelFiles { part, file ->
            val error = assertFailsWith<IllegalStateException> {
                downloadDesktopModel("http://127.0.0.1:1/model", Long.MAX_VALUE, hash(""), part, file) {}
            }
            assertEquals("Not enough disk space for model", error.message)
            assertFalse(part.exists())
            assertFalse(file.exists())
        }
    }

    private suspend fun checkDownload(
        partial: String,
        expectedRanges: List<String?>,
        reply: (String?) -> Reply,
    ) = withServer { server, url ->
        val ranges = CopyOnWriteArrayList<String?>()
        respond(server) { range -> ranges.add(range); reply(range) }
        withModelFiles { part, file ->
            part.writeText(partial)
            downloadDesktopModel("$url/model", 6, hash("abcdef"), part, file) {}
            assertEquals("abcdef", file.readText())
            assertFalse(part.exists())
        }
        assertEquals(expectedRanges, ranges.toList())
    }

    private data class Reply(val status: Int, val body: String = "", val range: String? = null)

    private fun respond(server: HttpServer, response: (String?) -> Reply) {
        server.createContext("/model") { exchange ->
            val reply = response(exchange.requestHeaders.getFirst("Range"))
            reply.range?.let { exchange.responseHeaders.set("Content-Range", it) }
            val bytes = reply.body.toByteArray()
            exchange.sendResponseHeaders(reply.status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
    }

    private suspend fun withServer(block: suspend (HttpServer, String) -> Unit) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.start()
        try {
            block(server, "http://127.0.0.1:${server.address.port}")
        } finally {
            server.stop(0)
        }
    }

    private suspend fun withModelFiles(block: suspend (File, File) -> Unit) {
        val directory = Files.createTempDirectory("desktop-assistant-test").toFile()
        try {
            block(directory.resolve("model.gguf.part"), directory.resolve("model.gguf"))
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun hash(text: String): String =
        HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.toByteArray()))

    @Test fun olderLinuxUsesTheCompatibleEngine() {
        assertTrue(needsCompatLlama("glibc 2.31\n"))
        for (other in listOf("glibc 2.35\n", "glibc 2.39", "", null)) assertFalse(needsCompatLlama(other), "$other")
    }
}
