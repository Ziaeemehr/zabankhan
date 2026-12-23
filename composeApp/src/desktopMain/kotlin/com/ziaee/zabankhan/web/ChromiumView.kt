package com.ziaee.zabankhan.web

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed as keyAltPressed
import androidx.compose.ui.input.key.isCtrlPressed as keyCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed as keyMetaPressed
import androidx.compose.ui.input.key.isShiftPressed as keyShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.nativeKeyLocation
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import org.cef.CefApp
import org.cef.CefClient
import org.cef.browser.CefRequestContext
import org.cef.browser.ComposeCefBrowser
import org.cef.handler.CefRequestContextHandler
import java.awt.Cursor
import java.awt.GraphicsEnvironment
import java.awt.Point
import java.awt.Rectangle
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import kotlin.math.roundToInt

@Composable
internal fun rememberChromiumBrowser(
    url: String,
    onFailure: (Throwable) -> Unit,
    beforeDispose: () -> Unit = {},
    requestHandler: CefRequestContextHandler? = null,
    configure: (CefClient, ComposeCefBrowser) -> Unit,
): State<ComposeCefBrowser?> {
    val state = remember(url) { mutableStateOf<ComposeCefBrowser?>(null) }
    val failure = rememberUpdatedState(onFailure)
    LaunchedEffect(state) {
        var client: CefClient? = null
        var browser: ComposeCefBrowser? = null
        var context: CefRequestContext? = null
        try {
            client = ChromiumRuntime.get().createClient()
            check(CefApp.getState() == CefApp.CefAppState.INITIALIZED) { "Chromium initialization failed" }
            context = requestHandler?.let(CefRequestContext::createContext)
            browser = ComposeCefBrowser(client, url, beforeDispose, context = context)
            configure(client, browser)
            state.value = browser
            awaitCancellation()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failure.value(error)
        } catch (error: LinkageError) {
            failure.value(error)
        } finally {
            if (browser == null) {
                beforeDispose()
                context?.dispose()
                client?.let(ChromiumRuntime::release)
            } else {
                browser.dispose()
            }
        }
    }
    return state
}

@Composable
internal fun ChromiumView(browserState: State<ComposeCefBrowser?>, modifier: Modifier, interactive: Boolean) {
    val browser = browserState.value
    val scale = LocalDensity.current.density.toDouble()
    val focus = remember(browser) { FocusRequester() }
    val input = if (browser != null && interactive) {
        Modifier.pointerHoverIcon(PointerIcon(Cursor.getPredefinedCursor(browser.cursorType)))
            .focusRequester(focus)
            .onFocusChanged { browser.focus(it.isFocused) }
            .onKeyEvent { event ->
                val id = when (event.type) {
                    KeyEventType.KeyDown -> KeyEvent.KEY_PRESSED
                    KeyEventType.KeyUp -> KeyEvent.KEY_RELEASED
                    else -> KeyEvent.KEY_TYPED
                }
                var modifiers = 0
                if (event.keyShiftPressed) modifiers = modifiers or InputEvent.SHIFT_DOWN_MASK
                if (event.keyCtrlPressed) modifiers = modifiers or InputEvent.CTRL_DOWN_MASK
                if (event.keyAltPressed) modifiers = modifiers or InputEvent.ALT_DOWN_MASK
                if (event.keyMetaPressed) modifiers = modifiers or InputEvent.META_DOWN_MASK
                browser.sendKey(id, event.key.nativeKeyCode, event.key.nativeKeyLocation, event.utf16CodePoint.toChar(), modifiers)
            }
            .focusable()
            .pointerInput(browser) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull() ?: continue
                        val (x, y) = change.position
                        val mouse = event.nativeEvent as? MouseEvent
                        if (event.type == PointerEventType.Press) focus.requestFocus()
                        if (event.type == PointerEventType.Scroll) {
                            val modifiers = mouse?.modifiersEx ?: 0
                            val wheel = mouse as? MouseWheelEvent
                            val vertical = change.scrollDelta.y
                            val horizontal = change.scrollDelta.x
                            if (vertical != 0f) {
                                browser.sendWheel(x, y, modifiers, wheel?.preciseWheelRotation ?: vertical.toDouble())
                            }
                            if (horizontal != 0f) {
                                browser.sendWheel(x, y, modifiers or InputEvent.SHIFT_DOWN_MASK, wheel?.preciseWheelRotation ?: horizontal.toDouble())
                            }
                        } else {
                            val id = when (event.type) {
                                PointerEventType.Press -> MouseEvent.MOUSE_PRESSED
                                PointerEventType.Release -> MouseEvent.MOUSE_RELEASED
                                PointerEventType.Enter, PointerEventType.Move ->
                                    if (mouse?.id == MouseEvent.MOUSE_DRAGGED) MouseEvent.MOUSE_DRAGGED else MouseEvent.MOUSE_MOVED
                                PointerEventType.Exit -> MouseEvent.MOUSE_EXITED
                                else -> continue
                            }
                            browser.sendMouse(id, x, y, mouse?.modifiersEx ?: 0, mouse?.button ?: MouseEvent.NOBUTTON, mouse?.clickCount ?: 0)
                        }
                        change.consume()
                    }
                }
            }
    } else Modifier

    Box(modifier.clipToBounds().then(input), contentAlignment = Alignment.Center) {
        if (browser != null) {
            Canvas(Modifier.matchParentSize().onGloballyPositioned { coordinates ->
                val position = coordinates.localToScreen(Offset.Zero)
                val origin = if (position == Offset.Unspecified) Point() else
                    Point((position.x / scale).roundToInt(), (position.y / scale).roundToInt())
                val environment = GraphicsEnvironment.getLocalGraphicsEnvironment()
                val monitor = environment.screenDevices.firstOrNull { it.defaultConfiguration.bounds.contains(origin) }
                    ?: environment.defaultScreenDevice
                browser.resize(coordinates.size.width, coordinates.size.height, scale, origin, Rectangle(monitor.defaultConfiguration.bounds))
            }) {
                if (browser.frameNumber != 0) drawIntoCanvas { browser.draw(it.nativeCanvas, size.width, size.height) }
            }
        }
        if (browser?.hasFrame != true) CircularProgressIndicator()
    }
}
