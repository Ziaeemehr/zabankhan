package com.ziaee.zabankhan.ui

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

val LocalDesktopLayout = staticCompositionLocalOf { false }
/** Lets the open screen handle Esc one step at a time, like the phone back button. */
val LocalDesktopBack = staticCompositionLocalOf<() -> Boolean> { { false } }
val LocalSidePanel = staticCompositionLocalOf<SidePanelHost?> { null }

class SidePanelHost {
    internal class Slot(
        val owner: Any,
        val destination: LifecycleOwner?,
        val dismiss: () -> Unit,
        val content: @Composable () -> Unit,
    )

    internal var slot by mutableStateOf<Slot?>(null)
        private set

    internal fun show(
        owner: Any,
        destination: LifecycleOwner? = null,
        dismiss: () -> Unit,
        content: @Composable () -> Unit,
    ) {
        slot = Slot(owner, destination, dismiss, content)
    }

    internal fun clear(owner: Any) {
        if (slot?.owner === owner) slot = null
    }
}

internal val LocalDesktopDestination = compositionLocalOf<LifecycleOwner?> { null }
private val LocalDesktopInput = staticCompositionLocalOf<DesktopInput?> { null }

private class DesktopInput {
    val shortcuts = mutableMapOf<Any, Pair<LifecycleOwner, (KeyEvent) -> Boolean>>()
    var textInputSessions = 0
}

@Composable
internal fun isWideDesktop(): Boolean = LocalDesktopLayout.current &&
    with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() >= 840.dp }

@Composable
internal fun DesktopShortcuts(handle: (KeyEvent) -> Boolean) {
    val input = LocalDesktopInput.current ?: return
    val destination = LocalLifecycleOwner.current
    val latest by rememberUpdatedState(handle)
    DisposableEffect(input, destination) {
        val token = Any()
        input.shortcuts[token] = destination to { event -> latest(event) }
        onDispose { input.shortcuts.remove(token) }
    }
}

@Composable
internal fun desktopTextInputActive(): () -> Boolean {
    val input = LocalDesktopInput.current
    return { input != null && input.textInputSessions > 0 }
}

internal val KeyEvent.commandPressed: Boolean get() = isCtrlPressed || isMetaPressed

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun DesktopWorkspace(
    destination: LifecycleOwner?,
    wide: Boolean,
    limitContentWidth: Boolean,
    modifier: Modifier,
    rail: @Composable () -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    if (!LocalDesktopLayout.current) {
        content(modifier)
        return
    }

    val host = remember { SidePanelHost() }
    val slot = host.slot
    val panel = slot?.takeIf { wide && it.destination === destination }
    if (slot != null && slot.destination !== destination) SideEffect {
        host.clear(slot.owner)
        slot.dismiss()
    }
    val back = LocalDesktopBack.current
    val input = remember { DesktopInput() }
    val interceptor = remember(input) {
        PlatformTextInputInterceptor { request, next ->
            input.textInputSessions++
            try { next.startInputMethod(request) }
            finally { input.textInputSessions-- }
        }
    }
    val focus = remember { FocusRequester() }
    var hasFocus by remember { mutableStateOf(false) }
    LaunchedEffect(hasFocus) { if (!hasFocus) focus.requestFocus() }
    InterceptPlatformTextInput(interceptor) {
        CompositionLocalProvider(
            LocalDesktopInput provides input,
            LocalDesktopDestination provides destination,
            LocalSidePanel provides if (wide) host else null,
        ) {
            Row(
                modifier.fillMaxSize()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown || input.textInputSessions > 0) return@onPreviewKeyEvent false
                        if (event.key == Key.Escape && panel != null) {
                            panel.dismiss()
                            return@onPreviewKeyEvent true
                        }
                        input.shortcuts.values.toList().any { (owner, handle) -> owner === destination && handle(event) } ||
                            (event.key == Key.Escape && back())
                    }
                    .onFocusChanged { hasFocus = it.hasFocus }
                    .focusRequester(focus)
                    .focusable(),
            ) {
                if (wide) rail()
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
                    content(if (limitContentWidth) Modifier.widthIn(max = 840.dp).fillMaxSize() else Modifier.fillMaxSize())
                }
                if (panel != null) {
                    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
                    VerticalDivider()
                    Surface(Modifier.width(minOf(400.dp, width * .45f)).fillMaxHeight()) {
                        panel.content()
                    }
                }
            }
        }
    }
}

@Composable
internal fun Modifier.desktopSecondaryClick(onClick: () -> Unit): Modifier {
    if (!LocalDesktopLayout.current) return this
    val latest by rememberUpdatedState(onClick)
    return pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed &&
                    !event.buttons.isPrimaryPressed && event.changes.any { !it.isConsumed }
                ) {
                    event.changes.forEach { it.consume() }
                    latest()
                }
            }
        }
    }
}

@Composable
internal fun desktopStringResource(touch: StringResource, desktop: StringResource): String =
    stringResource(if (LocalDesktopLayout.current) desktop else touch)
