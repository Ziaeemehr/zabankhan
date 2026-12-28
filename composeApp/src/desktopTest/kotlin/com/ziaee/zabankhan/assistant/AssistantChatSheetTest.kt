@file:OptIn(ExperimentalTestApi::class)

package com.ziaee.zabankhan.assistant

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AssistantChatSheetTest {
    @Test
    fun enterSendsShiftEnterBreaksTheLineAndPartOfTheAnswerCanBeSelected() = runComposeUiTest {
        val directory = Files.createTempDirectory("zabankhan-chat-").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val http = HttpClient(MockEngine {
            respond("""{"choices":[{"message":{"content":"alpha beta gamma delta\nsecond line here"}}]}""")
        })
        val db = desktopDatabase(directory.resolve("app.db").absolutePath)
        val settings = SettingsRepository(createPrefsStore(directory.resolve("a.preferences_pb").path, scope), scope, FileSecretStore(directory.resolve("secrets").toPath()))
        val container = AppContainer(db, settings, http)
        try {
            runBlocking { settings.setLlm("OPENROUTER", "key", "model") }
            setContent {
                CompositionLocalProvider(LocalAppContainer provides container) {
                    DesktopEnvironment { AssistantChatSheet(null) {} }
                }
            }
            val field = onNode(hasSetTextAction())
            waitUntil(timeoutMillis = 5_000) { onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
            waitForIdle()
            field.assertIsFocused() // typing works without a click
            field.performTextInput("one")
            field.performKeyInput { keyDown(Key.ShiftLeft); pressKey(Key.Enter); keyUp(Key.ShiftLeft) }
            field.performTextInput("two")
            assertEquals("one\ntwo", field.fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text)
            field.performKeyInput { pressKey(Key.Enter) }
            waitUntil(timeoutMillis = 5_000) { onAllNodesWithText("alpha beta", substring = true).fetchSemanticsNodes().isNotEmpty() }
            waitForIdle()
            assertEquals("", field.fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text)

            // Down and across: the sheet must not take the drag away from the selection.
            val answer = onNodeWithText("alpha beta", substring = true)
            val top = answer.fetchSemanticsNode().boundsInRoot.top
            fun selectedPixels(text: String) = onNodeWithText(text, substring = true).captureToImage().toAwtImage()
                .let { image -> (0 until image.width).sumOf { x -> (0 until image.height).count { y -> image.getRGB(x, y).let { (it and 255) - (it shr 16 and 255) > 40 } } } }
            assertEquals(0, selectedPixels("alpha beta"))
            answer.performMouseInput {
                moveTo(Offset(30f, centerY)); press()
                repeat(6) { moveBy(Offset(5f, 6f)) }
                release()
            }
            waitForIdle()
            assertEquals(top, answer.fetchSemanticsNode().boundsInRoot.top)
            assertTrue(selectedPixels("alpha beta") > 100)
            assertTrue(selectedPixels("second line") > 100)
        } finally {
            scope.cancel(); db.close(); http.close(); directory.deleteRecursively()
        }
    }
}
