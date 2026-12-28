package com.ziaee.zabankhan.watch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import com.ziaee.zabankhan.web.ChromiumView
import com.ziaee.zabankhan.web.ChromiumWindow
import com.ziaee.zabankhan.web.LocalBrowserHost
import com.ziaee.zabankhan.web.rememberChromiumBrowser
import org.cef.CefClient
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.browser.CefMessageRouter
import org.cef.callback.CefCallback
import org.cef.callback.CefQueryCallback
import org.cef.callback.CefResourceReadCallback
import org.cef.handler.CefLoadHandler
import org.cef.handler.CefLoadHandlerAdapter
import org.cef.handler.CefMessageRouterHandlerAdapter
import org.cef.handler.CefRequestHandler
import org.cef.handler.CefRequestHandlerAdapter
import org.cef.handler.CefResourceHandler
import org.cef.handler.CefResourceHandlerAdapter
import org.cef.handler.CefResourceRequestHandlerAdapter
import org.cef.misc.BoolRef
import org.cef.misc.IntRef
import org.cef.misc.StringRef
import org.cef.network.CefRequest
import org.cef.network.CefResponse
import java.awt.EventQueue
import java.awt.Frame
import java.awt.KeyboardFocusManager
import java.awt.Window
import java.awt.event.WindowStateListener

private const val PLAYER_URL = "https://www.youtube-nocookie.com/zabankhan-player"
private const val WATCH_BRIDGE = """<script>
window.WatchBridge = {
  ready: () => watchQuery('ready'),
  time: (seconds, request) => watchQuery('time:' + seconds + ':' + request),
  duration: (seconds) => watchQuery('duration:' + seconds),
  state: (state) => watchQuery('state:' + state),
  error: (code) => watchQuery('error:' + code)
};
function watchQuery(request) { window.cefQuery({request: request}); }
</script>"""

@Composable
actual fun YoutubePlayer(videoId: String, onController: (VideoController) -> Unit, modifier: Modifier, interactive: Boolean) {
    key(videoId, interactive) {
        val controller = remember { IframeController() }
        LaunchedEffect(controller) { onController(controller) }
        PauseOnMinimize(controller)
        val onFailure: (Throwable) -> Unit = { controller.error.value = it.message ?: "Chromium initialization failed" }
        fun configure(client: CefClient, browser: CefBrowser, disposed: () -> Boolean) {
            val html = youtubePlayerHtml(videoId, interactive, controls = interactive).replace("</head>", "$WATCH_BRIDGE</head>").encodeToByteArray()
            val playerDocument = object : CefResourceRequestHandlerAdapter() {
                override fun getResourceHandler(browser: CefBrowser?, frame: CefFrame?, request: CefRequest): CefResourceHandler? =
                    if (request.url == PLAYER_URL) PlayerDocument(html) else null
            }
            fun reportFailure(message: String) = EventQueue.invokeLater {
                if (!disposed()) controller.error.value = message
            }
            client.addRequestHandler(object : CefRequestHandlerAdapter() {
                override fun onBeforeBrowse(browser: CefBrowser, frame: CefFrame, request: CefRequest, gesture: Boolean, redirect: Boolean) =
                    frame.isMain && request.url != PLAYER_URL

                override fun getResourceRequestHandler(
                    browser: CefBrowser?, frame: CefFrame?, request: CefRequest, navigation: Boolean, download: Boolean,
                    initiator: String?, disableDefaultHandling: BoolRef,
                ) = if (request.url == PLAYER_URL) playerDocument else null

                override fun onRenderProcessTerminated(
                    browser: CefBrowser, status: CefRequestHandler.TerminationStatus, code: Int, text: String?,
                ) {
                    reportFailure(text?.takeIf(String::isNotBlank) ?: status.name)
                }
            })
            client.addLoadHandler(object : CefLoadHandlerAdapter() {
                override fun onLoadError(browser: CefBrowser, frame: CefFrame, code: CefLoadHandler.ErrorCode, text: String, url: String) {
                    if (frame.isMain && url == PLAYER_URL) reportFailure(text.ifBlank { code.name })
                }
            })
            client.addMessageRouter(CefMessageRouter.create(WatchQueries(browser, disposed, controller)))
            controller.evaluate = { browser.executeJavaScript(it, PLAYER_URL, 0) }
        }
        val host = LocalBrowserHost.current
        if (host != null) ChromiumWindow(host, PLAYER_URL, onFailure, controller::close, modifier, ::configure)
        else {
            val state = rememberChromiumBrowser(PLAYER_URL, onFailure, controller::close) { client, browser ->
                configure(client, browser) { browser.disposed }
            }
            ChromiumView(state, modifier, interactive)
        }
    }
}

@Composable
private fun PauseOnMinimize(controller: IframeController) {
    val focused = LocalWindowInfo.current.isWindowFocused
    val owner = remember(controller) { mutableStateOf<Frame?>(null) }
    LaunchedEffect(focused) {
        if (focused || owner.value == null) {
            val active = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow
            owner.value = generateSequence(active) { it.owner }.filterIsInstance<Frame>().firstOrNull()
                ?: Window.getWindows().filterIsInstance<Frame>().singleOrNull { it.isShowing }
                ?: owner.value
        }
    }
    val frame = owner.value
    DisposableEffect(frame, controller) {
        val listener = WindowStateListener { event ->
            if (event.newState and Frame.ICONIFIED != 0) controller.pause()
        }
        frame?.addWindowStateListener(listener)
        if (frame != null && frame.extendedState and Frame.ICONIFIED != 0) controller.pause()
        onDispose { frame?.removeWindowStateListener(listener) }
    }
}

private class WatchQueries(
    private val player: CefBrowser,
    private val disposed: () -> Boolean,
    private val controller: IframeController,
) : CefMessageRouterHandlerAdapter() {
    override fun onQuery(
        browser: CefBrowser, frame: CefFrame, queryId: Long, request: String, persistent: Boolean, callback: CefQueryCallback,
    ): Boolean {
        if (browser !== player || !frame.isMain || frame.url != PLAYER_URL || persistent) return false
        val parts = request.split(':', limit = 3)
        val action: () -> Unit = when (parts[0]) {
            "ready" -> controller::onReady
            "time" -> {
                val seconds = parts.getOrNull(1)?.toDoubleOrNull() ?: return false
                val seek = parts.getOrNull(2)?.toIntOrNull() ?: return false
                { controller.onTime(seconds, seek) }
            }
            "duration" -> {
                val seconds = parts.getOrNull(1)?.toDoubleOrNull() ?: return false
                { controller.onDuration(seconds) }
            }
            "state", "error" -> {
                val code = parts.getOrNull(1)?.toIntOrNull() ?: return false
                { if (parts[0] == "state") controller.onState(code) else controller.onError(code) }
            }
            else -> return false
        }
        callback.success("")
        EventQueue.invokeLater { if (!disposed()) action() }
        return true
    }
}

private class PlayerDocument(private val html: ByteArray) : CefResourceHandlerAdapter() {
    private var offset = 0

    override fun open(request: CefRequest, handleRequest: BoolRef, callback: CefCallback): Boolean {
        handleRequest.set(true)
        return true
    }

    override fun getResponseHeaders(response: CefResponse, length: IntRef, redirect: StringRef) {
        response.status = 200
        response.statusText = "OK"
        response.mimeType = "text/html"
        response.setHeaderByName("Content-Type", "text/html; charset=utf-8", true)
        response.setHeaderByName("Referrer-Policy", "strict-origin-when-cross-origin", true)
        response.setHeaderByName("Cache-Control", "no-store", true)
        length.set(html.size)
    }

    override fun read(data: ByteArray, count: Int, bytesRead: IntRef, callback: CefResourceReadCallback): Boolean {
        val size = minOf(count, data.size, html.size - offset)
        html.copyInto(data, endIndex = offset + size, startIndex = offset)
        offset += size
        bytesRead.set(size)
        return size > 0
    }
}
