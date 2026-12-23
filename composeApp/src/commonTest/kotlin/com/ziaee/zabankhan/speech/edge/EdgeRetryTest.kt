package com.ziaee.zabankhan.speech.edge

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class EdgeRetryTest {
    private class Client(http: HttpClient, val failures: Int, val message: String) : EdgeTtsClient(http) {
        var calls = 0
        override suspend fun request(text: String, voice: String, locale: String, ratePercent: Int): EdgeSpeech {
            if (calls++ < failures) throw IllegalStateException(message)
            return EdgeSpeech(byteArrayOf(1), listOf(Boundary(text, 0, 100, "SentenceBoundary")))
        }
    }

    private val http = HttpClient(MockEngine { error("Not used") })
    @AfterTest fun close() = http.close()

    @Test fun busyServiceIsAskedAgain() = runTest {
        val client = Client(http, failures = 3, message = "429 Too Many Requests")
        assertEquals(1, client.synthesize("Bonjour", "v", "fr-FR", 0).mp3.size)
        assertEquals(4, client.calls)
    }

    @Test fun givesUpAfterTheLastRetry() = runTest {
        val client = Client(http, failures = 9, message = "429 Too Many Requests")
        assertFailsWith<IllegalStateException> { client.synthesize("Bonjour", "v", "fr-FR", 0) }
        assertEquals(4, client.calls)
    }

    @Test fun offlineFailsAtOnce() = runTest {
        val client = Client(http, failures = 9, message = "Error Domain=NSURLErrorDomain Code=-1009")
        assertFailsWith<IllegalStateException> { client.synthesize("Bonjour", "v", "fr-FR", 0) }
        assertEquals(1, client.calls)
    }
}
