package com.ziaee.zabankhan.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppContainer
import com.ziaee.zabankhan.data.LanguageDataCounts
import com.ziaee.zabankhan.data.deleteLanguageData
import com.ziaee.zabankhan.data.hideLanguage
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Hiding a language takes one tap. Deleting its data asks a second time and needs a tick. */
@Composable
internal fun RemoveLanguageDialog(container: AppContainer, language: LanguageSpec, close: () -> Unit) {
    var deleting by remember { mutableStateOf(false) }
    var understood by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val name = languageName(language)
    // The app's scope: this dialog may leave the screen as soon as the language changes.
    fun run(action: suspend () -> Unit) {
        busy = true
        failed = false
        container.appScope.launch {
            try {
                action()
                close()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                failed = true
            } finally {
                busy = false
            }
        }
    }
    val error: @Composable () -> Unit = {
        if (failed) Text(stringResource(Res.string.remove_language_failed), color = MaterialTheme.colorScheme.error)
    }
    if (!deleting) AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text(stringResource(Res.string.remove_language_title, name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(Res.string.remove_language_message))
                error()
                Button({ run { hideLanguage(container.settings, language) } }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy) {
                    Text(stringResource(Res.string.remove_language_hide))
                }
                TextButton(
                    { deleting = true; failed = false }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(Res.string.remove_language_delete_too)) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(close, enabled = !busy) { Text(stringResource(Res.string.cancel)) } },
    ) else {
        val counts by produceState<LanguageDataCounts?>(null) { value = container.database.languageData().counts(language.code) }
        AlertDialog(
            onDismissRequest = { if (!busy) close() },
            title = { Text(stringResource(Res.string.delete_language_title, name)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    counts?.let {
                        Text(
                            stringResource(Res.string.delete_language_counts, formatReaderNumber(it.words), formatReaderNumber(it.texts), formatReaderNumber(it.videos)),
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                    Text(stringResource(Res.string.delete_language_message))
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(understood, enabled = !busy, role = Role.Checkbox) { understood = it },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Checkbox(understood, null, enabled = !busy, colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.error, checkmarkColor = MaterialTheme.colorScheme.onError))
                        Text(stringResource(Res.string.delete_language_understood), Modifier.weight(1f))
                    }
                    error()
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    { run { deleteLanguageData(container, language) } }, enabled = understood && !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                ) { Text(stringResource(Res.string.delete_language_confirm)) }
            },
            dismissButton = { TextButton(close, enabled = !busy) { Text(stringResource(Res.string.cancel)) } },
        )
    }
}
