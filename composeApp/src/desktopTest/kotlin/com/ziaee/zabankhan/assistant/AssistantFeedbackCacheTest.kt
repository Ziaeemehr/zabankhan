@file:OptIn(ExperimentalTestApi::class)

package com.ziaee.zabankhan.assistant

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import com.ziaee.zabankhan.app.AppContainer
import com.ziaee.zabankhan.app.LocalAppContainer
import com.ziaee.zabankhan.data.FileSecretStore
import com.ziaee.zabankhan.data.SettingsRepository
import com.ziaee.zabankhan.data.createPrefsStore
import com.ziaee.zabankhan.data.desktopDatabase
import com.ziaee.zabankhan.ui.DesktopEnvironment
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class AssistantFeedbackCacheTest {
    @Test
    fun paidFeedbackComesBackWithoutAnotherRequest() = runComposeUiTest {
        val directory = Files.createTempDirectory("zabankhan-feedback-").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        var requests = 0
        var fail = false
        val http = HttpClient(MockEngine {
            requests++
            if (fail) respond("{}", HttpStatusCode.InternalServerError)
            else respond("""{"choices":[{"message":{"content":"answer number $requests"}}]}""")
        })
        val db = desktopDatabase(directory.resolve("app.db").absolutePath)
        val settings = SettingsRepository(createPrefsStore(directory.resolve("a.preferences_pb").path, scope), scope, FileSecretStore(directory.resolve("secrets").toPath()))
        val container = AppContainer(db, settings, http)
        var open by mutableStateOf(true)
        var text by mutableStateOf("Bonjour")
        fun shown(answer: String) = waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(answer, substring = true).fetchSemanticsNodes().isNotEmpty() }
        fun gone(answer: String) = waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(answer, substring = true).fetchSemanticsNodes().isEmpty() }
        try {
            val initial = runBlocking { settings.setLlm("OPENROUTER", "key", "model"); settings.current() }
            setContent {
                CompositionLocalProvider(LocalAppContainer provides container) {
                    val current by settings.settings.collectAsState(initial)
                    DesktopEnvironment { if (open) AssistantFeedbackPanel("task", text, "fr", current, buttonLabel = "Get feedback") }
                }
            }
            shown("Get feedback")
            waitForIdle()
            onNodeWithText("Get feedback").performClick()
            shown("answer number 1")
            waitUntil(timeoutMillis = 5_000) { runBlocking { container.feedbackCache.sizeBytes() } > 0 }

            open = false; gone("answer number 1")
            open = true; shown("answer number 1")
            assertEquals(1, requests)

            text = "Bonsoir"; gone("answer number 1"); shown("Get feedback")
            text = "Bonjour"; shown("answer number 1")
            assertEquals(1, requests)

            onNodeWithText("Ask again").performClick()
            shown("answer number 2")
            fail = true
            waitForIdle()
            onNodeWithText("Ask again").performClick()
            waitUntil(timeoutMillis = 15_000) { requests > 2 }
            shown("answer number 2")
        } finally {
            scope.cancel(); db.close(); http.close(); directory.deleteRecursively()
        }
    }
}
