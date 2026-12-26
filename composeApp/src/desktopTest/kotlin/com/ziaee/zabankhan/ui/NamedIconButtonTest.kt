package com.ziaee.zabankhan.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class NamedIconButtonTest {
    private fun hover(desktop: Boolean, enabled: Boolean, shown: Int) = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalDesktopLayout provides desktop) {
                IconButton(onClick = {}, modifier = Modifier.size(40.dp), enabled = enabled) { Icon(Icons.Default.Settings, "Settings") }
            }
        }
        val button = onNodeWithContentDescription("Settings")
        button.assertHeightIsEqualTo(40.dp)
        onAllNodesWithText("Settings").assertCountEquals(0)
        button.performMouseInput { moveTo(center) }
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
        onAllNodesWithText("Settings").assertCountEquals(shown)
        button.performMouseInput { moveTo(Offset(300f, 300f)) }
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
        onAllNodesWithText("Settings").assertCountEquals(0)
    }

    @Test fun hoverShowsTheNameOnTheDesktop() = hover(desktop = true, enabled = true, shown = 1)
    @Test fun disabledButtonsHaveNamesToo() = hover(desktop = true, enabled = false, shown = 1)
    @Test fun phonesShowNothing() = hover(desktop = false, enabled = true, shown = 0)
}
