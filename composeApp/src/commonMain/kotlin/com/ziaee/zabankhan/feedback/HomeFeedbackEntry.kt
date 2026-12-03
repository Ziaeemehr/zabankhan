package com.ziaee.zabankhan.feedback

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Feedback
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

@Composable
internal fun HomeFeedbackEntry(prefs: FeedbackPromptPrefs, today: LocalDate, onOpen: () -> Unit) {
    val invitation by remember(prefs, today) { prefs.showOn(today).catch { emit(false) } }.collectAsState(false)
    val scope = rememberCoroutineScope()
    var hidden by remember { mutableStateOf(false) }
    LaunchedEffect(prefs, today) { prefs.recordHomeVisit(today) }

    if (invitation && !hidden) {
        EditorialCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(Res.string.feedback_invitation), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = onOpen, contentPadding = PaddingValues(horizontal = 4.dp)) {
                        Text(stringResource(Res.string.feedback_title))
                    }
                }
                IconButton(onClick = {
                    hidden = true
                    scope.launch { prefs.dismiss() }
                }) {
                    Icon(Icons.Default.Close, stringResource(Res.string.feedback_dismiss_invitation))
                }
            }
        }
    } else {
        TextButton(onClick = onOpen) {
            Icon(Icons.Default.Feedback, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(Res.string.feedback_title))
        }
    }
}
