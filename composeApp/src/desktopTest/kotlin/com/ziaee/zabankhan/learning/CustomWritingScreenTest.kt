package com.ziaee.zabankhan.learning

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.ziaee.zabankhan.app.*
import com.ziaee.zabankhan.data.*
import com.ziaee.zabankhan.ui.DesktopEnvironment
import com.ziaee.zabankhan.ui.theme.LightColors
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import kotlinx.coroutines.*
import java.nio.file.Files
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class CustomWritingScreenTest {
    @Test
    fun foldersOpenAndCloseAndANewTopicIsShownInItsFolder() = runDesktopComposeUiTest(420, 900) {
        val directory = Files.createTempDirectory("zabankhan-writing-").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val http = HttpClient(MockEngine { respond("{}") })
        val db = desktopDatabase(directory.resolve("app.db").absolutePath)
        val settings = SettingsRepository(createPrefsStore(directory.resolve("a.preferences_pb").path, scope), scope, FileSecretStore(directory.resolve("s").toPath()))
        val practice = settings.learningPractice
        fun shown(text: String) = waitUntil(timeoutMillis = 5_000) { onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        try {
            runBlocking {
                practice.updateCustomWriting("fr") { start ->
                    (listOf("Voyage", "Travail", "Santé", "Culture", "Famille", "École", "Cuisine", "Sport", "Environnement", "TCF tâche 2", "TCF tâche 3"))
                        .fold(start) { data, name -> data.withFolder(name) }
                        .withTopic(WritingTopic("a", "Mon dernier voyage", "Racontez votre dernier voyage.", "Voyage"))
                        .withTopic(WritingTopic("b", "", "Une question libre"))
                }
            }
            val owner = object : LifecycleOwner { override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED } }
            val vm = AppViewModel(AppContainer(db, settings, http))
            setContent {
                CompositionLocalProvider(LocalAppContainer provides vm.container, LocalLifecycleOwner provides owner) {
                    DesktopEnvironment { MaterialTheme(LightColors) {
                        Box(Modifier.fillMaxSize().background(LightColors.background)) { CustomWritingPractice(vm, practice, "fr", null) }
                    } }
                }
            }
            shown("Voyage"); shown("Une question libre")
            onNodeWithText("Mon dernier voyage").assertDoesNotExist()
            onNodeWithText("Voyage").performClick()
            shown("Mon dernier voyage")
            onNodeWithText("Une question libre").assertDoesNotExist()
            onNodeWithText("My topics").performClick()
            shown("Une question libre")

            onNodeWithText("New topic").performClick()
            shown("Question or topic")
            onNodeWithText("Question or topic").performTextInput("Décrivez votre métier.")
            onAllNodesWithText("No folder").onLast().performClick()
            waitForIdle()
            onAllNodesWithText("Cuisine").onLast().performClick()
            onNodeWithText("Save").performClick()
            shown("Décrivez votre métier.")
            onNodeWithText("Une question libre").assertDoesNotExist()
        } finally {
            scope.cancel(); db.close(); http.close(); directory.deleteRecursively()
        }
    }
}
