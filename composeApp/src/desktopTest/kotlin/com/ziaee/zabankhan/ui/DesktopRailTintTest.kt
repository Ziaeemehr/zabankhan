package com.ziaee.zabankhan.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.ziaee.zabankhan.ui.theme.DarkColors
import com.ziaee.zabankhan.ui.theme.LightColors
import kotlin.test.Test
import kotlin.test.assertTrue

class DesktopRailTintTest {
    private fun contrast(a: Color, b: Color): Float {
        val (low, high) = listOf(a.luminance(), b.luminance()).sorted()
        return (high + .05f) / (low + .05f)
    }

    @Test fun everyIconIsReadableSelectedOrNotInBothThemes() {
        val routes = listOf("home", "library", "learn", "dictionary", "review", RAIL_ASSISTANT, RAIL_ADD_STUDY_TIME, railProgress.route) +
            railTools("fr").map { it.route }
        listOf(LightColors, DarkColors).flatMap { listOf(it, homeLibraryColors(it)) }.forEach { colors ->
            routes.forEach { route ->
                val tint = railTint(route, colors.surface)
                assertTrue(contrast(tint, colors.surface) >= 3f, route)
                assertTrue(contrast(tint, tint.copy(alpha = .18f).compositeOver(colors.surface)) >= 3f, "$route selected")
            }
        }
    }
}
