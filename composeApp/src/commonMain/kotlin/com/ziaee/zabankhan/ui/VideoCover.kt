package com.ziaee.zabankhan.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned

/** True where YouTube plays in a window of the system, which always lies above everything Compose draws. */
val LocalNativeVideo = staticCompositionLocalOf { false }

/** A player inside a dialog has a higher level than the screen below, so that the dialog hides only the latter. */
internal val LocalVideoLevel = compositionLocalOf { 0 }

/** The menus and dialogs that a native video has to make room for. */
internal object VideoCovers {
    private data class Cover(val level: Int, val bounds: Rect?)
    private val covers = mutableStateMapOf<Any, Cover>()

    /** Without [bounds] the cover takes the whole window. */
    fun set(key: Any, level: Int, bounds: Rect?) { covers[key] = Cover(level, bounds) }
    fun remove(key: Any) { covers.remove(key) }
    fun hide(level: Int, video: Rect): Boolean =
        covers.values.any { it.level > level && (it.bounds == null || it.bounds.overlaps(video)) }
}

/** Belongs next to a dialog or sheet: hides native videos below it while it is open. */
@Composable
internal fun CoversVideo() {
    val key = remember { Any() }
    val level = LocalVideoLevel.current + 1
    DisposableEffect(key, level) {
        VideoCovers.set(key, level, null)
        onDispose { VideoCovers.remove(key) }
    }
}

/** Belongs inside a menu or floating panel: hides a native video only where the parent overlaps it. */
@Composable
internal fun ParentCoversVideo() {
    val key = remember { Any() }
    val level = LocalVideoLevel.current + 1
    DisposableEffect(key) { onDispose { VideoCovers.remove(key) } }
    Spacer(Modifier.onGloballyPositioned { place ->
        place.parentLayoutCoordinates?.let { VideoCovers.set(key, level, it.boundsInWindow()) }
    })
}
