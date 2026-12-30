@file:OptIn(ExperimentalTestApi::class)

package com.ziaee.zabankhan.league

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.data.nowMs
import com.ziaee.zabankhan.progress.PointKind
import com.ziaee.zabankhan.progress.PointSource
import com.ziaee.zabankhan.progress.ProgressSummary
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.DesktopEnvironment
import com.ziaee.zabankhan.ui.theme.ThemeMode
import com.ziaee.zabankhan.ui.theme.ZabankhanTheme
import java.io.File
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.test.*
import kotlin.time.Clock
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.*
import org.jetbrains.compose.resources.getStringArray

/** Pictures for a visual check go to build/league-screens. */
class LeagueScreenTest {
    private val monday = Clock.System.todayIn(TimeZone.currentSystemDefault()).let { it.minus(it.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY) }.toString()
    private val summary = ProgressSummary(900, 3, 0, 0, 0f, 212, 300, monday, emptyList())
    private val table = List(12) { LeagueMember(it * 11 % 36, it * 7 % 24, 420 - it * 26, it == 3, firstName = (it * 23).takeIf { _ -> it % 3 == 0 }) }
    private val league = League(monday, LeagueName(3, 6), table = table, lastWeekFinal = true, lastWeek = table.take(9).map { it.copy(me = it === table[1]) },
        groups = listOf(LeagueGroup("K7M4QX", 2, table.take(5))))
    private val joined = LeagueState(joined = true, league = league, updatedAtMs = nowMs(), lastSummary = summary.copy(weekStart = previousWeek(monday),
        weekSources = listOf(PointSource(PointKind.REVIEW, 60, 150), PointSource(PointKind.READING, 42, 42), PointSource(PointKind.STREAK, 2, 20))))
    private val calls = mutableListOf<String>()
    private val actions = object : LeagueActions {
        override suspend fun rename(name: LeagueName) = calls.add("rename")
        override suspend fun createGroup(name: Int) = calls.add("create $name")
        override suspend fun joinGroup(code: String) = calls.add("join $code")
        override suspend fun leaveGroup(code: String) = calls.add("leave $code")
        override val canLink = true
        override suspend fun link() = calls.add("link")
        override suspend fun pause() = calls.add("pause")
        override suspend fun deleteAccount() = calls.add("delete")
        override fun clearError() = Unit
    }

    @Composable private fun Frame(rtl: Boolean, dark: Boolean, content: @Composable () -> Unit) {
        CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
            DesktopEnvironment { ZabankhanTheme(if (dark) ThemeMode.DARK else ThemeMode.LIGHT) { Box(Modifier.size(390.dp, 800.dp)) { Surface { content() } } } }
        }
    }

    @Composable private fun week(state: LeagueState, friends: Boolean = false) =
        LeagueContent(state, summary, { calls += "review" }, { calls += "result" }, {}, actions, { calls += "retry" }, friends)

    @Test fun everyScreenDrawsInPersianAndEnglish() {
        val screens = listOf<Pair<String, @Composable () -> Unit>>(
            "join" to { LeagueJoinContent(false, null, {}, LeagueName(4, 1), google = {}) {} },
            "invite" to { Box(Modifier.padding(16.dp)) { LeagueInvitation(false, null, decline = {}) {} } },
            "week" to { week(joined) },
            "friends" to { week(joined, friends = true) },
            "named" to { LeagueJoinContent(false, null, {}, LeagueName(19, 0, 18)) {} },
            "nogroups" to { week(joined.copy(league = league.copy(groups = emptyList())), friends = true) },
            "result" to { LeagueResultContent(joined) {} },
            "offline" to { week(joined.copy(error = LeagueError.OFFLINE, league = league.copy(table = table.take(2).map { it.copy(me = it === table[1]) }, lastWeek = emptyList()))) },
            "empty" to { week(joined.copy(league = league.copy(table = emptyList(), lastWeek = emptyList()))) },
        )
        val before = Locale.getDefault()
        try {
            for ((language, dark) in listOf("fa" to false, "en" to true, "fr" to false)) {
                Locale.setDefault(Locale.forLanguageTag(language))
                for ((name, screen) in screens) runDesktopComposeUiTest(390, 800) {
                    setContent { Frame(language == "fa", dark, screen) }
                    waitForIdle()
                    val image = onRoot().captureToImage().toAwtImage()
                    ImageIO.write(image, "png", File("build/league-screens").apply { mkdirs() }.resolve("$language-$name.png"))
                }
            }
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test fun sheetsAskBeforeLosingAnythingAndCleanTheCode() = english {
        setContent { Frame(rtl = false, dark = false) { week(joined, friends = true) } }
        onNodeWithText("Join with a code").performClick()
        onNode(hasSetTextAction()).performTextInput("k7m-4q")
        onNode(hasText("Join") and hasClickAction()).assertIsNotEnabled()
        onNode(hasSetTextAction()).performTextInput("x9")
        onNode(hasText("Join") and hasClickAction()).performClick()
        waitForIdle()
        assertEquals(listOf("join K7M4QX"), calls)
        onNodeWithContentDescription("League settings").performClick()
        onNodeWithText("Delete league account").performClick()
        waitForIdle()
        assertEquals(1, calls.size) // still only asked
        onNode(hasText("Delete league account") and hasClickAction()).performClick()
        waitForIdle()
        assertEquals("delete", calls.last())
    }

    @Test fun theNameFollowsTheChosenCategoryEmblemAndColor() = english {
        var joinedAs: LeagueName? = null
        setContent { Frame(rtl = false, dark = false) { LeagueJoinContent(false, null, {}, LeagueName(0, 0)) { joinedAs = it } } }
        onNodeWithText("Violet Comet").assertExists()
        onNodeWithText("Choose").performClick()
        onNodeWithText("Cinema").performClick()
        onNodeWithContentDescription("Violet Ninja").performClick()
        onNodeWithContentDescription("Turquoise").performScrollTo().performClick()
        onNodeWithText("Turquoise Ninja").assertExists()
        waitForIdle()
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", File("build/league-screens").apply { mkdirs() }.resolve("en-picker.png"))
        onNode(hasText("Join the league") and hasClickAction()).performClick()
        assertEquals(LeagueName(19, 3), joinedAs)
    }

    @Test fun everyNumberTheServerKnowsHasANameAndAPicture() {
        assertEquals(LEAGUE_EMBLEMS, emblems.toSet().size)
        assertEquals(LEAGUE_COLORS, emblemColors.toSet().size)
        assertEquals((0 until LEAGUE_FIRST_NAMES).toList(), firstNameGroups.flatten())
        val before = Locale.getDefault()
        try {
            for (language in listOf("fa", "en", "fr")) {
                Locale.setDefault(Locale.forLanguageTag(language))
                runBlocking {
                    assertEquals(LEAGUE_EMBLEMS, getStringArray(Res.array.league_emblems).toSet().size, language)
                    assertEquals(LEAGUE_COLORS, getStringArray(Res.array.league_colors).toSet().size, language)
                    assertEquals(LEAGUE_FIRST_NAMES, getStringArray(Res.array.league_first_names).toSet().size, language)
                    assertEquals(firstNameGroups.size, getStringArray(Res.array.league_first_name_groups).size, language)
                    assertEquals(LEAGUE_EMBLEMS / EMBLEMS_PER_CATEGORY, getStringArray(Res.array.league_categories).size, language)
                }
            }
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test fun aFirstNameStaysAmongFriendsUntilTheLearnerDecides() = english {
        var joinedAs: LeagueName? = null
        setContent { Frame(rtl = false, dark = false) { LeagueJoinContent(false, null, {}, LeagueName(0, 0)) { joinedAs = it } } }
        val join = onNode(hasText("Join the league") and hasClickAction())
        onNodeWithText("Show the name in the weekly table too").assertDoesNotExist()
        onNodeWithText("First name (optional)").performScrollTo().performClick()
        onNodeWithText("Non-binary").assertExists()
        onNodeWithText("Boys").performScrollTo().performClick()
        onNodeWithText("Arash").performScrollTo().performClick()
        onNodeWithText("Arash · Violet Comet").assertExists()
        waitForIdle()
        ImageIO.write(onRoot().captureToImage().toAwtImage(), "png", File("build/league-screens").apply { mkdirs() }.resolve("en-names.png"))
        join.performClick()
        assertEquals(LeagueName(0, 0, 48, false), joinedAs)
        onNodeWithText("Show the name in the weekly table too").performScrollTo().performClick()
        join.performClick()
        assertEquals(LeagueName(0, 0, 48, true), joinedAs)
        onNode(hasText("No name") and hasClickAction()).performScrollTo().performClick()
        join.performClick()
        assertEquals(LeagueName(0, 0), joinedAs)
    }

    @Test fun aGuestIsToldThatLeavingDeletesAndCanConnectGoogleFirst() = english {
        setContent { Frame(rtl = false, dark = false) { week(joined.copy(league = league.copy(guest = true))) } }
        onNodeWithContentDescription("League settings").performClick()
        waitForIdle()
        onNodeWithText("Connect to Google").performClick()
        waitForIdle()
        assertEquals(listOf("link"), calls)
        onNodeWithContentDescription("League settings").performClick()
        onNodeWithText("Leave the league on this device").performClick()
        onNodeWithText("no way back", substring = true).assertExists()
        onNode(hasText("Leave the league on this device") and hasClickAction()).performClick()
        waitForIdle()
        assertEquals(listOf("link", "delete"), calls)
    }

    @Test fun anOldTableIsNotShownAsThisWeek() = english {
        setContent { Frame(rtl = false, dark = false) { week(joined.copy(league = league.copy(week = previousWeek(monday)))) } }
        onAllNodesWithText("420").assertCountEquals(0)
    }

    private fun english(block: suspend DesktopComposeUiTest.() -> Unit) {
        val before = Locale.getDefault()
        Locale.setDefault(Locale.ENGLISH)
        try { runDesktopComposeUiTest(390, 800) { block() } } finally { Locale.setDefault(before) }
    }
}
