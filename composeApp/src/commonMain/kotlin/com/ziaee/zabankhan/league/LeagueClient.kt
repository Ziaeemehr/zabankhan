package com.ziaee.zabankhan.league

import io.ktor.client.HttpClient
import io.ktor.client.request.*
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

internal const val LEAGUE_ENDPOINT = "https://zabankhan-league.a-ziaeemehr.workers.dev"
/** Sizes the server accepts; the name lists in league.xml may only grow at their end, together with the server. */
internal const val LEAGUE_EMBLEMS = 36
internal const val LEAGUE_COLORS = 24
internal const val LEAGUE_FIRST_NAMES = 108
internal const val LEAGUE_GROUP_NAMES = 12
internal const val LEAGUE_CODE_LENGTH = 6

/** The first name is optional; friend groups see it, and strangers only when it is public. */
@Serializable data class LeagueName(val emblem: Int = 0, val color: Int = 0, val firstName: Int? = null, val namePublic: Boolean = false)
@Serializable data class LeagueMember(val emblem: Int, val color: Int, val points: Int, val me: Boolean = false, val firstName: Int? = null) {
    val name get() = LeagueName(emblem, color, firstName)
}
@Serializable data class LeagueGroup(val code: String, val name: Int, val members: List<LeagueMember>)
@Serializable data class League(
    val week: String,
    val me: LeagueName,
    val table: List<LeagueMember> = emptyList(),
    val lastWeek: List<LeagueMember> = emptyList(),
    val lastWeekFinal: Boolean = false,
    val groups: List<LeagueGroup> = emptyList(),
    /** Joined without Google: only this device leads to the account. */
    val guest: Boolean = false,
)

enum class LeagueError { OFFLINE, SIGNED_OUT, BUSY, NO_GROUP, GROUP_FULL, TOO_MANY_GROUPS, GOOGLE, FAILED }
internal class LeagueException(val error: LeagueError) : Exception(error.name)

internal class LeagueClient(private val http: HttpClient, private val endpoint: String = LEAGUE_ENDPOINT) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun login(idToken: String, name: LeagueName): String = call(HttpMethod.Post, "/login", null) {
        put("idToken", idToken); profile(name)
    }.field("token")

    suspend fun guest(name: LeagueName): String = call(HttpMethod.Post, "/guest", null) { profile(name) }.field("token")
    suspend fun link(token: String, idToken: String) { call(HttpMethod.Post, "/link", token) { put("idToken", idToken) } }

    suspend fun league(token: String, week: String): League = parse { json.decodeFromString(call(HttpMethod.Get, "/league?week=$week", token).bodyAsText()) }
    suspend fun score(token: String, week: String, points: Long) { call(HttpMethod.Put, "/score", token) { put("week", week); put("points", points) } }
    suspend fun rename(token: String, name: LeagueName) { call(HttpMethod.Put, "/profile", token) { profile(name) } }
    suspend fun createGroup(token: String, name: Int): String = call(HttpMethod.Post, "/groups", token) { put("name", name) }.field("code")
    suspend fun joinGroup(token: String, code: String) { call(HttpMethod.Post, "/groups/join", token) { put("code", code) } }
    suspend fun leaveGroup(token: String, code: String) { call(HttpMethod.Post, "/groups/leave", token) { put("code", code) } }
    suspend fun logout(token: String) { call(HttpMethod.Post, "/logout", token) }
    suspend fun deleteAccount(token: String) { call(HttpMethod.Delete, "/account", token) }
    fun close() = http.close()

    private fun JsonObjectBuilder.profile(name: LeagueName) {
        put("emblem", name.emblem); put("color", name.color); put("firstName", name.firstName); put("namePublic", name.namePublic)
    }

    private suspend fun HttpResponse.field(name: String): String =
        parse { json.parseToJsonElement(bodyAsText()).jsonObject.getValue(name).jsonPrimitive.content }

    private suspend fun call(method: HttpMethod, path: String, token: String?, body: (JsonObjectBuilder.() -> Unit)? = null): HttpResponse {
        val response = try {
            withTimeoutOrNull(12_000) {
                http.request(endpoint + path) {
                    this.method = method
                    token?.let { bearerAuth(it) }
                    body?.let { contentType(ContentType.Application.Json); setBody(buildJsonObject(it).toString()) }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        } ?: throw LeagueException(LeagueError.OFFLINE)
        if (response.status.isSuccess()) return response
        throw LeagueException(when (response.status) {
            HttpStatusCode.Unauthorized -> LeagueError.SIGNED_OUT
            HttpStatusCode.TooManyRequests -> LeagueError.BUSY
            HttpStatusCode.NotFound -> LeagueError.NO_GROUP
            HttpStatusCode.Conflict -> if ("group_full" in response.bodyAsText()) LeagueError.GROUP_FULL else LeagueError.TOO_MANY_GROUPS
            else -> LeagueError.FAILED
        })
    }

    private inline fun <T> parse(block: () -> T): T = try { block() }
        catch (known: LeagueException) { throw known }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { throw LeagueException(LeagueError.FAILED) }
}
