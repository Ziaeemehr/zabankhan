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
            if (LocalDesktopLayout.current) {
                LicenseRow("llama.cpp", "MIT", "https://github.com/ggml-org/llama.cpp")
                LicenseRow("Chromium Embedded Framework · JCEF", "BSD-3-Clause", "https://github.com/chromiumembedded/java-cef")
                LicenseRow("Apache PDFBox", "Apache-2.0", "https://pdfbox.apache.org")
                LicenseRow("Vosk", "Apache-2.0", "https://github.com/alphacep/vosk-api")
                LicenseRow("ComposeMediaPlayer", "MIT", "https://github.com/kdroidFilter/ComposeMediaPlayer")
                LicenseRow("JLayer", "LGPL-2.1", "http://www.javazoom.net/javalayer/javalayer.html")
                LicenseRow("java-keyring", "BSD-3-Clause", "https://github.com/javakeyring/java-keyring")
                LicenseRow("XTTS-v2", "Coqui Public Model License", "https://huggingface.co/coqui/XTTS-v2")
            }
            LicenseRow("Typewriter key sounds · yottasounds", "CC0", "https://freesound.org/s/380138")
            LicenseRow("Typewriter snippet · cabled_mess", "CC0", "https://freesound.org/s/360601")
            LicenseRow("Typewriter bell · ramsamba", "CC0", "https://freesound.org/s/318687")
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
