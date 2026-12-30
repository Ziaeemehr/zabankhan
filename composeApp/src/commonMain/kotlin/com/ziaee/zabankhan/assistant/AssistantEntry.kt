package com.ziaee.zabankhan.assistant

import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.collectIsPressedAsState
import com.ziaee.zabankhan.app.LocalAppContainer
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.assistant_ask_fab
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

/** A chat about no particular text, kept per learning language. */
internal fun generalAssistantContext(languageCode: String) = AssistantContext("", "", languageCode, threadKey = "general:$languageCode")

/** Floating "ask assistant" button; opens the chat sheet with [context] (evaluated on click). Hidden when nothing is available. */
@Composable
fun AssistantFab(modifier: Modifier = Modifier, toolbar: Boolean = false, context: suspend () -> AssistantContext?) = AssistantAccess(context) { _, onClick ->
    // toolbar = true: a plain icon in a top bar, for screens (PDF) where a floating button would cover the page.
    if (toolbar) IconButton(onClick = onClick, modifier = modifier) { Icon(AssistantIcon, stringResource(Res.string.assistant_ask_fab), Modifier.size(20.dp)) }
    else {
        // Motion: the button tilts while pressed and springs back.
        val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        val pressed by press.collectIsPressedAsState()
        val tilt by androidx.compose.animation.core.animateFloatAsState(if (pressed) -12f else 0f,
            androidx.compose.animation.core.spring(dampingRatio = .4f, stiffness = 500f), label = "fab tilt")
        SmallFloatingActionButton(onClick = onClick, interactionSource = press,
            modifier = modifier.graphicsLayer { rotationZ = tilt; scaleX = 1f + tilt / -120f; scaleY = 1f + tilt / -120f }) {
        Icon(AssistantIcon, stringResource(Res.string.assistant_ask_fab))
        }
    }
}

/** Shows [trigger] when an assistant is available, and the chat sheet once it is clicked. */
@Composable
internal fun AssistantAccess(context: suspend () -> AssistantContext?, trigger: @Composable (shown: Boolean, onClick: () -> Unit) -> Unit) {
    val container = LocalAppContainer.current
    val service = container.assistantService
    val settings by container.settings.settings.collectAsState(null)
    var open by remember { mutableStateOf<AssistantContext?>(null) }
    val scope = rememberCoroutineScope()
    var shown by remember { mutableStateOf(false) }
    val available = settings?.let { service.chosenProvider(it) != null } == true || service.offline.isSupported
    if (!available) return
    trigger(shown) { scope.launch { open = context(); shown = true } }
    if (shown) AssistantChatSheet(open) { shown = false }
}
