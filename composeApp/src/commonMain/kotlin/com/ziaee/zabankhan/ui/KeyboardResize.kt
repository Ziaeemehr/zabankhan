package com.ziaee.zabankhan.ui

import androidx.compose.runtime.Composable

/** For screens that make room with imePadding: Android must not also push the whole window up under the status bar. */
@Composable
internal expect fun KeyboardResizeEffect(active: Boolean = true)
