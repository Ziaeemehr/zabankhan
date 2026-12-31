@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

package com.ziaee.zabankhan.league

import com.ziaee.zabankhan.data.SecretStore
import com.ziaee.zabankhan.progress.ProgressSummary
import com.ziaee.zabankhan.translate.InMemoryKeyValueCache
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.HttpStatusCode
import kotlin.test.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*

class LeagueRepositoryTest {
    private val requests = mutableListOf<String>()
    private val secrets = object : SecretStore {
        val values = mutableMapOf<String, String>()
        override fun get(name: String) = values[name]
        override fun set(name: String, value: String) { values[name] = value }
        override fun remove(name: String) { values.remove(name) }
    }
    private val cache = InMemoryKeyValueCache()
    private var status = HttpStatusCode.OK
    private var offline = false
    private var conflict = ""

    /** The engine shares the virtual clock, or the client's time limit would pass at once. */
    private fun TestScope.repository(now: () -> Long = { 1_000_000 }) = LeagueRepository(LeagueClient(HttpClient(MockEngine.create {
        dispatcher = UnconfinedTestDispatcher(testScheduler)
        addHandler { request ->
        if (offline) error("no network")
        requests += "${request.method.value} ${request.url.encodedPath} ${request.headers["Authorization"]} ${request.body.toByteArray().decodeToString()}"
        when {
            status != HttpStatusCode.OK -> respond(conflict, status)
            request.url.encodedPath in listOf("/login", "/guest") -> respond("""{"token":"t1","emblem":1,"color":2}""")
            request.url.encodedPath == "/league" -> respond("""{"week":"${request.url.parameters["week"]}","me":{"emblem":1,"color":2},"table":[{"emblem":1,"color":2,"points":7,"me":true}],"future":1}""")
            else -> respond("", HttpStatusCode.NoContent)
        }
    } }), "https://league.test"), secrets, cache, { summary(75) }, now)

    private fun summary(points: Long, week: String = "2026-12-28") = ProgressSummary(0, 0, 0, 0, 0f, points, 300, week, emptyList())

    @Test fun nothingIsSentBeforeJoining() = runTest {
        val league = repository()
        league.syncQuietly(summary(5)); league.refresh(summary(5))
        assertFalse(league.state.value.joined)
        assertTrue(requests.isEmpty())
    }

    @Test fun joiningStoresTheSessionAndSendsOnlyTheWeeklyPoints() = runTest {
        val league = repository()
        assertTrue(league.join("google", LeagueName(1, 2), summary(7)))
        assertEquals(listOf(
            """POST /login null {"idToken":"google","emblem":1,"color":2,"firstName":null,"namePublic":false}""",
            """PUT /score Bearer t1 {"week":"2026-12-28","points":7}""",
            "GET /league Bearer t1 ",
        ), requests)
        assertEquals("t1", secrets.values[LEAGUE_TOKEN])
        assertEquals(7, league.state.value.league?.table?.single()?.points)
        val saved = cache.get("league:snapshot").orEmpty()
        assertTrue("points" in saved && "t1" !in saved && "google" !in saved)
    }

    @Test fun aGuestJoinsOnceWithoutGoogleAndConnectsItLater() = runTest {
        val league = repository()
        val taps = List(2) { launch { league.join(null, LeagueName(1, 2), summary(7)) } }
        taps.forEach { it.join() }
        assertEquals(listOf("""POST /guest null {"emblem":1,"color":2,"firstName":null,"namePublic":false}"""), requests.filter { "/guest" in it })
        assertTrue(requests.none { "/login" in it })
        requests.clear()
        assertTrue(league.link("google", summary(7)))
        assertEquals("""POST /link Bearer t1 {"idToken":"google"}""", requests.first())
        // Google's refusal must not cost the guest the only way in.
        status = HttpStatusCode.Forbidden
        assertFalse(league.link("bad", summary(7)))
        assertTrue(league.state.value.joined)
        assertEquals("t1", secrets.values[LEAGUE_TOKEN])
    }

    @Test fun theNameForFriendsIsSavedBeforeJoiningAGroup() = runTest {
        val league = repository()
        league.join(null, LeagueName(1, 2), summary(7))
        requests.clear()
        assertTrue(league.joinGroup("ABCDEF", summary(7), LeagueName(1, 2)))
        assertTrue(requests.none { "/profile" in it })
        requests.clear()
        assertTrue(league.joinGroup("ABCDEF", summary(7), LeagueName(1, 2, "Kim")))
        assertEquals(listOf("""PUT /profile Bearer t1 {"emblem":1,"color":2,"firstName":null,"namePublic":false,"name":"Kim"}""",
            """POST /groups/join Bearer t1 {"code":"ABCDEF"}"""), requests.take(2))
        status = HttpStatusCode.UnprocessableEntity
        assertFalse(league.joinGroup("ABCDEF", summary(7), LeagueName(1, 2, "a@b")))
        assertEquals(LeagueError.NAME, league.state.value.error)
    }

    @Test fun homeAsksUntilTheLearnerSaysNoOrLeaves() = runTest {
        val league = repository()
        assertNull(league.state.value.declined)
        league.loadInvitation()
        assertEquals(false, league.state.value.declined)
        league.decline()
        assertEquals(true, repository().also { it.loadInvitation() }.state.value.declined)
        assertTrue(requests.isEmpty())
        cache.put("league:declined", "0")
        league.join(null, LeagueName(), summary(7))
        assertTrue(league.deleteAccount())
        assertEquals(true, league.state.value.declined)
    }

    @Test fun homeAsksAgainAMonthAfterANo() = runTest {
        var time = 1_000L
        repository { time }.decline()
        time += INVITATION_PAUSE_MS - 1
        assertEquals(true, repository { time }.also { it.loadInvitation() }.state.value.declined)
        time += 1
        assertEquals(false, repository { time }.also { it.loadInvitation() }.state.value.declined)
    }

    @Test fun quietSyncWaitsAndSkipsUnchangedPoints() = runTest {
        val league = repository { testScheduler.currentTime + 1_000_000 }
        league.join("google", LeagueName(), summary(7))
        requests.clear()
        league.syncQuietly(summary(7))
        assertTrue(requests.isEmpty())
        val job = launch { league.syncQuietly(summary(9)) }
        advanceTimeBy(14 * 60_000L)
        assertTrue(requests.isEmpty())
        job.join()
        assertTrue(requests.first().endsWith(""""points":9}"""))
    }

    @Test fun offlineKeepsTheLastTableAcrossRestarts() = runTest {
        repository().join("google", LeagueName(), summary(7))
        offline = true
        val restarted = repository()
        assertTrue(restarted.state.value.joined)
        assertFalse(restarted.refresh(summary(8)))
        assertEquals(LeagueError.OFFLINE, restarted.state.value.error)
        assertEquals(1, restarted.state.value.league?.table?.size)
        assertTrue(restarted.state.value.joined)
    }

    @Test fun anExpiredSessionAsksForANewSignIn() = runTest {
        val league = repository()
        league.join("google", LeagueName(), summary(7))
        status = HttpStatusCode.Unauthorized
        assertFalse(league.refresh(summary(8)))
        assertFalse(league.state.value.joined)
        assertNull(league.state.value.league)
        assertNull(secrets.values[LEAGUE_TOKEN])
        assertEquals(LeagueError.SIGNED_OUT, league.state.value.error)
    }

    @Test fun groupErrorsHaveTheirOwnReason() = runTest {
        val league = repository()
        league.join("google", LeagueName(), summary(7))
        status = HttpStatusCode.Conflict
        conflict = """{"reason":"group_full"}"""
        league.joinGroup("ABCDEF", summary(7))
        assertEquals(LeagueError.GROUP_FULL, league.state.value.error)
        conflict = """{"reason":"too_many_groups"}"""
        league.joinGroup("ABCDEF", summary(7))
        assertEquals(LeagueError.TOO_MANY_GROUPS, league.state.value.error)
        status = HttpStatusCode.NotFound
        league.joinGroup("ABCDEF", summary(7))
        assertEquals(LeagueError.NO_GROUP, league.state.value.error)
        assertFalse(league.state.value.busy)
    }

    @Test fun pausingWorksOfflineButDeletingDoesNotPretend() = runTest {
        val league = repository()
        league.join("google", LeagueName(), summary(7))
        offline = true
        assertFalse(league.deleteAccount())
        assertTrue(league.state.value.joined)
        assertTrue(league.pause())
        assertFalse(league.state.value.joined)
        assertNull(secrets.values[LEAGUE_TOKEN])
    }

    @Test fun aNewWeekFirstSendsTheLastPointsOfTheOldOne() = runTest {
        val league = repository()
        league.join("google", LeagueName(), summary(70))
        assertNull(league.state.value.lastSummary)
        requests.clear()
        league.refresh(summary(3, "2027-01-04"))
        assertEquals(listOf("""{"week":"2026-12-28","points":75}""", """{"week":"2027-01-04","points":3}"""),
            requests.filter { "/score" in it }.map { it.substringAfter("t1 ") })
        requests.clear()
        league.refresh(summary(4, "2027-01-04"))
        assertEquals(75, league.state.value.lastSummary?.weeklyPoints)
        assertEquals(1, requests.count { "/score" in it })
        assertEquals("2026-12-28", previousWeek("2027-01-04"))
    }

    @Test fun nothingQueuedBehindAPauseIsSent() = runTest {
        val league = repository()
        league.join("google", LeagueName(), summary(7))
        requests.clear()
        val pause = launch { league.pause() }
        val queued = launch { assertFalse(league.refresh(summary(9))) }
        pause.join(); queued.join()
        assertTrue(requests.none { "/score" in it })
        assertNull(league.state.value.error)
        assertFalse(league.state.value.joined)
    }

    @Test fun aSeenResultStaysSeenWhenTheScreenClosesDuringARefresh() = runTest {
        val league = repository()
        league.join("google", LeagueName(), summary(7))
        val refresh = launch { league.refresh(summary(9)) }
        val seen = launch { league.resultSeen("2026-12-28") }
        runCurrent(); seen.cancel(); refresh.join()
        assertEquals("2026-12-28", league.state.value.seenResultWeek)
        assertEquals("2026-12-28", repository().also { it.refresh(summary(9)) }.state.value.seenResultWeek)
    }

    @Test fun smallRules() {
        for (day in listOf("2026-12-28", "2026-12-29", "2027-01-03"))
            assertEquals("2026-12-27", com.ziaee.zabankhan.progress.lastDayOfPreviousWeek(kotlinx.datetime.LocalDate.parse(day)).toString())
        fun row(points: Int, me: Boolean = false) = LeagueMember(0, 0, points, me)
        assertEquals(25, pointsToNextRank(listOf(row(236), row(212, true), row(1))))
        assertEquals(0, pointsToNextRank(listOf(row(9, true))))
        assertEquals(0, pointsToNextRank(listOf(row(9))))
        assertEquals(1, cardsForPoints(1))
        assertEquals(10, cardsForPoints(25))
        assertEquals("K7M4QX", cleanGroupCode(" k7m-4qx99"))
        repeat(50) { assertNotEquals(3, randomName(LeagueName(3, 1)).emblem) }
        // Chance changes the emblem only, never the name.
        assertEquals("Kim", randomName(LeagueName(3, 1, "Kim")).name)
    }
}
