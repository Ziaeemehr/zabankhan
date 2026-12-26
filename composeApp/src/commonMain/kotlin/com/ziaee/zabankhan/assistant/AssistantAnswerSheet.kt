package com.ziaee.zabankhan.assistant

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.assistant_copy
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantAnswerSheet(title: String, text: String, loading: Boolean, error: String?, providerLabel: String, cloud: Boolean, languageCode: String?, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = LocalClipboardManager.current
    val scroll = rememberScrollState()
    LaunchedEffect(text, loading) { if (loading) scroll.animateScrollTo(scroll.maxValue) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(Modifier.fillMaxWidth().fillMaxHeight().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(AssistantIcon, null)
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (cloud) AssistChip(onClick = {}, label = { Text(providerLabel) }, colors = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer, labelColor = MaterialTheme.colorScheme.onTertiaryContainer))
                else AssistChip(onClick = {}, label = { Text(providerLabel) })
                IconButton(onClick = { clipboard.setText(AnnotatedString(text)) }, enabled = text.isNotEmpty()) { Icon(Icons.Default.ContentCopy, stringResource(Res.string.assistant_copy)) }
            }
            HorizontalDivider()
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistantSelectable { AssistantMarkdown(text, languageCode, Modifier.fillMaxWidth()) }
                if (loading && text.isEmpty()) CircularProgressIndicator(Modifier.size(24.dp))
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
