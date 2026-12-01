package com.ziaee.zabankhan.speech.offline

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.*

@Composable actual fun OfflineFrenchSettings(enabled: Boolean, alwaysUse: Boolean, onEnabled: (Boolean) -> Unit, onAlwaysUse: (Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { OfflineModelStore.get(context) }
    val status by store.status.collectAsState()
    var wifiWarning by remember { mutableStateOf(false) }
    var requested by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsLine(stringResource(Res.string.offline_french_experimental), enabled, onEnabled)
        Text(stringResource(Res.string.offline_french_model_status, when (val value = status) {
            OfflineModelStatus.MISSING -> stringResource(Res.string.offline_french_not_installed)
            is OfflineModelStatus.DOWNLOADING -> stringResource(Res.string.offline_french_downloading, (value.progress * 100).toInt())
            OfflineModelStatus.VERIFYING -> stringResource(Res.string.offline_french_verifying)
            OfflineModelStatus.EXTRACTING -> stringResource(Res.string.offline_french_extracting)
            OfflineModelStatus.READY -> stringResource(Res.string.offline_french_installed)
            is OfflineModelStatus.ERROR -> stringResource(Res.string.offline_french_error, value.message)
        }), style = MaterialTheme.typography.bodyMedium)
        if (status is OfflineModelStatus.DOWNLOADING) LinearProgressIndicator(progress = { (status as OfflineModelStatus.DOWNLOADING).progress }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = status !is OfflineModelStatus.DOWNLOADING && status !is OfflineModelStatus.VERIFYING && status !is OfflineModelStatus.EXTRACTING && status != OfflineModelStatus.READY,
                onClick = { requested = true; if (!isOnWifi(context)) wifiWarning = true else download(store, scope) }) { Text(stringResource(Res.string.offline_french_download)) }
            OutlinedButton(enabled = status == OfflineModelStatus.READY || status is OfflineModelStatus.ERROR, onClick = { store.delete() }) { Text(stringResource(Res.string.offline_french_delete)) }
        }
        SettingsLine(stringResource(Res.string.offline_french_always_use), alwaysUse, onAlwaysUse)
    }
    if (wifiWarning && requested) AlertDialog(onDismissRequest = { wifiWarning = false },
        title = { Text(stringResource(Res.string.offline_french_wifi_title)) }, text = { Text(stringResource(Res.string.offline_french_wifi_message)) },
        confirmButton = { TextButton(onClick = { wifiWarning = false; download(store, scope) }) { Text(stringResource(Res.string.offline_french_download_anyway)) } },
        dismissButton = { TextButton(onClick = { wifiWarning = false }) { Text(stringResource(Res.string.cancel)) } })
}

@Composable private fun SettingsLine(label: String, checked: Boolean, changed: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f)); Switch(checked, changed)
    }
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
        text = { Text(stringResource(Res.string.offline_french_wifi_message)) },
        confirmButton = { TextButton(onClick = { show = false; download(store, scope); onStarted() }) { Text(stringResource(Res.string.offline_french_download_anyway)) } },
        dismissButton = { TextButton(onClick = { show = false; onStarted() }) { Text(stringResource(Res.string.cancel)) } })
}
