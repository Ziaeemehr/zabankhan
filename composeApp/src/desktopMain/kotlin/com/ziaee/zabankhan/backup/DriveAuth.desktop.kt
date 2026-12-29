package com.ziaee.zabankhan.backup

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sun.net.httpserver.HttpServer
import com.ziaee.zabankhan.data.DesktopOs
import com.ziaee.zabankhan.data.SecretStore
import com.ziaee.zabankhan.data.createSecretStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.awt.Desktop
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.util.Base64
import java.util.Properties
import java.util.concurrent.TimeUnit

private const val DRIVE_REFRESH_TOKEN = "drive_refresh_token"
private const val LOOPBACK = "127.0.0.1"
private const val CALLBACK = "/"

internal class DesktopDriveAuth(
    private val clientId: String,
    private val clientSecret: String,
    secretStore: () -> SecretStore = ::createSecretStore,
    private val authorizationEndpoint: URI = URI("https://accounts.google.com/o/oauth2/v2/auth"),
    private val tokenEndpoint: URI = URI("https://oauth2.googleapis.com/token"),
    private val revokeEndpoint: URI = URI("https://oauth2.googleapis.com/revoke"),
    private val browse: (URI) -> Unit = ::openDriveBrowser,
) : DriveAuth {
    override val configured = clientId.isNotBlank() && clientSecret.isNotBlank()
    private val store by lazy(secretStore)
    // A locked system keyring reads as signed out instead of crashing the screen.
    override var connected by mutableStateOf(configured && runCatching { store.get(DRIVE_REFRESH_TOKEN) }.getOrNull() != null)
        private set

    private val mutex = Mutex()
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build()
    private val random = SecureRandom()
    private var cached: AccessToken? = null

    private data class AccessToken(val value: String, val usableUntil: Long)

    override suspend fun accessToken(): String? = getAccessToken(interactive = true)

    suspend fun silentAccessToken(): String? = getAccessToken(interactive = false)

    private suspend fun getAccessToken(interactive: Boolean): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!configured) return@withLock null
            cached?.let { if (System.nanoTime() - it.usableUntil < 0) return@withLock it.value }
            val refresh = store.get(DRIVE_REFRESH_TOKEN)
            when {
                refresh != null -> exchange(mapOf("grant_type" to "refresh_token", "refresh_token" to refresh))
                interactive -> authorize()
                else -> null
            }
        }
    }

    override suspend fun disconnect() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!configured) return@withLock
            store.get(DRIVE_REFRESH_TOKEN)?.let { refresh ->
                val response = post(revokeEndpoint, mapOf("token" to refresh))
                check(response.statusCode() in 200..299 || response.statusCode() == 400) {
                    "Could not disconnect Google Drive."
                }
                store.remove(DRIVE_REFRESH_TOKEN)
            }
            cached = null
            connected = false
        }
    }

    /** Signs in for identity only; the Drive connection and its stored token stay untouched. */
    suspend fun idToken(): String? = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!configured) return@withLock null
            val fields = authorizationCode("openid", emptyMap()) ?: return@withLock null
            val response = post(tokenEndpoint, fields + mapOf("client_id" to clientId, "client_secret" to clientSecret))
            val body = runCatching { Json.parseToJsonElement(response.body()).jsonObject }.getOrNull()
            checkNotNull((body?.get("id_token") as? JsonPrimitive)?.contentOrNull?.takeIf { response.statusCode() in 200..299 }) {
                "Google sign-in failed."
            }
        }
    }

    private suspend fun authorize(): String? =
        authorizationCode(DRIVE_SCOPE, mapOf("access_type" to "offline", "prompt" to "consent"))?.let { exchange(it) }

    /** Token request fields for a fresh code, or null when the learner cancels. */
    private suspend fun authorizationCode(scope: String, extra: Map<String, String>): Map<String, String>? {
        val verifier = randomString()
        val state = randomString()
        val challenge = base64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val result = CompletableDeferred<String?>()
        val server = HttpServer.create(InetSocketAddress(LOOPBACK, 0), 0)
        val redirect = "http://$LOOPBACK:${server.address.port}$CALLBACK"
        val code = try {
            server.createContext(CALLBACK) { request ->
                try {
                    val query = runCatching { callbackFields(request.requestURI.rawQuery.orEmpty()) }.getOrNull()
                    val code = query?.get("code")?.takeIf(String::isNotBlank)
                    val error = query?.get("error")?.takeIf(String::isNotBlank)
                    val valid = request.requestMethod == "GET" && request.requestURI.path == CALLBACK &&
                        query?.get("state") == state && ((code == null) != (error == null))
                    val page = if (valid) CLOSE_TAB else INVALID_CALLBACK
                    val bytes = page.toByteArray(Charsets.UTF_8)
                    try {
                        request.responseHeaders.set("Content-Type", "text/html; charset=utf-8")
                        request.responseHeaders.set("Cache-Control", "no-store")
                        request.sendResponseHeaders(if (valid) 200 else 400, bytes.size.toLong())
                        request.responseBody.use { it.write(bytes) }
                    } finally {
                        if (valid) {
                            if (error == null || error == "access_denied") result.complete(code)
                            else result.completeExceptionally(IllegalStateException("Google Drive authorization failed."))
                        }
                    }
                } finally {
                    request.close()
                }
            }
            server.start()
            val query = form(mapOf(
                "client_id" to clientId,
                "redirect_uri" to redirect,
                "response_type" to "code",
                "scope" to scope,
                "state" to state,
                "code_challenge" to challenge,
                "code_challenge_method" to "S256",
            ) + extra)
            withTimeoutOrNull(5 * 60 * 1000L) {
                val url = URI("$authorizationEndpoint?$query")
                runInterruptible { browse(url) }
                result.await()
            }
        } finally {
            server.stop(0)
        } ?: return null
        return mapOf(
            "grant_type" to "authorization_code",
            "code" to code,
            "code_verifier" to verifier,
            "redirect_uri" to redirect,
        )
    }

    private suspend fun exchange(fields: Map<String, String>): String? {
        val response = post(tokenEndpoint, fields + mapOf("client_id" to clientId, "client_secret" to clientSecret))
        // Never propagate JSON parser errors: malformed responses can contain credentials.
        val body = runCatching { Json.parseToJsonElement(response.body()).jsonObject }.getOrNull()
        fun field(name: String) = body?.get(name) as? JsonPrimitive
        if (field("error")?.contentOrNull == "invalid_grant") {
            store.remove(DRIVE_REFRESH_TOKEN)
            cached = null
            connected = false
            return null
        }
        check(response.statusCode() in 200..299) { "Google Drive authorization failed." }
        val token = checkNotNull(field("access_token")?.contentOrNull?.takeIf(String::isNotBlank)) {
            "Google Drive authorization failed."
        }
        field("refresh_token")?.contentOrNull?.takeIf(String::isNotBlank)?.let {
            store.set(DRIVE_REFRESH_TOKEN, it)
        }
        connected = store.get(DRIVE_REFRESH_TOKEN) != null
        val usableSeconds = (field("expires_in")?.longOrNull ?: 0).coerceIn(0, Int.MAX_VALUE.toLong()) - 60
        cached = AccessToken(token, System.nanoTime() + TimeUnit.SECONDS.toNanos(usableSeconds))
        return token
    }

    private suspend fun post(endpoint: URI, fields: Map<String, String>): HttpResponse<String> {
        val request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(30))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form(fields))).build()
        return runInterruptible { client.send(request, HttpResponse.BodyHandlers.ofString()) }
    }

    private fun randomString() = base64(ByteArray(32).also(random::nextBytes))

    private fun base64(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}

private fun form(fields: Map<String, String>): String = fields.entries.joinToString("&") { (key, value) ->
    "${URLEncoder.encode(key, Charsets.UTF_8)}=${URLEncoder.encode(value, Charsets.UTF_8)}"
}

private fun callbackFields(query: String): Map<String, String> = buildMap {
    for (field in query.split('&')) {
        val key = URLDecoder.decode(field.substringBefore('='), Charsets.UTF_8)
        val value = URLDecoder.decode(field.substringAfter('=', ""), Charsets.UTF_8)
        require(put(key, value) == null)
    }
}

private fun openDriveBrowser(uri: URI) {
    val opened = runCatching {
        if (!Desktop.isDesktopSupported()) return@runCatching false
        val desktop = Desktop.getDesktop()
        if (!desktop.isSupported(Desktop.Action.BROWSE)) return@runCatching false
        desktop.browse(uri)
        true
    }.getOrDefault(false)
    if (opened) return
    check(DesktopOs.current == DesktopOs.LINUX) { "Could not open Google authorization." }
    ProcessBuilder("xdg-open", uri.toASCIIString())
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .start().outputStream.close()
}

private const val CLOSE_TAB = """<!doctype html><meta charset="utf-8"><title>Zabankhan</title>
<p lang="en">You can close this tab and return to Zabankhan.</p>
<p lang="fa" dir="rtl">می‌توانید این زبانه را ببندید و به زبان‌خوان برگردید.</p>"""
private const val INVALID_CALLBACK = """<!doctype html><meta charset="utf-8"><title>Zabankhan</title>
<p lang="en">This authorization request is invalid.</p>
<p lang="fa" dir="rtl">این درخواست ورود معتبر نیست.</p>"""

internal val driveAuth by lazy {
    val properties = Properties()
    DesktopDriveAuth::class.java.getResourceAsStream("/google-oauth.properties")?.use { properties.load(it) }
    DesktopDriveAuth(properties.getProperty("client_id", "").trim(), properties.getProperty("client_secret", "").trim())
}

@Composable
actual fun rememberDriveAuth(): DriveAuth = driveAuth

internal actual suspend fun backgroundDriveAccessToken(): String? = driveAuth.silentAccessToken()

internal actual fun driveSyncSupported(): Boolean = true
