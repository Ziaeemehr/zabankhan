package com.ziaee.zabankhan.ui.theme

import androidx.compose.runtime.Composable

/** Keeps the clock and status icons readable when the app theme differs from the phone theme. */
@Composable internal expect fun SystemBarsEffect(mode: ThemeMode, dark: Boolean)
