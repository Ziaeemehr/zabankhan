package com.ziaee.zabankhan.assistant

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.ziaee.zabankhan.app.LocalAppContainer
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.assistant_ask_fab
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Floating "ask assistant" button; opens the chat sheet with [context] (evaluated on click). Hidden when nothing is available. */
@Composable
fun AssistantFab(modifier: Modifier = Modifier, toolbar: Boolean = false, context: suspend () -> AssistantContext?) {
    val container = LocalAppContainer.current
    val service = container.assistantService
    val settings by container.settings.settings.collectAsState(null)
    var open by remember { mutableStateOf<AssistantContext?>(null) }
    val scope = rememberCoroutineScope()
    var shown by remember { mutableStateOf(false) }
    val available = settings?.let { service.chosenProvider(it) != null } == true || service.offline.isSupported
    if (!available) return
    val onClick: () -> Unit = { scope.launch { open = context(); shown = true } }
    // toolbar = true: a plain icon in a top bar, for screens (PDF) where a floating button would cover the page.
    if (toolbar) IconButton(onClick = onClick, modifier = modifier) { Icon(AssistantIcon, stringResource(Res.string.assistant_ask_fab), Modifier.size(20.dp)) }
    else SmallFloatingActionButton(onClick = onClick, modifier = modifier) {
        Icon(AssistantIcon, stringResource(Res.string.assistant_ask_fab))
    }
    if (shown) AssistantChatSheet(open) { shown = false }
}
