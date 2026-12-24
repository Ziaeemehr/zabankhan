package com.ziaee.zabankhan.watch

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.data.translationPrefs
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.translate.ExampleSource
import com.ziaee.zabankhan.translate.ExampleTranslation
import com.ziaee.zabankhan.translate.llm.LlmPrefs
import com.ziaee.zabankhan.translate.llm.TranslationEngine
import com.ziaee.zabankhan.ui.LocalDesktopLayout
import com.ziaee.zabankhan.ui.providerLabel
import org.jetbrains.compose.resources.stringResource

/** The engine that really runs: a model that is switched off or not ready leaves the work to Google. */
internal fun effectiveEngine(chosen: TranslationEngine, modelsOn: Boolean, localReady: Boolean, onlineReady: Boolean) = when {
    !modelsOn -> TranslationEngine.GOOGLE
    chosen == TranslationEngine.COMPUTER && localReady -> chosen
    chosen == TranslationEngine.ONLINE && onlineReady -> chosen
    else -> TranslationEngine.GOOGLE
}

internal fun shortModelName(model: String) = model.trim().substringAfterLast('/')

/** Names the engine behind [current], the translation on screen, and switches between Google, this computer and the cloud. */
@Composable
internal fun WatchEngineMenu(vm: AppViewModel, settings: AppSettings, current: ExampleTranslation?) {
    val assistant = vm.container.offlineAssistant
    val localModel by assistant.activeModel.collectAsState()
    val prefs = settings.translationPrefs
    val onlineReady = settings.llmApiKey.isNotBlank() && prefs.onlineModel.isNotBlank() && prefs.onlineProviderId.isNotBlank()
    val engine = effectiveEngine(prefs.engine, settings.cloudTranslationEnabled, localModel != null, onlineReady)
    val google = stringResource(Res.string.translation_source_google)
    // A model that fails falls back silently, so the label follows the sentence on screen, not the choice.
    val fellBack = engine != TranslationEngine.GOOGLE && current?.source == ExampleSource.GOOGLE
    val name = when {
        current?.source == ExampleSource.GOOGLE && current.engine == "mymemory" -> "MyMemory"
        fellBack || engine == TranslationEngine.GOOGLE -> google
        engine == TranslationEngine.COMPUTER -> localModel?.displayName.orEmpty()
        else -> shortModelName(prefs.onlineModel)
    }
    val title = stringResource(Res.string.pdf_translation_engine)
    val colors = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    fun choose(choice: LlmPrefs) {
        open = false
        vm.action { vm.container.settings.chooseTranslationEngine(choice) }
    }
    Box {
        Surface(
            onClick = { open = true },
            modifier = Modifier.height(40.dp).semantics { contentDescription = "$title: $name" },
            shape = RoundedCornerShape(12.dp),
            color = Color.Transparent,
        ) {
            Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(engineIcon(engine), null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                Text(name, Modifier.widthIn(max = 120.dp), style = MaterialTheme.typography.labelSmall,
                    color = if (fellBack) colors.error else colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        DropdownMenu(open, { open = false }) {
            val setup = stringResource(Res.string.watch_engine_setup)
            EngineItem(TranslationEngine.GOOGLE, google, null, engine == TranslationEngine.GOOGLE, true) {
                choose(prefs.copy(engine = TranslationEngine.GOOGLE))
            }
            // Same rule as the settings: a phone's small model is not good enough to translate.
            if (LocalDesktopLayout.current && assistant.isSupported) EngineItem(
                TranslationEngine.COMPUTER, localModel?.displayName ?: stringResource(Res.string.translation_local_model),
                if (localModel == null) setup else stringResource(Res.string.watch_engine_offline),
                engine == TranslationEngine.COMPUTER, localModel != null,
            ) { choose(prefs.copy(engine = TranslationEngine.COMPUTER)) }
            if (onlineReady) (listOf(prefs.onlineModel) + prefs.onlineProvider.suggestedModels).distinct().forEach { model ->
                EngineItem(TranslationEngine.ONLINE, shortModelName(model), providerLabel(prefs.onlineProvider),
                    engine == TranslationEngine.ONLINE && model == prefs.onlineModel, true) {
                    choose(prefs.copy(engine = TranslationEngine.ONLINE, onlineModel = model))
                }
            } else EngineItem(TranslationEngine.ONLINE, stringResource(Res.string.llm_settings), setup, false, false) {}
        }
    }
}

private fun engineIcon(engine: TranslationEngine): ImageVector = when (engine) {
    TranslationEngine.GOOGLE -> Icons.Default.GTranslate
    TranslationEngine.COMPUTER -> Icons.Default.Computer
    TranslationEngine.ONLINE -> Icons.Default.Cloud
}

@Composable
private fun EngineItem(engine: TranslationEngine, name: String, detail: String?, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Column {
                Text(name)
                detail?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
            }
        },
        leadingIcon = { Icon(engineIcon(engine), null, Modifier.size(20.dp)) },
        trailingIcon = { if (selected) Icon(Icons.Default.Check, null, Modifier.size(18.dp)) },
        enabled = enabled,
        onClick = onClick,
    )
}
