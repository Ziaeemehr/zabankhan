@file:OptIn(ExperimentalTestApi::class)

package com.ziaee.zabankhan.speech

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class TapToRecordTest {
    private val log = mutableListOf<String>()
    private var recording by mutableStateOf(false)
    private var visible by mutableStateOf(true)

    private fun check(actions: SemanticsNodeInteraction.(ComposeUiTest) -> Unit) = runComposeUiTest {
        setContent {
            if (visible) Box(Modifier.testTag("mic").size(50.dp).tapToRecord(
                recording,
                { log += "start"; recording = true; true },
                { log += "release"; recording = false },
                { log += "cancel"; recording = false },
            ))
        }
        onNodeWithTag("mic").actions(this)
        waitForIdle()
    }

    @Test fun mouseClickStartsAndTheNextClickStops() = check {
        performMouseInput { click() }
        it.waitForIdle()
        assertEquals(listOf("start"), log)
        performMouseInput { click() }
        assertEquals(listOf("start", "release"), log)
    }

    @Test fun clickAfterTheRecorderStoppedByItselfStartsAgain() = check {
        performMouseInput { click() }
        recording = false
        it.waitForIdle()
        performMouseInput { click() }
        assertEquals(listOf("start", "start"), log)
    }

    @Test fun oneTouchStartsAndTheNextTouchStops() = check {
        performTouchInput { click() }
        it.waitForIdle()
        assertEquals(listOf("start"), log)
        performTouchInput { click() }
        assertEquals(listOf("start", "release"), log)
    }

    @Test fun leavingTheScreenCancels() = check {
        performMouseInput { click() }
        it.waitForIdle()
        visible = false
        it.waitForIdle()
        assertEquals(listOf("start", "cancel"), log)
    }
}
