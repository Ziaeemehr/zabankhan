package com.ziaee.zabankhan.speech.offline

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.ui.contentStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.resources.*

@Composable actual fun OfflineFrenchSettings(downloadScope: CoroutineScope) {
    val context = LocalContext.current
    val store = remember(context) { OfflineModelStore.get(context) }
    val status = store.status.collectAsState().value
    var wifiWarning by remember { mutableStateOf(false) }
    var requested by remember { mutableStateOf(false) }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val modelStatus = stringResource(Res.string.offline_french_model_status, when (status) {
                OfflineModelStatus.MISSING -> stringResource(Res.string.offline_french_not_installed)
                is OfflineModelStatus.DOWNLOADING -> stringResource(Res.string.offline_french_downloading, (status.progress * 100).toInt())
                OfflineModelStatus.VERIFYING -> stringResource(Res.string.offline_french_verifying)
                OfflineModelStatus.EXTRACTING -> stringResource(Res.string.offline_french_extracting)
                OfflineModelStatus.READY -> stringResource(Res.string.offline_french_installed)
                is OfflineModelStatus.ERROR -> stringResource(Res.string.offline_french_error, status.message)
            })
            Text(
                modelStatus,
                style = contentStyle(modelStatus).merge(MaterialTheme.typography.bodyMedium),
                color = if (status is OfflineModelStatus.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth().then(
                    if (status is OfflineModelStatus.ERROR) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier
                ),
            )
            Text(
                stringResource(Res.string.offline_french_download_size, OfflineVoiceModel.SIZE_BYTES / 1_000_000),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                stringResource(Res.string.offline_french_automatic),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Capture now: the progress lambda runs later, when status may already be VERIFYING.
            val progress = (status as? OfflineModelStatus.DOWNLOADING)?.progress
            if (progress != null) {
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
            Button(
                enabled = status == OfflineModelStatus.MISSING || status is OfflineModelStatus.ERROR,
                onClick = {
                    requested = true
                    if (!isOnWifi(context)) wifiWarning = true else download(store, downloadScope)
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(Res.string.offline_french_download)) }
            OutlinedButton(
                enabled = status == OfflineModelStatus.READY || status is OfflineModelStatus.ERROR,
                onClick = { store.delete() },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(Res.string.offline_french_delete)) }
        }
    }
    if (wifiWarning && requested) AlertDialog(onDismissRequest = { wifiWarning = false },
        title = { Text(stringResource(Res.string.offline_french_wifi_title)) }, text = { Text(stringResource(Res.string.offline_french_wifi_message, OfflineVoiceModel.SIZE_BYTES / 1_000_000)) },
        confirmButton = { TextButton(onClick = { wifiWarning = false; download(store, downloadScope) }) { Text(stringResource(Res.string.offline_french_download_anyway)) } },
        dismissButton = { TextButton(onClick = { wifiWarning = false }) { Text(stringResource(Res.string.cancel)) } })
}

private fun download(store: OfflineModelStore, scope: kotlinx.coroutines.CoroutineScope) { scope.launch { store.download() } }

@Composable
actual fun OfflineFrenchPromptDownload(onStarted: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { OfflineModelStore.get(context) }
    var show by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(Unit) { if (!isOnWifi(context)) show = true else { download(store, scope); onStarted() } }
    if (show) AlertDialog(onDismissRequest = { show = false }, title = { Text(stringResource(Res.string.offline_french_wifi_title)) },
        text = { Text(stringResource(Res.string.offline_french_wifi_message, OfflineVoiceModel.SIZE_BYTES / 1_000_000)) },
        confirmButton = { TextButton(onClick = { show = false; download(store, scope); onStarted() }) { Text(stringResource(Res.string.offline_french_download_anyway)) } },
        dismissButton = { TextButton(onClick = { show = false; onStarted() }) { Text(stringResource(Res.string.cancel)) } })
}
