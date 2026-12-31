package com.ziaee.zabankhan.league

import com.ziaee.zabankhan.data.SecretStore
import com.ziaee.zabankhan.data.nowMs
import com.ziaee.zabankhan.progress.ProgressSummary
import com.ziaee.zabankhan.translate.KeyValueCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val LEAGUE_TOKEN = "league_token"
private const val SNAPSHOT_KEY = "league:snapshot"
private const val DECLINED_KEY = "league:declined"
/** After a no, Home asks again this much later. */
internal const val INVITATION_PAUSE_MS = 30 * 24 * 60 * 60_000L
private const val QUIET_INTERVAL_MS = 15 * 60_000L

@Serializable internal data class LeagueSnapshot(
    val league: League? = null,
    val updatedAtMs: Long = 0,
    /** The week of the last upload, and the finished week before it for the result page. */
    val week: String? = null,
    val lastSummary: ProgressSummary? = null,
    val seenResultWeek: String? = null,
)

data class LeagueState(
    val joined: Boolean = false,
    /** Whether the learner turned the invitation on Home down in the last month; null until it is read. */
    val declined: Boolean? = null,
    val league: League? = null,
    val updatedAtMs: Long = 0,
    val lastSummary: ProgressSummary? = null,
    val seenResultWeek: String? = null,
    val busy: Boolean = false,
    val error: LeagueError? = null,
)

/** Nothing is sent until the learner joins; afterwards only the weekly points go out. */
class LeagueRepository internal constructor(
    private val client: LeagueClient,
    private val secrets: SecretStore,
    private val cache: KeyValueCache,
    private val finishedWeek: suspend () -> ProgressSummary,
    private val now: () -> Long = ::nowMs,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private var loaded = false
    private var snapshot = LeagueSnapshot()
    private var sentAtMs = 0L
    private var sent: Pair<String, Long>? = null
    // A locked system keyring reads as signed out instead of crashing Home.
    private var token: String? = runCatching { secrets.get(LEAGUE_TOKEN) }.getOrNull()
    private val mutable = MutableStateFlow(LeagueState(joined = token != null))
    val state: StateFlow<LeagueState> = mutable.asStateFlow()

    /** Home calls this for every change of points; at most one upload per quarter of an hour. */
    suspend fun syncQuietly(summary: ProgressSummary) {
        if (token == null) return
        mutex.withLock { load() }
        if (sent == summary.weekStart to summary.weeklyPoints) return
        delay((sentAtMs + QUIET_INTERVAL_MS - now()).coerceIn(0, QUIET_INTERVAL_MS))
        refresh(summary)
    }

    suspend fun refresh(summary: ProgressSummary) = signedIn { sync(it, summary) }

    /** Without a Google token the learner joins as a guest. */
    suspend fun join(idToken: String?, name: LeagueName, summary: ProgressSummary): Boolean = guarded {
        // Two quick taps must not make two guests.
        if (token != null) return@guarded
        val fresh = if (idToken == null) client.guest(name) else client.login(idToken, name)
        secrets.set(LEAGUE_TOKEN, fresh)
        token = fresh
        mutable.update { it.copy(joined = true) }
        sync(fresh, summary)
    }

    suspend fun link(idToken: String, summary: ProgressSummary) = signedIn { client.link(it, idToken); sync(it, summary) }

    suspend fun loadInvitation() {
        if (state.value.declined != null) return
        val declined = cache.get(DECLINED_KEY)?.toLongOrNull()?.let { now() - it < INVITATION_PAUSE_MS } ?: false
        mutable.update { it.copy(declined = it.declined ?: declined) }
    }

    /** Home asks again after a month; Achievements keeps the way in. */
    suspend fun decline() {
        mutable.update { it.copy(declined = true, error = null) }
        cache.put(DECLINED_KEY, now().toString())
    }

    suspend fun rename(name: LeagueName, summary: ProgressSummary) = signedIn { client.rename(it, name); sync(it, summary) }
    /** [me] is the profile with the name for friends, saved first when it changed. */
    suspend fun createGroup(name: Int, summary: ProgressSummary, me: LeagueName? = null) = signedIn { save(it, me); client.createGroup(it, name); sync(it, summary) }
    suspend fun joinGroup(code: String, summary: ProgressSummary, me: LeagueName? = null) = signedIn { save(it, me); client.joinGroup(it, code); sync(it, summary) }
    private suspend fun save(token: String, me: LeagueName?) { if (me != null && me != snapshot.league?.me) client.rename(token, me) }
    suspend fun hideName(ref: Long, summary: ProgressSummary) = signedIn { client.hideName(it, ref); sync(it, summary) }
    suspend fun leaveGroup(code: String, summary: ProgressSummary) = signedIn { client.leaveGroup(it, code); sync(it, summary) }

    /** Stops taking part on this device; the account stays for a later return. */
    suspend fun pause(): Boolean = guarded {
        token?.let { current ->
            // Without a connection the server session simply expires.
            try { client.logout(current) } catch (_: LeagueException) { }
        }
        forget()
        decline()
    }

    suspend fun deleteAccount() = signedIn { client.deleteAccount(it); forget(); decline() }

    /** Takes effect at once; only the saving waits for a running request, whose own save then includes it. */
    suspend fun resultSeen(week: String) {
        show(snapshot.copy(seenResultWeek = week))
        mutex.withLock { store(snapshot) }
    }
    fun googleFailed() = mutable.update { it.copy(error = LeagueError.GOOGLE) }
    fun clearError() = mutable.update { it.copy(error = null) }
    fun close() = client.close()

    private suspend fun signedIn(block: suspend (String) -> Unit): Boolean {
        if (token == null) return false
        var ran = false
        // Read again under the lock: a pause or deletion may have been running before this call.
        return guarded { token?.let { block(it); ran = true } } && ran
    }

    private suspend fun guarded(block: suspend () -> Unit): Boolean = mutex.withLock {
        load()
        mutable.update { it.copy(busy = true, error = null) }
        try {
            block()
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val kind = (error as? LeagueException)?.error ?: LeagueError.FAILED
            if (kind == LeagueError.SIGNED_OUT && token != null) forget()
            mutable.update { it.copy(error = kind) }
            false
        } finally {
            mutable.update { it.copy(busy = false) }
        }
    }

    private suspend fun sync(token: String, summary: ProgressSummary) {
        val key = summary.weekStart to summary.weeklyPoints
        val newWeek = snapshot.week != null && snapshot.week != summary.weekStart
        // The last points of a week are often earned after its last upload; the server takes them until the week has ended everywhere.
        val finished = if (newWeek) finishedWeek().also {
            try { if (it.weeklyPoints > 0) client.score(token, it.weekStart, it.weeklyPoints) }
            catch (late: LeagueException) { if (late.error != LeagueError.FAILED) throw late }
        } else snapshot.lastSummary
        if (sent != key) client.score(token, summary.weekStart, summary.weeklyPoints)
        val league = client.league(token, summary.weekStart)
        sent = key
        sentAtMs = now()
        store(snapshot.copy(league = league, updatedAtMs = sentAtMs, week = summary.weekStart, lastSummary = finished))
    }

    private suspend fun load() {
        if (loaded) return
        if (token != null) runCatching { cache.get(SNAPSHOT_KEY)?.let { json.decodeFromString<LeagueSnapshot>(it) } }.getOrNull()?.let { show(it) }
        loaded = true
    }

    private suspend fun store(value: LeagueSnapshot) {
        show(value)
        cache.put(SNAPSHOT_KEY, json.encodeToString(value))
    }

    private fun show(value: LeagueSnapshot) {
        snapshot = value
        mutable.update { it.copy(league = value.league, updatedAtMs = value.updatedAtMs, lastSummary = value.lastSummary, seenResultWeek = value.seenResultWeek) }
    }

    private suspend fun forget() {
        secrets.remove(LEAGUE_TOKEN)
        token = null
        sent = null
        sentAtMs = 0
        store(LeagueSnapshot())
        mutable.update { it.copy(joined = false) }
    }
}

/** Points still needed to pass the player above, or zero for the leader. The server orders equal scores by time. */
internal fun pointsToNextRank(table: List<LeagueMember>): Int {
    val mine = table.indexOfFirst { it.me }
    return if (mine <= 0) 0 else table[mine - 1].points - table[mine].points + 1
}

/** A card earns two points, three when known: 2.5 on average. */
internal fun cardsForPoints(points: Int): Int = (points * 2 + 4) / 5
