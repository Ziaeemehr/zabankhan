package com.ziaee.zabankhan.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.DialogProperties

/**
 * For screens that make room with imePadding: Android must not also push the whole window up under the status bar.
 * A dialog goes edge to edge, so its content needs safeDrawingPadding.
 */
@Composable
internal expect fun KeyboardResizeEffect(active: Boolean = true)

/** For a full-screen dialog with [KeyboardResizeEffect]. With the default, Compose undoes the resize mode each time the dialog recomposes. */
internal expect val keyboardDialogProperties: DialogProperties
