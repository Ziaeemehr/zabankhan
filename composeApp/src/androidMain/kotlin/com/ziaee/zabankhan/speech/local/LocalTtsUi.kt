package com.ziaee.zabankhan.speech.local

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import com.ziaee.zabankhan.net.*
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.speech.SpeechAudioStatus
import com.ziaee.zabankhan.speech.createTts
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.SettingsSwitchRow
import com.ziaee.zabankhan.ui.contentStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun LocalTtsSettings(language: LanguageSpec) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { LocalTtsPrefs }
    val serverPrefs = remember { LocalServerPrefs(context) }
    val engine = remember { LocalTts(context, scope) }
    var url by remember { mutableStateOf(prefs.serverUrl(context)) }
    var token by remember { mutableStateOf(prefs.token(context)) }
    var usePaired by remember { mutableStateOf(prefs.usePaired(context)) }
    var paired by remember { mutableStateOf(serverPrefs.paired) }
    var speakers by remember { mutableStateOf(emptyList<String>()) }
    var speaker by remember { mutableStateOf(prefs.speaker(context)) }
    var busy by remember { mutableStateOf(false) }
    var discoveryStatus by remember { mutableStateOf("") }
    var speakerStatus by remember { mutableStateOf("") }
    var previewSpeaker by remember { mutableStateOf<String?>(null) }
    val previewStatus by engine.audioStatus.collectAsState()
    val discoverLabel = stringResource(Res.string.local_tts_find)
    val searchingLabel = stringResource(Res.string.local_tts_searching)
    val noComputerLabel = stringResource(Res.string.local_tts_not_found)
    val forgetLabel = stringResource(Res.string.local_tts_forget)
    val refreshLabel = stringResource(Res.string.local_tts_refresh_speakers)
    val failedLabel = stringResource(Res.string.local_tts_failed)
    fun stopPreview() {
        engine.stop()
        previewSpeaker = null
    }
    fun togglePreview(name: String) {
        val stopping = previewSpeaker == name
        stopPreview()
        if (stopping) return
        createTts().stop()
        speakerStatus = ""
        previewSpeaker = name
        engine.setVoice(name)
        engine.speak(language.voicePreview, language.code, 1f,
            onError = { previewSpeaker = null; speakerStatus = failedLabel },
            onDone = { previewSpeaker = null })
    }
    DisposableEffect(url, token, usePaired, paired, language.code) {
        onDispose { stopPreview() }
    }
    val pairedComputer = paired
    var manualExpanded by rememberSaveable(pairedComputer != null) { mutableStateOf(pairedComputer == null) }
    EditorialCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.local_tts_title), style = MaterialTheme.typography.titleSmall)
            if (pairedComputer != null) {
                val pairedLabel = stringResource(Res.string.local_tts_paired, pairedComputer.name)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(pairedLabel, Modifier.weight(1f), style = contentStyle(pairedLabel))
                    TextButton(onClick = {
                        serverPrefs.forget()
                        paired = null
                        usePaired = false
                        prefs.setUsePaired(context, false)
                    }) { Text(forgetLabel) }
                }
                SettingsSwitchRow(
                    stringResource(Res.string.local_tts_use_paired),
                    stringResource(Res.string.local_tts_use_paired_description),
                    usePaired,
                ) {
                    usePaired = it
                    prefs.setUsePaired(context, it)
                }
            } else {
                var found by remember { mutableStateOf(emptyList<FoundComputer>()) }
                if (busy && discoveryStatus == searchingLabel) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else {
                    Button(enabled = !busy, onClick = {
                        busy = true
                        discoveryStatus = searchingLabel
                        scope.launch {
                            try {
                                found = withContext(Dispatchers.IO) { LocalServerFinder.discover(context) }
                                discoveryStatus = if (found.isEmpty()) noComputerLabel else ""
                            } catch (_: Exception) {
                                discoveryStatus = failedLabel
                            } finally {
                                busy = false
                            }
                        }
                    }) { Text(discoverLabel) }
                    found.forEach { computer ->
                        OutlinedButton(enabled = !busy, onClick = {
                            serverPrefs.pair(computer)
                            paired = serverPrefs.paired
                            usePaired = true
                            prefs.setUsePaired(context, true)
                            discoveryStatus = ""
                        }) {
                            val label = stringResource(Res.string.local_tts_pair_computer, computer.name)
                            Text(label, style = contentStyle(label))
                        }
                    }
                }
                if (discoveryStatus.isNotBlank()) {
                    Text(discoveryStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider()
            TextButton(
                onClick = {
                    manualExpanded = !manualExpanded
                    if (!manualExpanded) stopPreview()
                },
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 0.dp),
            ) {
                Text(stringResource(Res.string.local_tts_manual_setup), Modifier.weight(1f))
                Icon(if (manualExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
            }
            if (manualExpanded) {
                val technicalTextStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr)
                OutlinedTextField(
                    url, { url = it; prefs.setServerUrl(context, it) }, Modifier.fillMaxWidth(),
                    textStyle = technicalTextStyle, label = { Text(stringResource(Res.string.local_tts_server_url)) }, singleLine = true,
                )
                OutlinedTextField(
                    token, { token = it; prefs.setToken(context, it) }, Modifier.fillMaxWidth(),
                    textStyle = technicalTextStyle, label = { Text(stringResource(Res.string.local_tts_token)) }, singleLine = true,
                )
                Text(
                    stringResource(Res.string.local_tts_speaker),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (speakers.isEmpty()) {
                    if (speaker.isNotBlank()) Text(speaker, style = contentStyle(speaker))
                } else Box {
                    var expanded by remember { mutableStateOf(false) }
                    val speakerLabel = speaker.ifBlank { stringResource(Res.string.local_tts_choose_speaker) }
                    OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            speakerLabel, Modifier.weight(1f), style = contentStyle(speakerLabel),
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        Icon(Icons.Default.ExpandMore, contentDescription = null)
                    }
                    DropdownMenu(expanded, { expanded = false; stopPreview() }) {
                        speakers.forEach { name ->
                            DropdownMenuItem(
                                text = { Text(name, style = contentStyle(name)) },
                                onClick = { stopPreview(); speaker = name; prefs.setSpeaker(context, name); expanded = false },
                                trailingIcon = {
                                    val active = previewSpeaker == name
                                    val previewLabel = stringResource(if (active) Res.string.local_tts_preview_stop else Res.string.local_tts_preview_play, name)
                                    IconButton(onClick = { togglePreview(name) }, enabled = language.voicePreview.isNotBlank(),
                                        modifier = Modifier.semantics { contentDescription = previewLabel }) {
                                        if (active && previewStatus == SpeechAudioStatus.PREPARING) {
                                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                        } else {
                                            Icon(if (active) Icons.Default.Stop else Icons.Default.PlayArrow, null)
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
                OutlinedButton(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            speakers = withContext(Dispatchers.IO) { engine.speakers() }
                            engine.updateSpeakers(speakers)
                            speakerStatus = getString(Res.string.local_tts_speakers_count, speakers.size)
                        } catch (_: Exception) {
                            speakerStatus = failedLabel
                        } finally {
                            busy = false
                        }
                    }
                }) { Text(refreshLabel) }
                if (speakerStatus.isNotBlank()) {
                    Text(speakerStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
