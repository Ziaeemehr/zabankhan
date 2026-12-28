@file:OptIn(ExperimentalTestApi::class)

package com.ziaee.zabankhan.ui

import androidx.compose.ui.test.*
import com.ziaee.zabankhan.content.ZipArchive
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.speech.VoskModelManager
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import java.util.Locale
import kotlin.test.*

class SpeechModelCheckTest {
    private val language = requireNotNull(Languages.byCode("it"))
    private val manager = VoskModelManager(language)

    private val locale = Locale.getDefault()

    @BeforeTest fun setUp() { Locale.setDefault(Locale.ENGLISH); removeModel() }
    @AfterTest fun tearDown() { Locale.setDefault(locale); removeModel() }
    private fun removeModel() = runBlocking { manager.deleteAndUnload() }

    @Test fun missingModelIsOfferedAndInstalled() = runComposeUiTest {
        val zip = ZipArchive.writeStored(mapOf("m/am/final.mdl" to byteArrayOf(1), "m/conf/model.conf" to byteArrayOf(2)))
        var online = false
        val http = HttpClient(MockEngine { if (online) respond(zip) else respond("", HttpStatusCode.NotFound) })
        lateinit var ready: () -> Boolean
        setContent { ready = rememberSpeechModelCheck(http, language) }
        val button = hasClickAction() and hasText("Download")

        onNode(button).assertDoesNotExist()
        runOnIdle { assertFalse(ready()) }
        onNode(button).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("Download failed", substring = true)).fetchSemanticsNodes().isNotEmpty() }

        online = true
        onNode(button).performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(button).fetchSemanticsNodes().isEmpty() && manager.isInstalled() }
        runOnIdle { assertTrue(ready()) }
    }
}
