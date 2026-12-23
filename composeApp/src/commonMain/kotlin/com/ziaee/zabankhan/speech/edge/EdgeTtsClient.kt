package com.ziaee.zabankhan.speech.edge

import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.*
import io.ktor.client.request.*
import io.ktor.websocket.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import okio.Buffer
import kotlin.time.Clock
import kotlin.uuid.Uuid
import kotlin.uuid.ExperimentalUuidApi

/** The service often answers "429 Too Many Requests" for a few seconds; without a retry the robotic device voice takes over. */
private val retryDelaysMs = listOf(700L, 1_500L, 3_000L)

private fun isOffline(error: Throwable): Boolean = generateSequence(error) { it.cause }.take(5).any {
    val name = it::class.simpleName.orEmpty()
    listOf("UnknownHost", "UnresolvedAddress", "ConnectException", "NoRouteToHost").any { it in name } || "Code=-1009" in it.message.orEmpty()
}

open class EdgeTtsClient(private val http: HttpClient) {
    open suspend fun synthesize(text: String, voice: String, locale: String, ratePercent: Int): EdgeSpeech = withTimeout(60_000) {
        for (wait in retryDelaysMs) {
            try {
                return@withTimeout request(text, voice, locale, ratePercent)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                if (isOffline(error)) throw error
                delay(wait)
            }
        }
        request(text, voice, locale, ratePercent)
    }

    @OptIn(ExperimentalUuidApi::class)
    internal open suspend fun request(text: String, voice: String, locale: String, ratePercent: Int): EdgeSpeech {
        fun id() = Uuid.random().toString().replace("-", "")
        val now = Clock.System.now()
        val url = "${EdgeProtocol.ENDPOINT}?Ocp-Apim-Subscription-Key=${EdgeProtocol.TOKEN}" +
            "&ConnectionId=${id()}&Sec-MS-GEC=${EdgeProtocol.gec(now)}&Sec-MS-GEC-Version=${EdgeProtocol.VERSION}"
        val audio = Buffer()
        val boundaries = mutableListOf<Boundary>()
        var ended = false
        http.webSocket(urlString = url, request = {
            header("Pragma", "no-cache")
            header("Cache-Control", "no-cache")
            header("Origin", "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold")
            header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36 Edg/143.0.0.0")
            header("Accept-Encoding", "gzip, deflate, br, zstd")
            header("Accept-Language", "en-US,en;q=0.9")
            header("Cookie", "muid=${id().uppercase()};")
        }) {
            val timestamp = EdgeProtocol.timestamp(now)
            send(Frame.Text(EdgeProtocol.config(timestamp)))
            send(Frame.Text(EdgeProtocol.ssmlFrame(id(), timestamp, EdgeProtocol.ssml(text, voice, locale, ratePercent))))
            for (frame in incoming) {
                when (frame) {
                    is Frame.Binary -> audio.write(EdgeProtocol.binaryAudio(frame.readBytes()))
                    is Frame.Text -> {
                        val message = frame.readText()
                        val split = message.indexOf("\r\n\r\n")
                        require(split >= 0) { "Missing text frame headers" }
                        when (EdgeProtocol.headers(message.substring(0, split))["path"]) {
                            "turn.end" -> { ended = true; break }
                            "audio.metadata" -> boundaries += EdgeProtocol.metadata(message.substring(split + 4))
                        }
                    }
                    else -> Unit
                }
            }
        }
        check(ended && audio.size > 0 && boundaries.isNotEmpty()) { "Incomplete online speech response" }
        return EdgeSpeech(audio.readByteArray(), boundaries)
    }
}
