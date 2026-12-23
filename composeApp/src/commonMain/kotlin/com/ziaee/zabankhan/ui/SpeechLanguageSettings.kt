package com.ziaee.zabankhan.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppContainer
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.speech.*
import com.ziaee.zabankhan.speech.offline.OfflineTtsSettings
import com.ziaee.zabankhan.speech.offline.OfflineVoicePolicy
import com.ziaee.zabankhan.ui.theme.*
import kotlinx.coroutines.CoroutineScope
import org.jetbrains.compose.resources.stringResource

/** Voice and speech recognition of one language at a time; only the engines and models that language has are listed. */
@Composable
internal fun SpeechLanguageSettings(
    container: AppContainer, settings: AppSettings, tts: Tts, voices: Map<String, List<TtsVoice>>,
    scope: CoroutineScope, snackbar: SnackbarHostState, action: (suspend () -> Unit) -> Unit,
) {
    val languages = Languages.learnable.filter { it.code in settings.learningLangs }.ifEmpty { listOf(Languages.learnable.first()) }
    var chosen by rememberSaveable { mutableStateOf(settings.learningLang) }
    val language = languages.firstOrNull { it.code == chosen } ?: languages.first()
    if (languages.size > 1) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        CompactChoiceRow(languages, language, { languageName(it) }) { chosen = it.code }
        Text(stringResource(Res.string.speech_language_intro), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    key(language.code) {
        SettingsGroup(title = stringResource(Res.string.speech_section_voice_language, languageName(language))) {
            val options = voiceEngineOptions(language)
            val saved = settings.voiceEngineFor(language.code)
            // An engine this language or this device does not have falls back the way playback does.
            val engine = saved.takeIf { name -> options.any { it.first == name } } ?: if (saved == "local") "device" else "online"
            Column {
                options.forEach { (name, label) ->
                    val description = when (name) {
                        "online" -> Res.string.edge_online_description
                        "offline" -> Res.string.offline_french_engine_description
                        "local" -> if (LocalDesktopLayout.current) Res.string.local_tts_engine_description_desktop else Res.string.local_tts_engine_description
                        else -> Res.string.edge_device_description
                    }
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                            .selectable(name == engine, role = Role.RadioButton) { action { container.settings.setVoiceEngine(name, language.code) } }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(name == engine, onClick = null)
                        Column(Modifier.weight(1f)) {
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                            Text(stringResource(description, language.nativeName), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (options.any { it.first == "offline" }) OfflineTtsSettings(language.code, scope)
            if (engine == "local") LocalTtsSettings(language)
            HorizontalDivider()
            val canSelectVoice = engine != "offline" || !OfflineVoicePolicy.supportsLanguage(language.code)
            VoiceSettingsRow(
                language = language,
                voices = if (canSelectVoice) voices[language.code].orEmpty() else emptyList(),
                selectedId = settings.ttsVoices[language.code],
                useSystemDefault = engine == "device",
                onSelect = { id -> action { container.settings.setTtsVoice(language.code, id) } },
                onPreview = {
                    if (tts is SelectedTts) tts.preview(language.voicePreview, language.code, settings.speechRate, engine, settings.ttsVoices[language.code])
                    else tts.pronounce(language.voicePreview, language.code, settings)
                },
            )
        }
        SettingsGroup(title = stringResource(Res.string.speech_section_recognition, languageName(language))) {
            ShadowingSettings(container, settings, language, scope, snackbar)
        }
    }
}
