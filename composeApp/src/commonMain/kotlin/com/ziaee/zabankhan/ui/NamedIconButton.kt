package com.ziaee.zabankhan.ui

import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButtonColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.delay
import androidx.compose.material3.FilledIconButton as MaterialFilledIconButton
import androidx.compose.material3.FilledTonalIconButton as MaterialFilledTonalIconButton
import androidx.compose.material3.Icon as MaterialIcon
import androidx.compose.material3.IconButton as MaterialIconButton
import androidx.compose.material3.IconToggleButton as MaterialIconToggleButton

/*
 * Material's icon buttons and icon, under the same names. On the desktop, resting the pointer on a button shows the name that its
 * icon already gives to screen readers. Import these instead of the Material ones; on phones they change nothing.
 */

private val LocalButtonName = compositionLocalOf<MutableState<String?>?> { null }

private const val HOVER_DELAY_MS = 500L

@Composable
fun Icon(imageVector: ImageVector, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    NameButton(contentDescription)
    MaterialIcon(imageVector, contentDescription, modifier, tint)
}

@Composable
fun Icon(painter: Painter, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    NameButton(contentDescription)
    MaterialIcon(painter, contentDescription, modifier, tint)
}

@Composable
private fun NameButton(name: String?) {
    val button = LocalButtonName.current ?: return
    if (!name.isNullOrBlank()) SideEffect { button.value = name }
}

@Composable
fun IconButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: IconButtonColors = IconButtonDefaults.iconButtonColors(), content: @Composable () -> Unit,
) = WithHoverName(modifier, content) { m, c -> MaterialIconButton(onClick, m, enabled, colors, content = c) }

@Composable
fun FilledIconButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: IconButtonColors = IconButtonDefaults.filledIconButtonColors(), content: @Composable () -> Unit,
) = WithHoverName(modifier, content) { m, c -> MaterialFilledIconButton(onClick, m, enabled, colors = colors, content = c) }

@Composable
fun FilledTonalIconButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: IconButtonColors = IconButtonDefaults.filledTonalIconButtonColors(), content: @Composable () -> Unit,
) = WithHoverName(modifier, content) { m, c -> MaterialFilledTonalIconButton(onClick, m, enabled, colors = colors, content = c) }

@Composable
fun IconToggleButton(
    checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    colors: IconToggleButtonColors = IconButtonDefaults.iconToggleButtonColors(), content: @Composable () -> Unit,
) = WithHoverName(modifier, content) { m, c -> MaterialIconToggleButton(checked, onCheckedChange, m, enabled, colors, content = c) }

/** The tooltip sits inside the button, so size, weight and alignment modifiers still act on the button itself. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WithHoverName(
    modifier: Modifier,
    content: @Composable () -> Unit,
    button: @Composable (Modifier, @Composable () -> Unit) -> Unit,
) {
    if (!LocalDesktopLayout.current) return button(modifier, content)
    val name = remember { mutableStateOf<String?>(null) }
    val pointer = remember { MutableInteractionSource() }
    val hovered by pointer.collectIsHoveredAsState()
    val tooltip = rememberTooltipState(isPersistent = true)
    LaunchedEffect(hovered) {
        if (hovered) {
            delay(HOVER_DELAY_MS)
            if (name.value != null) tooltip.show()
        } else tooltip.dismiss()
    }
    button(modifier.hoverable(pointer)) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
            tooltip = { PlainTooltip { Text(name.value.orEmpty()) } },
            state = tooltip,
            focusable = false,
            enableUserInput = false,
        ) {
            Box(contentAlignment = Alignment.Center) { CompositionLocalProvider(LocalButtonName provides name, content = content) }
        }
    }
}
