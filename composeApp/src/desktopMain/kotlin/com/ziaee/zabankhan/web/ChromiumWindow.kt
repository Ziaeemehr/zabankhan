package com.ziaee.zabankhan.web

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import com.ziaee.zabankhan.ui.LocalVideoLevel
import com.ziaee.zabankhan.ui.VideoCovers
import java.awt.Component
import java.awt.EventQueue
import javax.swing.JFrame
import javax.swing.JLayeredPane
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import org.cef.CefApp
import org.cef.CefClient
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.handler.CefFocusHandler
import org.cef.handler.CefFocusHandlerAdapter
import org.cef.handler.CefLifeSpanHandlerAdapter

/** The window for pages that need a real browser window, or null where they are drawn off-screen. */
internal val LocalBrowserHost = staticCompositionLocalOf<JFrame?> { null }

/**
 * A page in a real browser window that lies exactly over this element. YouTube stops sending video after
 * about 45 seconds to an off-screen browser. The window lies above everything Compose draws, so it hides
 * while [VideoCovers] reports a menu or dialog over it.
 */
@Composable
internal fun ChromiumWindow(
    host: JFrame,
    url: String,
    onFailure: (Throwable) -> Unit,
    beforeDispose: () -> Unit,
    modifier: Modifier,
    configure: (client: CefClient, browser: CefBrowser, disposed: () -> Boolean) -> Unit,
) {
    var component by remember(url) { mutableStateOf<Component?>(null) }
    val failure by rememberUpdatedState(onFailure)
    LaunchedEffect(host, url) {
        var client: CefClient? = null
        var browser: CefBrowser? = null
        var created = false
        var disposed = false
        // The component joins the frame once and stays there: moving a native window to another parent destroys it.
        val pane = host.layeredPane
        fun remove(view: Component) {
            pane.remove(view)
            pane.repaint()
        }
        try {
            client = ChromiumRuntime.get().createClient()
            check(CefApp.getState() == CefApp.CefAppState.INITIALIZED) { "Chromium initialization failed" }
            // The keyboard stays with the app, whose shortcuts control the player.
            client.addFocusHandler(object : CefFocusHandlerAdapter() {
                override fun onSetFocus(browser: CefBrowser, source: CefFocusHandler.FocusSource) = true
            })
            val page = client.createBrowser(url, false, false)
            browser = page
            val view = page.uiComponent
            client.addLifeSpanHandler(object : CefLifeSpanHandlerAdapter() {
                override fun onBeforePopup(browser: CefBrowser, frame: CefFrame?, url: String?, name: String?) = true
                override fun onAfterCreated(browser: CefBrowser) { EventQueue.invokeLater { created = true } }
                override fun onBeforeClose(browser: CefBrowser) { EventQueue.invokeLater { remove(view) } }
            })
            configure(client, page) { disposed }
            view.isVisible = false
            pane.add(view, JLayeredPane.PALETTE_LAYER as Any)
            component = view
            awaitCancellation()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            failure(error)
        } catch (error: LinkageError) {
            failure(error)
        } finally {
            disposed = true
            component = null
            beforeDispose()
            browser?.let {
                it.uiComponent.isVisible = false
                // Otherwise closing the page asks the whole app window to close.
                it.setCloseAllowed()
                if (!created) remove(it.uiComponent)
            }
            client?.let(ChromiumRuntime::release)
        }
    }

    var bounds by remember { mutableStateOf(Rect.Zero) }
    val density by rememberUpdatedState(LocalDensity.current.density)
    val level by rememberUpdatedState(LocalVideoLevel.current)
    Box(modifier.background(Color.Black).onGloballyPositioned { bounds = it.boundsInWindow() }, contentAlignment = Alignment.Center) {
        if (component == null) CircularProgressIndicator()
    }
    val view = component
    LaunchedEffect(view) {
        if (view == null) return@LaunchedEffect
        snapshotFlow { Triple(bounds, density, !bounds.isEmpty && !VideoCovers.hide(level, bounds)) }.collect { (area, scale, shown) ->
            if (shown) {
                val x = (area.left / scale).roundToInt()
                val y = (area.top / scale).roundToInt()
                view.setBounds(x, y, (area.right / scale).roundToInt() - x, (area.bottom / scale).roundToInt() - y)
                view.validate()
            }
            view.isVisible = shown
        }
    }
}
