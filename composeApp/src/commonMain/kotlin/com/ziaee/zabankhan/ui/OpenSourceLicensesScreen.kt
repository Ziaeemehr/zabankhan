package com.ziaee.zabankhan.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.resources.*

@Composable
fun OpenSourceLicensesScreen(onBack: () -> Unit) {
    Scaffold(topBar = { EditorialTopAppBar(stringResource(Res.string.open_source_licenses), back = onBack, backLabel = stringResource(Res.string.accessibility_back)) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            LicenseRow("sherpa-onnx", "Apache-2.0", "https://github.com/k2-fsa/sherpa-onnx")
            LicenseRow("Piper fr_FR-tom-medium", "AGPLv3 · ${stringResource(Res.string.experimental_debug_only)}", "https://github.com/rhasspy/piper")
            LicenseRow("espeak-ng", "GPLv3 · ${stringResource(Res.string.experimental_debug_only)}", "https://github.com/espeak-ng/espeak-ng")
            LicenseRow("Zabankhan", "MIT", "")
        }
    }
}

@Composable private fun LicenseRow(name: String, license: String, url: String) {
    ElevatedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(name, style = MaterialTheme.typography.titleMedium); Text(license, style = MaterialTheme.typography.bodyMedium)
        if (url.isNotBlank()) Text(url, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
    } }
}
