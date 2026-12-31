package com.ziaee.zabankhan.ui

import android.graphics.Color
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

@Composable
internal actual fun KeyboardResizeEffect(active: Boolean) {
    val view = LocalView.current
    val activity = LocalActivity.current?.window
    val dialog = (view.parent as? DialogWindowProvider)?.window
    val window = dialog ?: activity
    // A dialog window that wraps its content is first measured without the keyboard at every key press,
    // which sends a scrolled page back to the top. A full window keeps its size and gets the keyboard as an inset.
    LaunchedEffect(dialog, active) {
        if (dialog == null || !active) return@LaunchedEffect
        dialog.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        WindowCompat.setDecorFitsSystemWindows(dialog, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) dialog.attributes = dialog.attributes.apply {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        else dialog.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR)
        dialog.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS) // Without it the status bar stays black.
        @Suppress("DEPRECATION") // Before Android 15 the bars have the colours of the dialog theme.
        dialog.statusBarColor = Color.TRANSPARENT
        @Suppress("DEPRECATION")
        dialog.navigationBarColor = Color.TRANSPARENT
        // The page now lies under the system bars, so their icons need the same colour as on the other pages.
        if (activity != null) {
            val bars = WindowCompat.getInsetsController(activity, activity.decorView)
            WindowCompat.getInsetsController(dialog, dialog.decorView).apply {
                isAppearanceLightStatusBars = bars.isAppearanceLightStatusBars
                isAppearanceLightNavigationBars = bars.isAppearanceLightNavigationBars
            }
        }
    }
    DisposableEffect(window, active) {
        if (window == null || !active) return@DisposableEffect onDispose {}
        val before = window.attributes.softInputMode
        @Suppress("DEPRECATION") // Still the only switch that stops panning.
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        onDispose { window.setSoftInputMode(before) }
    }
}

internal actual val keyboardDialogProperties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
