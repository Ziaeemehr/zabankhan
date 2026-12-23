package com.ziaee.zabankhan.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.assistant.AssistantState
import com.ziaee.zabankhan.assistant.OfflineAssistant
import com.ziaee.zabankhan.resources.*
import org.jetbrains.compose.resources.stringResource

/** Models that run on this device, with the one that suits its memory marked. Shared by the assistant and translation settings. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OfflineModelList(assistant: OfflineAssistant) {
    val states by assistant.modelStates.collectAsState()
    val active by assistant.activeModel.collectAsState()
    assistant.models.forEach { model ->
        val state = states[model.id] ?: AssistantState.NotInstalled
        val enoughRam = assistant.deviceRamBytes >= model.minRamBytes
        Column(if (enoughRam) Modifier else Modifier.alpha(.5f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(model.displayName, style = MaterialTheme.typography.titleSmall)
            Text("${model.sizeGb} GB · ${stringResource(Res.string.assistant_needs_ram, (model.minRamBytes shr 30).toString())}", style = MaterialTheme.typography.bodySmall)
            if (assistant.models.size > 1 && model == assistant.recommendedModel) Text(
                stringResource(Res.string.assistant_recommended),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
            )
            if (!enoughRam) Text(stringResource(Res.string.assistant_not_enough_ram), style = MaterialTheme.typography.bodySmall)
            when (state) {
                AssistantState.NotInstalled -> OutlinedButton(enabled = enoughRam, onClick = { assistant.download(model.id) }) { Text(stringResource(Res.string.learn_level_download)) }
                is AssistantState.Downloading -> {
                    LinearProgressIndicator(progress = { state.progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    Text("${(state.progress.coerceIn(0f, 1f) * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                    FlowRow { TextButton(enabled = enoughRam, onClick = { assistant.cancelDownload(model.id) }) { Text(stringResource(Res.string.cancel)) } }
                }
                AssistantState.Ready -> FlowRow(itemVerticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(stringResource(if (model == active) Res.string.assistant_model_active else Res.string.assistant_model_ready))
                    TextButton(onClick = { assistant.delete(model.id) }) { Text(stringResource(Res.string.delete)) }
                }
                is AssistantState.Error -> {
                    Text(state.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = enoughRam, onClick = { assistant.download(model.id) }) { Text(stringResource(Res.string.learn_level_download)) }
                        TextButton(onClick = { assistant.delete(model.id) }) { Text(stringResource(Res.string.delete)) }
                    }
                }
            }
        }
    }
}
