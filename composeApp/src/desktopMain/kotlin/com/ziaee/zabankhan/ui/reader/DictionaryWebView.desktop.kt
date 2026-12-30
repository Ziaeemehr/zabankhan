package com.ziaee.zabankhan.ui.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import com.ziaee.zabankhan.web.ChromiumView
import com.ziaee.zabankhan.web.rememberChromiumBrowser
import org.cef.browser.CefBrowser
import org.cef.browser.CefFrame
import org.cef.browser.ComposeCefBrowser
import org.cef.callback.CefBeforeDownloadCallback
import org.cef.callback.CefDownloadItem
import org.cef.callback.CefDownloadItemCallback
import org.cef.handler.CefDownloadHandlerAdapter
import org.cef.handler.CefLoadHandler
import org.cef.handler.CefLoadHandlerAdapter
import org.cef.handler.CefRequestContextHandler
import org.cef.handler.CefRequestHandler
import org.cef.handler.CefRequestHandlerAdapter
import org.cef.handler.CefResourceRequestHandlerAdapter
import org.cef.network.CefRequest
import java.awt.EventQueue

@Composable
actual fun DictionaryWebView(url: String, modifier: Modifier, onFailed: () -> Unit) {
    if (!isAllowedDictionaryUrl(url)) {
        LaunchedEffect(url) { onFailed() }
        return
    }

    val onFailedState = rememberUpdatedState(onFailed)
    fun reportFailure(browser: CefBrowser?) = EventQueue.invokeLater {
        if ((browser as? ComposeCefBrowser)?.disposed != true) onFailedState.value()
    }
    val requestHandler = remember(onFailedState) {
        // A request-context handler also sees requests made without a browser or frame, such as service workers.
        val resources = object : CefResourceRequestHandlerAdapter() {
            override fun onBeforeResourceLoad(browser: CefBrowser?, frame: CefFrame?, request: CefRequest): Boolean {
                val blocked = !isAllowedDictionaryUrl(request.url)
                if (blocked && request.resourceType == CefRequest.ResourceType.RT_MAIN_FRAME) reportFailure(browser)
                return blocked
            }
        }
        CefRequestContextHandler { _, _, _, _, _, _, _ -> resources }
    }
    val state = rememberChromiumBrowser(url, onFailure = { onFailedState.value() }, requestHandler = requestHandler) { client, _ ->
        client.addRequestHandler(object : CefRequestHandlerAdapter() {
            override fun onBeforeBrowse(browser: CefBrowser, frame: CefFrame, request: CefRequest, gesture: Boolean, redirect: Boolean): Boolean {
                val blocked = !isAllowedDictionaryUrl(request.url)
                if (blocked && frame.isMain) reportFailure(browser)
                return blocked
            }

            override fun onRenderProcessTerminated(
                browser: CefBrowser, status: CefRequestHandler.TerminationStatus, code: Int, text: String?,
            ) {
                reportFailure(browser)
            }
        })
        client.addLoadHandler(object : CefLoadHandlerAdapter() {
            override fun onLoadEnd(browser: CefBrowser, frame: CefFrame, status: Int) {
                if (!frame.isMain) return
                if (isDictionaryHttpFailure(status)) reportFailure(browser)
                else if (isAllowedDictionaryUrl(frame.url)) frame.executeJavaScript(DICTIONARY_AD_CSS_SCRIPT, frame.url, 0)
            }

            override fun onLoadError(browser: CefBrowser, frame: CefFrame, code: CefLoadHandler.ErrorCode, text: String, url: String) {
                if (frame.isMain && code != CefLoadHandler.ErrorCode.ERR_ABORTED) reportFailure(browser)
            }
        })
        client.addDownloadHandler(object : CefDownloadHandlerAdapter() {
            override fun onBeforeDownload(browser: CefBrowser, item: CefDownloadItem, name: String, callback: CefBeforeDownloadCallback) = true

            override fun onDownloadUpdated(browser: CefBrowser, item: CefDownloadItem, callback: CefDownloadItemCallback) {
                callback.cancel()
            }
        })
    }
    ChromiumView(state, modifier, interactive = true)
}
