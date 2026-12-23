package com.ziaee.zabankhan.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.backhandler.BackGestureDispatcher
import androidx.compose.ui.backhandler.LocalBackGestureDispatcher

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
private class EscapeBackDispatcher : BackGestureDispatcher() {
    fun back(): Boolean {
        // A screen that is animating out is still registered; it must not go back a second time.
        val listener = activeListener?.takeIf { it.active } ?: return false
        listener.onStarted()
        listener.onCompleted()
        return true
    }
}

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
@Composable
internal fun DesktopEnvironment(content: @Composable () -> Unit) {
    val dispatcher = remember { EscapeBackDispatcher() }
    CompositionLocalProvider(
        LocalDesktopLayout provides true,
        LocalBackGestureDispatcher provides dispatcher,
        LocalDesktopBack provides dispatcher::back,
        content = content,
    )
}
