@file:OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)

package com.ziaee.zabankhan.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers

class DesktopBackTest {
    @Test
    fun escapeClosesTheInnerPageBeforeTheScreen() {
        val closed = mutableListOf<String>()
        SwingUtilities.invokeAndWait {
            val owner = object : LifecycleOwner { override val lifecycle = LifecycleRegistry.createUnsafe(this) }
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
            var inner by mutableStateOf(true)
            val scene = ImageComposeScene(200, 200, coroutineContext = Dispatchers.Unconfined) {
                CompositionLocalProvider(LocalLifecycleOwner provides owner) { DesktopEnvironment {
                    BackHandler { closed += "screen" }
                    DesktopWorkspace(null, wide = false, limitContentWidth = false, modifier = Modifier, rail = {}) {
                        BackHandler(enabled = inner) { closed += "inner"; inner = false }
                        Box(it.fillMaxSize())
                    }
                } }
            }
            try {
                repeat(3) { frame -> scene.render(frame * 16_000_000L) }
                repeat(2) { press ->
                    scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyDown))
                    scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyUp))
                    repeat(3) { frame -> scene.render((3 + press * 3 + frame) * 16_000_000L) }
                }
            } finally {
                scene.close()
            }
        }
        assertEquals(listOf("inner", "screen"), closed)
    }

    @Test
    fun escapeIsIgnoredByAScreenThatIsLeaving() {
        val closed = mutableListOf<String>()
        SwingUtilities.invokeAndWait {
            val owner = object : LifecycleOwner { override val lifecycle = LifecycleRegistry.createUnsafe(this) }
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
            val scene = ImageComposeScene(200, 200, coroutineContext = Dispatchers.Unconfined) {
                CompositionLocalProvider(LocalLifecycleOwner provides owner) { DesktopEnvironment {
                    DesktopWorkspace(null, wide = false, limitContentWidth = false, modifier = Modifier, rail = {}) {
                        BackHandler { closed += "screen"; owner.lifecycle.currentState = Lifecycle.State.CREATED }
                        Box(it.fillMaxSize())
                    }
                } }
            }
            try {
                repeat(3) { frame -> scene.render(frame * 16_000_000L) }
                repeat(2) { press ->
                    scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyDown))
                    scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyUp))
                    repeat(3) { frame -> scene.render((3 + press * 3 + frame) * 16_000_000L) }
                }
            } finally {
                scene.close()
            }
        }
        assertEquals(listOf("screen"), closed)
    }
}
