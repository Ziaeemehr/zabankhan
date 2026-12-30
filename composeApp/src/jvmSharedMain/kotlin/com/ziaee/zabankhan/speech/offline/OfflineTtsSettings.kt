package com.ziaee.zabankhan.speech.offline

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.ui.EditorialCard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.resources.*

@Composable actual fun OfflineTtsSettings(langCode: String, downloadScope: CoroutineScope) {
    val store = remember(langCode) { OfflineModelStore.get(offlineTtsFilesDir(), langCode) }
    val status = store.status.collectAsState().value
    var wifiWarning by remember(store) { mutableStateOf(false) }
    val downloadSizeMb = store.model.downloadMb
    val installedSizeMb by produceState<Long?>(null, store, status) {
        value = if (status == OfflineModelStatus.READY) withContext(Dispatchers.IO) {
            (store.modelDir.walkTopDown().filter { it.isFile }.sumOf { it.length() } + 500_000) / 1_000_000
        } else null
    }
    EditorialCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(Res.string.offline_french_prompt_title,
                    requireNotNull(Languages.byCode(offlineTtsBaseCode(langCode))).nativeName),
                style = MaterialTheme.typography.titleSmall,
            )
            val modelStatus = when (status) {
                OfflineModelStatus.MISSING -> stringResource(Res.string.offline_french_not_installed)
                is OfflineModelStatus.DOWNLOADING -> stringResource(Res.string.offline_french_downloading, (status.progress * 100).toInt())
                OfflineModelStatus.VERIFYING -> stringResource(Res.string.offline_french_verifying)
                OfflineModelStatus.EXTRACTING -> stringResource(Res.string.offline_french_extracting)
                OfflineModelStatus.READY -> stringResource(Res.string.offline_french_installed)
                is OfflineModelStatus.ERROR -> stringResource(Res.string.offline_french_error, status.message)
            }
            if (status == OfflineModelStatus.READY) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text(modelStatus, style = MaterialTheme.typography.bodyMedium)
                        installedSizeMb?.let { size ->
                            Text(
                                stringResource(Res.string.offline_french_installed_size, size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    TextButton(onClick = { store.delete() }) { Text(stringResource(Res.string.offline_french_delete)) }
                }
            } else {
                Text(
                    modelStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (status is OfflineModelStatus.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = if (status is OfflineModelStatus.ERROR) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
                )
                when (status) {
                    is OfflineModelStatus.DOWNLOADING -> LinearProgressIndicator(
                        progress = { status.progress }, modifier = Modifier.fillMaxWidth(),
                    )
                    OfflineModelStatus.VERIFYING, OfflineModelStatus.EXTRACTING ->
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    OfflineModelStatus.MISSING, is OfflineModelStatus.ERROR -> {
                        Text(
                            stringResource(Res.string.offline_french_download_size, downloadSizeMb),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(onClick = {
                            if (!isOnWifi()) wifiWarning = true else download(store, downloadScope)
                        }) { Text(stringResource(Res.string.offline_french_download)) }
                        if (status is OfflineModelStatus.ERROR) {
                            TextButton(onClick = { store.delete() }) { Text(stringResource(Res.string.offline_french_delete)) }
                        }
                    }
                    OfflineModelStatus.READY -> Unit
                }
            }
        }
    }
    if (wifiWarning) AlertDialog(onDismissRequest = { wifiWarning = false },
        title = { Text(stringResource(Res.string.offline_french_wifi_title)) }, text = { Text(stringResource(Res.string.offline_french_wifi_message, downloadSizeMb)) },
        confirmButton = { TextButton(onClick = { wifiWarning = false; download(store, downloadScope) }) { Text(stringResource(Res.string.offline_french_download_anyway)) } },
        dismissButton = { TextButton(onClick = { wifiWarning = false }) { Text(stringResource(Res.string.cancel)) } })
}

private fun download(store: OfflineModelStore, scope: kotlinx.coroutines.CoroutineScope) { scope.launch { store.download() } }

// The reader removes the prompt as soon as the download starts.
private val promptDownloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

@Composable
actual fun OfflineTtsPromptDownload(langCode: String, onStarted: () -> Unit) {
    val store = remember(langCode) { OfflineModelStore.get(offlineTtsFilesDir(), langCode) }
    var show by remember(store) { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(store) { if (!isOnWifi()) show = true else { download(store, promptDownloadScope); onStarted() } }
    if (show) AlertDialog(onDismissRequest = { show = false }, title = { Text(stringResource(Res.string.offline_french_wifi_title)) },
        text = { Text(stringResource(Res.string.offline_french_wifi_message, store.model.downloadMb)) },
        confirmButton = { TextButton(onClick = { show = false; download(store, promptDownloadScope); onStarted() }) { Text(stringResource(Res.string.offline_french_download_anyway)) } },
        dismissButton = { TextButton(onClick = { show = false; onStarted() }) { Text(stringResource(Res.string.cancel)) } })
}

internal actual fun deleteOfflineVoice(langCode: String) {
    if (OfflineVoicePolicy.supportsLanguage(langCode)) OfflineModelStore.get(offlineTtsFilesDir(), langCode).delete()
}

internal expect fun offlineTtsFilesDir(): java.io.File
