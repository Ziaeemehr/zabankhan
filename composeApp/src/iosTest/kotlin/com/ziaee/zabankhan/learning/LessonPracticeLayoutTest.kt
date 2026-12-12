package com.ziaee.zabankhan.learning

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.ziaee.zabankhan.resources.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class LessonPracticeLayoutTest {
    private class Store : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    private fun question(id: String, prompt: String) = DialogueQuestion(
        id,
        reorder = ReorderExercise(id, "Je parle français", listOf("parle", "français", "Je"), mapOf("fr" to prompt, "fa" to "مرتب کن")),
    )

    @Test
    fun tappingTheOptionTextSelectsTheWholeRow() = runComposeUiTest {
        val label = "Un café, s’il vous plaît."
        setContent {
            MaterialTheme {
                var picked by remember { mutableStateOf(false) }
                Box(Modifier.size(350.dp, 120.dp)) {
                    LessonChoiceOption(label, picked, revealResult = null, enabled = true) { picked = true }
                }
            }
        }
        val row = onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        row.assertIsNotSelected()
        onNodeWithText(label, useUnmergedTree = true).performTouchInput { click() }
        row.assertIsSelected()
    }

    @Test
    fun resumedFeedbackIsAnnouncedAndNextIsReachableAtDoubleTextSize() = runComposeUiTest {
        val store = Store()
        val feedback = LessonFeedbackPrefs(store)
        val answers = LessonAnswerPrefs(store)
        val first = question("first", "Remettez les mots dans le bon ordre.")
        val second = question("second", "Remettez cette deuxième phrase dans le bon ordre.")
        val draft = LessonQuestionDraft(first.id, mapOf(first.id to "2,0,1"), checked = true)
        runBlocking {
            feedback.setMotion(false)
            answers.saveDraft("fr", "A1", "sample", draft)
        }
        lateinit var next: String
        lateinit var stop: String
        setContent {
            val nextLabel = stringResource(Res.string.learn_next_question)
            val stopLabel = stringResource(Res.string.learn_stop_feedback)
            val scope = rememberCoroutineScope()
            SideEffect {
                next = nextLabel
                stop = stopLabel
            }
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                MaterialTheme {
                    Box(Modifier.size(350.dp, 430.dp)) {
                        DialogueQuestionsContent(
                            "sample", "Pratique", listOf(first, second), {}, {}, "fa", "fr",
                            feedbackPrefs = feedback,
                            runAction = { block -> scope.launch { block() } },
                            lookup = { _, _ -> },
                            practice = draft,
                            savePractice = { answers.saveDraft("fr", "A1", "sample", it) },
                        )
                    }
                }
            }
        }
        waitForIdle()
        onNode(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)).assertExists()
        onNodeWithContentDescription(stop).assertDoesNotExist()
        onNodeWithText(next).performScrollTo().assertIsDisplayed().assertHasClickAction().performClick()
        onNodeWithText(second.reorder!!.prompt.getValue("fr")).assertExists()
        assertEquals(second.id, runBlocking { answers.readDraft("fr", "A1", "sample") }.questionId)
    }
}
