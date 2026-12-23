package com.ziaee.zabankhan.speech.local

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.speech.SpeechAudioStatus
import com.ziaee.zabankhan.speech.createTts
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.contentStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun XttsSettingsUi(language: LanguageSpec) {
    val settings by XttsPrefs.settings.collectAsState()
    val install by XttsInstall.state.collectAsState()
    val scope = rememberCoroutineScope()
    val preview = remember { DesktopLocalTts(scope) }
    val previewStatus by preview.audioStatus.collectAsState()
    var url by remember(settings.url) { mutableStateOf(settings.url) }
    var token by remember(settings.token) { mutableStateOf(settings.token) }
    var expanded by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var refreshRequest by remember(settings.remote, settings.url, settings.token) { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    fun stopPreview() {
        preview.stop()
        playing = null
    }
    fun save(update: (XttsSettings) -> XttsSettings) {
        if (saving) return
        saving = true
        scope.launch {
            saveFailed = false
            try {
                withContext(Dispatchers.IO) { XttsPrefs.update(update) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                saveFailed = true
            } finally {
                saving = false
            }
        }
    }
    suspend fun refresh() {
        refreshing = true
        failed = false
        try {
            refreshXttsSpeakers(settings)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        } finally {
            refreshing = false
        }
    }

    DisposableEffect(settings.remote, settings.url, settings.token, language.code) {
        onDispose { stopPreview() }
    }
    LaunchedEffect(settings.remote, settings.url, settings.token, refreshRequest) {
        failed = false
        if (refreshRequest > 0 || (settings.remote && settings.url.isNotBlank() && settings.voices.names.isEmpty())) {
            refresh()
        }
    }

    EditorialCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.xtts_title), style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!settings.remote, { save { it.copy(remote = false) } },
                    label = { Text(stringResource(Res.string.xtts_this_computer)) }, enabled = !saving && XttsInstall.supported)
                FilterChip(settings.remote, { save { it.copy(remote = true) } },
                    label = { Text(stringResource(Res.string.xtts_server_address)) }, enabled = !saving)
            }
            if (!XttsInstall.supported) {
                Text(stringResource(Res.string.xtts_unsupported), style = MaterialTheme.typography.bodySmall)
            }
            if (settings.remote) {
                val technicalStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr)
                OutlinedTextField(
                    url, { url = it }, Modifier.fillMaxWidth(), textStyle = technicalStyle, singleLine = true,
                    label = { Text(stringResource(Res.string.local_tts_server_url)) },
                )
                OutlinedTextField(
                    token, { token = it }, Modifier.fillMaxWidth(), textStyle = technicalStyle, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    label = { Text(stringResource(Res.string.local_tts_token)) },
                )
                OutlinedButton(enabled = !saving && (url != settings.url || token != settings.token), onClick = {
                    val nextUrl = url.trim().trimEnd('/')
                    val nextToken = token.trim()
                    save {
                        if (nextUrl == it.url && nextToken == it.token) it
                        else it.copy(url = nextUrl, token = nextToken, server = XttsVoices())
                    }
                }) { Text(stringResource(Res.string.save)) }
            } else {
                XttsInstallControls(install, ::stopPreview)
            }
            if ((settings.remote && settings.url.isNotBlank()) || (!settings.remote && install == XttsInstallState.Ready)) {
                Text(stringResource(Res.string.local_tts_speaker), style = MaterialTheme.typography.bodySmall)
                if (settings.voices.names.isNotEmpty()) Box {
                    val label = settings.voices.selected ?: stringResource(Res.string.local_tts_choose_speaker)
                    OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(label, Modifier.weight(1f), style = contentStyle(label))
                        Icon(Icons.Default.ExpandMore, contentDescription = null)
                    }
                    DropdownMenu(expanded, { expanded = false; stopPreview() }) {
                        settings.voices.names.forEach { name ->
                            DropdownMenuItem(
                                text = { Text(name, style = contentStyle(name)) },
                                onClick = {
                                    stopPreview()
                                    expanded = false
                                    val source = settings
                                    save {
                                        if (it.sameSource(source)) it.withVoices(it.voices.copy(speaker = name)) else it
                                    }
                                },
                                trailingIcon = {
                                    val active = playing == name
                                    val description = stringResource(
                                        if (active) Res.string.local_tts_preview_stop else Res.string.local_tts_preview_play, name,
                                    )
                                    IconButton(
                                        enabled = language.voicePreview.isNotBlank(),
                                        modifier = Modifier.semantics { contentDescription = description },
                                        onClick = {
                                            stopPreview()
                                            if (!active) {
                                                createTts().stop()
                                                failed = false
                                                playing = name
                                                preview.setVoice(name)
                                                preview.speak(language.voicePreview, language.code, 1f,
                                                    onError = { playing = null; failed = true },
                                                    onDone = { playing = null })
                                            }
                                        },
                                    ) {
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
                OutlinedButton(enabled = !refreshing, onClick = { refreshRequest++ }) {
                    Text(stringResource(Res.string.local_tts_refresh_speakers))
                }
                if (refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (failed) Text(stringResource(Res.string.local_tts_failed), color = MaterialTheme.colorScheme.error)
            }
            if (saveFailed) Text(stringResource(Res.string.xtts_save_failed), color = MaterialTheme.colorScheme.error)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun XttsInstallControls(state: XttsInstallState, stopPreview: () -> Unit) {
    if (state != XttsInstallState.Ready) {
        Text(stringResource(Res.string.xtts_install_agreement), style = MaterialTheme.typography.bodySmall)
    }
    when (state) {
        XttsInstallState.NotInstalled -> Text(stringResource(Res.string.xtts_not_installed))
        XttsInstallState.Ready -> Text(stringResource(Res.string.xtts_ready))
        is XttsInstallState.Error -> Text(
            stringResource(Res.string.xtts_install_error, state.message), color = MaterialTheme.colorScheme.error,
        )
        is XttsInstallState.Installing -> {
            val label = when (state.step) {
                XttsInstallStep.DOWNLOAD -> Res.string.xtts_step_download
                XttsInstallStep.PYTHON -> Res.string.xtts_step_python
                XttsInstallStep.PACKAGES -> Res.string.xtts_step_packages
                XttsInstallStep.MODEL -> Res.string.xtts_step_model
                XttsInstallStep.REMOVE -> Res.string.xtts_step_remove
            }
            Text(stringResource(label))
            if (state.output.isNotBlank()) {
                Text(state.output, style = contentStyle(state.output), maxLines = 2)
            }
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when (state) {
            XttsInstallState.NotInstalled -> Button(onClick = XttsInstall::install) {
                Text(stringResource(Res.string.xtts_install))
            }
            is XttsInstallState.Error -> Button(onClick = {
                if (state.removing) XttsInstall.uninstall() else XttsInstall.install()
            }) {
                Text(stringResource(Res.string.retry))
            }
            is XttsInstallState.Installing -> if (state.step != XttsInstallStep.REMOVE) {
                OutlinedButton(onClick = XttsInstall::cancel) { Text(stringResource(Res.string.cancel)) }
            }
            XttsInstallState.Ready -> Unit
        }
        if (state !is XttsInstallState.Installing && XttsInstall.directory.isDirectory) {
            OutlinedButton(onClick = { stopPreview(); XttsInstall.uninstall() }) {
                Text(stringResource(Res.string.xtts_uninstall))
            }
        }
    }
}
