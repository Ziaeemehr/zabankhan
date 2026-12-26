package com.ziaee.zabankhan.ui

import kotlinx.coroutines.flow.first
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.lang.*
import com.ziaee.zabankhan.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable fun languageName(lang: LanguageSpec): String = when (lang.code) {
    Languages.PERSIAN.code -> stringResource(Res.string.language_persian)
    Languages.ENGLISH.code -> stringResource(Res.string.language_english)
    Languages.FRENCH.code -> stringResource(Res.string.language_french)
    Languages.GERMAN.code -> stringResource(Res.string.language_german)
    Languages.SPANISH.code -> stringResource(Res.string.language_spanish)
    Languages.ITALIAN.code -> stringResource(Res.string.language_italian)
    Languages.RUSSIAN.code -> stringResource(Res.string.language_russian)
    else -> lang.nativeName
}

/** Name for the places where a learning language is chosen. */
@Composable fun learningLanguageLabel(lang: LanguageSpec): String =
    if (lang.experimental) "${languageName(lang)} · ${stringResource(Res.string.language_experimental)}" else languageName(lang)

// Inherit the theme style (Vazirmatn); a bare TextStyle would fall back to the system font.
@Composable
fun contentStyle(text: String): TextStyle {
    val base = LocalTextStyle.current.merge(TextStyle(textDirection = TextDirection.Content, textAlign = TextAlign.Start))
    // Reader themes on iOS use the system font for non-Persian UIs; Persian content always gets Vazirmatn.
    return if (com.ziaee.zabankhan.ui.theme.editorialScript(text) == com.ziaee.zabankhan.ui.theme.EditorialScript.ARABIC) base.copy(fontFamily = com.ziaee.zabankhan.ui.theme.appFontFamily()) else base
}

/** Scrolls to [position] once the content is tall enough to hold it; gives up waiting after two seconds. */
internal suspend fun androidx.compose.foundation.ScrollState.scrollToWhenReady(position: Int) {
    if (position > 0) kotlinx.coroutines.withTimeoutOrNull(2000) {
        androidx.compose.runtime.snapshotFlow { maxValue }.first { it >= position && it != Int.MAX_VALUE }
    }
    scrollTo(position)
}

@Composable fun <T> Choice(
    label: String,
    value: T,
    options: List<Pair<T, String>>,
    modifier: Modifier = Modifier,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = modifier) {
            Text("$label: ${options.firstOrNull { it.first == value }?.second.orEmpty()}")
        }
        DropdownMenu(expanded, { expanded = false }) {
            options.forEach { (key, name) -> DropdownMenuItem(text = { Text(name) }, onClick = { expanded = false; onSelect(key) }) }
        }
    }
}
@Composable fun Page(topBar: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        topBar()
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
    }
}
@Composable fun Heading(text: String) { Text(text, style = MaterialTheme.typography.headlineSmall) }
@Composable fun NameDialog(title: String, initial: String = "", onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        OutlinedTextField(name, { name = it }, label = { Text(stringResource(Res.string.name)) }, singleLine = true)
    }, confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name.trim()); onDismiss() }) { Text(stringResource(Res.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } })
}
@Composable fun ConfirmDelete(note: String = "", onDismiss: () -> Unit, onDelete: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(Res.string.delete_confirm)) }, text = { Text(note) },
        confirmButton = { TextButton(onClick = { onDelete(); onDismiss() }) { Text(stringResource(Res.string.delete)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } })
}
