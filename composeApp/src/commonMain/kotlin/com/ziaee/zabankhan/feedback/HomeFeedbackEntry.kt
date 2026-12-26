package com.ziaee.zabankhan.feedback

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialCard
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

@Composable
internal fun HomeFeedbackEntry(prefs: FeedbackPromptPrefs, today: LocalDate, onOpen: () -> Unit) {
    val invitation by remember(prefs, today) { prefs.showOn(today).catch { emit(false) } }.collectAsState(false)
    val scope = rememberCoroutineScope()
    var hidden by remember { mutableStateOf(false) }
    LaunchedEffect(prefs, today) { prefs.recordHomeVisit(today) }

    val showInvitation = invitation && !hidden
    val label = stringResource(Res.string.feedback_title)
    EditorialCard(onClick = onOpen) {
        Row(
            Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(Icons.Default.Feedback, null, Modifier.padding(8.dp).size(18.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.titleSmall)
                if (showInvitation) {
                    Text(stringResource(Res.string.feedback_invitation), style = MaterialTheme.typography.bodySmall)
                }
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.padding(horizontal = 10.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
            if (showInvitation) {
                IconButton(onClick = {
                    hidden = true
                    scope.launch { prefs.dismiss() }
                }) {
                    Icon(Icons.Default.Close, stringResource(Res.string.feedback_dismiss_invitation))
                }
            }
        }
    }
}
