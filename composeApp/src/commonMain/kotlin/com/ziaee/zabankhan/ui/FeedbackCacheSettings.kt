package com.ziaee.zabankhan.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.ziaee.zabankhan.app.AppContainer
import com.ziaee.zabankhan.assistant.feedbackCacheDayChoices
import com.ziaee.zabankhan.backup.formatFileSize
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.resources.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun FeedbackCacheSettings(container: AppContainer, settings: AppSettings) {
    val scope = rememberCoroutineScope()
    val cache = container.feedbackCache
    var bytes by remember { mutableStateOf<Long?>(null) }
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(settings.feedbackCacheDays) {
        cache.deleteOld(settings.feedbackCacheDays)
        bytes = cache.sizeBytes()
    }
    SettingsGroup(title = stringResource(Res.string.feedback_cache_title)) {
        Text(stringResource(Res.string.feedback_cache_description), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(stringResource(Res.string.feedback_cache_delete_after), style = MaterialTheme.typography.bodySmall)
        CompactChoiceRow(feedbackCacheDayChoices, settings.feedbackCacheDays, { days ->
            stringResource(when (days) {
                0 -> Res.string.feedback_cache_never
                30 -> Res.string.feedback_cache_month
                else -> Res.string.feedback_cache_three_months
            })
        }) { scope.launch { container.settings.setFeedbackCacheDays(it) } }
        OutlinedButton({ confirm = true }, enabled = (bytes ?: 0L) > 0L) {
            Text(stringResource(Res.string.feedback_cache_clear, formatFileSize(bytes ?: 0L)))
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(Res.string.feedback_cache_clear_title)) },
        text = { Text(stringResource(Res.string.feedback_cache_clear_message)) },
        confirmButton = { TextButton({
            confirm = false
            scope.launch { cache.clear(); bytes = cache.sizeBytes() }
        }) { Text(stringResource(Res.string.action_delete), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ confirm = false }) { Text(stringResource(Res.string.cancel)) } },
    )
}
