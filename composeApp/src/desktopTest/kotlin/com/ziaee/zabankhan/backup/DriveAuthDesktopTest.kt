package com.ziaee.zabankhan.backup

import com.sun.net.httpserver.HttpServer
import com.ziaee.zabankhan.data.SecretStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class DriveAuthDesktopTest {
    @Test
    fun missingCredentialsLeaveAuthUnconfigured() = runBlocking {
        val auth = DesktopDriveAuth("", "", { error("Unexpected credential lookup") },
            browse = { error("Unexpected browser launch") })
        assertFalse(auth.configured)
        assertFalse(auth.connected)
        assertNull(auth.accessToken())
        assertNull(auth.silentAccessToken())
        auth.disconnect()
    }

    @Test
    fun loopbackCodeFlowRejectsWrongStateAndCachesRefreshedAccess() = runBlocking {
        withProvider { provider ->
            val store = MemoryStore()
            lateinit var redirect: String
            lateinit var challenge: String
            val auth = provider.auth(store) { authorization ->
                val query = fields(authorization.rawQuery)
                redirect = query.getValue("redirect_uri")
                challenge = query.getValue("code_challenge")
                assertEquals("client", query["client_id"])
                assertEquals(DRIVE_SCOPE, query["scope"])
                assertEquals("S256", query["code_challenge_method"])
                assertEquals("offline", query["access_type"])
                assertEquals("consent", query["prompt"])
                assertEquals("127.0.0.1", URI(redirect).host)
                assertEquals(400, callback("$redirect?state=wrong&code=rejected").statusCode())
                assertEquals(0, provider.requests.size)
                val state = URLEncoder.encode(query.getValue("state"), Charsets.UTF_8)
                val response = callback("$redirect?state=$state&code=accepted")
                assertEquals(200, response.statusCode())
                assertTrue(response.body().contains("You can close this tab"))
                assertTrue(response.body().contains("می‌توانید"))
            }

            assertFalse(auth.connected)
            assertNull(auth.silentAccessToken())
            assertEquals("first-access", auth.accessToken())
            assertTrue(auth.connected)
            assertEquals("saved-refresh", store.get("drive_refresh_token"))
            val exchange = provider.requests.single()
            assertEquals("accepted", exchange["code"])
            assertEquals(redirect, exchange["redirect_uri"])
            assertEquals("secret", exchange["client_secret"])
            val verifier = exchange.getValue("code_verifier")
            assertEquals(challenge, Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray())
            ))
            // The first token expires inside the 60-second margin.
            assertEquals("refreshed-access", auth.silentAccessToken())
            assertEquals("refreshed-access", auth.accessToken())
            assertEquals(listOf("authorization_code", "refresh_token"), provider.requests.map { it["grant_type"] })
        }
    }

    @Test
    fun identitySignInAsksForNothingElseAndLeavesDriveAlone() = runBlocking {
        withProvider { provider ->
            val store = MemoryStore()
            val auth = provider.auth(store) {
                val query = fields(it.rawQuery)
                assertEquals("openid", query["scope"])
                assertNull(query["access_type"])
                assertEquals(200, callback("${query["redirect_uri"]}?state=${query["state"]}&code=accepted").statusCode())
            }
            assertEquals("identity", auth.idToken())
            assertFalse(auth.connected)
            assertNull(store.get("drive_refresh_token"))
        }
    }

    @Test
    fun invalidGrantDisconnectsWithoutOpeningBrowser() = runBlocking {
        withProvider { provider ->
            provider.invalidGrant = true
            val store = MemoryStore("saved-refresh")
            val auth = provider.auth(store)
            assertTrue(auth.connected)
            assertNull(auth.accessToken())
            assertFalse(auth.connected)
            assertNull(store.get("drive_refresh_token"))
            assertNull(auth.silentAccessToken())
            assertEquals("refresh_token", provider.requests.single()["grant_type"])
        }
    }

    @Test
    fun cancellingAuthorizationClosesCallbackListener() = runBlocking {
        withProvider { provider ->
            val redirect = CompletableDeferred<String>()
            val auth = provider.auth(MemoryStore()) {
                redirect.complete(fields(it.rawQuery).getValue("redirect_uri"))
            }
            val authorization = launch { auth.accessToken() }
            val url = withTimeout(3_000) { redirect.await() }
            withTimeout(3_000) { authorization.cancelAndJoin() }
            assertFailsWith<IOException> { callback(url) }
            assertFalse(auth.connected)
        }
    }

    @Test
    fun disconnectKeepsCredentialUntilRevocationSucceeds() = runBlocking {
        withProvider { provider ->
            val store = MemoryStore("saved-refresh")
            val auth = provider.auth(store)
            assertEquals("refreshed-access", auth.silentAccessToken())
            provider.revokeStatus = 503
            assertFailsWith<IllegalStateException> { auth.disconnect() }
            assertTrue(auth.connected)
            assertEquals("saved-refresh", store.get("drive_refresh_token"))
            provider.revokeStatus = 400 // Google returns 400 for an already revoked token.
            auth.disconnect()
            assertEquals("saved-refresh", provider.requests.last()["token"])
            assertFalse(auth.connected)
            assertNull(store.get("drive_refresh_token"))
            assertNull(auth.silentAccessToken())
        }
    }

    private suspend fun withProvider(block: suspend (Provider) -> Unit) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val provider = Provider(server)
        server.start()
        try {
            block(provider)
        } finally {
            server.stop(0)
        }
    }

    private class Provider(server: HttpServer) {
        val requests = java.util.concurrent.CopyOnWriteArrayList<Map<String, String>>()
        @Volatile var invalidGrant = false
        @Volatile var revokeStatus = 200
        private val base = "http://127.0.0.1:${server.address.port}"

        init {
            server.createContext("/token") { exchange ->
                val request = fields(exchange.requestBody.bufferedReader().use { it.readText() })
                requests += request
                val (status, json) = when {
                    request["grant_type"] == "authorization_code" ->
                        200 to """{"access_token":"first-access","refresh_token":"saved-refresh","id_token":"identity","expires_in":59}"""
                    invalidGrant -> 400 to """{"error":"invalid_grant"}"""
                    else -> 200 to """{"access_token":"refreshed-access","expires_in":3600}"""
                }
                val bytes = json.toByteArray()
                exchange.sendResponseHeaders(status, bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            server.createContext("/revoke") { exchange ->
                requests += fields(exchange.requestBody.bufferedReader().use { it.readText() })
                exchange.sendResponseHeaders(revokeStatus, -1)
                exchange.close()
            }
        }

        fun auth(store: SecretStore, browse: (URI) -> Unit = { error("Unexpected browser launch") }) =
            DesktopDriveAuth("client", "secret", { store }, URI("$base/auth"), URI("$base/token"), URI("$base/revoke"), browse)
    }

    private class MemoryStore(refresh: String? = null) : SecretStore {
        private val values = mutableMapOf<String, String>()
        init { if (refresh != null) values["drive_refresh_token"] = refresh }
        override fun get(name: String): String? = values[name]
        override fun set(name: String, value: String) { values[name] = value }
        override fun remove(name: String) { values.remove(name) }
    }

    companion object {
        private fun callback(url: String): HttpResponse<String> = HttpClient.newHttpClient().send(
            HttpRequest.newBuilder(URI(url)).timeout(java.time.Duration.ofSeconds(5)).build(),
            HttpResponse.BodyHandlers.ofString(),
        )

        private fun fields(query: String): Map<String, String> = query.split('&').associate {
            URLDecoder.decode(it.substringBefore('='), Charsets.UTF_8) to
                URLDecoder.decode(it.substringAfter('='), Charsets.UTF_8)
        }
    }
}
