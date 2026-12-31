package com.ziaee.zabankhan.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.DialogProperties

@Composable
internal actual fun KeyboardResizeEffect(active: Boolean) = Unit

internal actual val keyboardDialogProperties = DialogProperties(usePlatformDefaultWidth = false)
