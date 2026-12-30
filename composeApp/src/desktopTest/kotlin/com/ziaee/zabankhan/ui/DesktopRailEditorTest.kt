package com.ziaee.zabankhan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import com.ziaee.zabankhan.app.*
import com.ziaee.zabankhan.data.*
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.theme.LightColors
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import kotlinx.coroutines.*
import java.nio.file.Files
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class DesktopRailEditorTest {
    @Test
    fun choicesAppearOnTheRailAndAreKept() = runDesktopComposeUiTest(800, 1100) {
        val directory = Files.createTempDirectory("zabankhan-rail-").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val http = HttpClient(MockEngine { respond("{}") })
        val db = desktopDatabase(directory.resolve("app.db").absolutePath)
        val settings = SettingsRepository(createPrefsStore(directory.resolve("a.preferences_pb").path, scope), scope, FileSecretStore(directory.resolve("s").toPath()))
        val tabs = listOf(RailEntry("home", Res.string.nav_home, Icons.Default.Home), RailEntry("learn", Res.string.learn_title, Icons.Default.School))
        fun count(text: String, expected: Int) = waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().size == expected }
        fun saved() = runBlocking { settings.current().railEntries }
        try {
            val initial = runBlocking { settings.current() }
            setContent {
                CompositionLocalProvider(LocalAppContainer provides AppContainer(db, settings, http)) {
                    val current by settings.settings.collectAsState(initial)
                    DesktopEnvironment { MaterialTheme(LightColors) { Row(Modifier.fillMaxSize().background(LightColors.background)) {
                        DesktopRail(tabs, "fr", current.railEntries, "home", LightColors, { change -> scope.launch { settings.updateRailEntries(change) } }) {}
                    } } }
                }
            }
            count("News", 1); count("Writing", 0)
            onNodeWithText("Customize").performScrollTo().performClick()
            count("Writing", 1) // in the dialog only
            onNodeWithText("Writing").performScrollTo().performClick()
            count("Writing", 2)
            onAllNodesWithText("News").onLast().performScrollTo().performClick()
            count("News", 1)
            onNodeWithContentDescription("Move Videos down").performScrollTo().performClick()
            waitUntil(timeoutMillis = 5_000) { saved()!!.let { it.indexOf("shadow") < it.indexOf("videos") } }
            assertTrue("learn/daily-writing" in saved()!! && "news" !in saved()!!)
            onNodeWithText("Reset to standard").performClick()
            count("News", 2); count("Writing", 1)
            assertNull(saved())
        } finally {
            scope.cancel(); db.close(); http.close(); directory.deleteRecursively()
        }
    }
}
