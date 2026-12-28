package com.ziaee.zabankhan.ui

import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.speech.VoskModelManager
import com.ziaee.zabankhan.speech.recognitionSupport
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Call the result before recording: false means the speech model is missing and its download is now offered.
 * A device with a system recognizer records without the model, so nothing is asked there.
 */
@Composable
internal fun rememberSpeechModelCheck(http: HttpClient, language: LanguageSpec): () -> Boolean {
    val scope = rememberCoroutineScope()
    val manager = remember(language) { VoskModelManager(language) }
    val model = language.offlineSpeechModel
    val required = remember(language) { recognitionSupport(language).let { it.downloadableModels && !it.systemAvailable } && model != null }
    var asking by remember(language) { mutableStateOf(false) }
    var progress by remember(language) { mutableStateOf<Float?>(null) }
    var failed by remember(language) { mutableStateOf(false) }
    if (asking && model != null) ShadowingModelDialog(progress, androidAvailable = false, onDismiss = { asking = false }, onDownload = {
        progress = 0f; failed = false
        scope.launch {
            try { manager.download(http) { progress = it }; asking = false }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { failed = true }
            finally { progress = null }
        }
    }, onUseAndroid = {}, modelLanguage = languageName(language), modelSizeMb = model.downloadMb, systemLabel = "", failed = failed)
    return {
        val ready = !required || manager.isInstalled()
        if (!ready) { failed = false; asking = true }
        ready
    }
}

@Composable
fun ShadowingModelDialog(progress: Float?, androidAvailable: Boolean, onDismiss: () -> Unit,
    onDownload: () -> Unit, onUseAndroid: () -> Unit, modelLanguage: String, modelSizeMb: Int, systemLabel: String, failed: Boolean = false) {
    AlertDialog(
        onDismissRequest = { if (progress == null) onDismiss() },
        icon = { Icon(Icons.Default.CloudDownload, null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text(stringResource(Res.string.shadowing_model_prompt_title, modelLanguage)) },
        text = {
            if (progress == null) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.shadowing_model_prompt_body, modelSizeMb))
                if (failed) Text(stringResource(Res.string.shadowing_model_failed), color = MaterialTheme.colorScheme.error)
            }
            else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.shadowing_model_downloading, (progress * 100).toInt()))
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = progress == null, onClick = onDownload) { Text(stringResource(Res.string.shadowing_model_download)) }
        },
        dismissButton = {
            if (androidAvailable) TextButton(enabled = progress == null, onClick = onUseAndroid) {
                Text(systemLabel)
            } else TextButton(enabled = progress == null, onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
        }
    )
}
