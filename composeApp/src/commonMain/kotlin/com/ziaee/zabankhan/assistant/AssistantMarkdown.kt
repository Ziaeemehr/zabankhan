package com.ziaee.zabankhan.assistant

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.LocalAppContainer
import com.ziaee.zabankhan.speech.createTts
import androidx.compose.runtime.collectAsState
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

fun isRtlText(s: String): Boolean = s.any { it.code in 0x0600..0x06FF || it.code in 0xFB50..0xFDFF || it.code in 0xFE70..0xFEFF }

// Only lines written entirely in the target language get audio; mixed Persian lines are never spoken.
fun speakableSegments(markdown: String): List<String> = markdown.lines().flatMap { raw ->
    val plain = raw.trim().replace(Regex("^(#+\\s*|[-*]\\s+)"), "").replace("**", "").replace(Regex("\\*(\\S(?:[^*]*\\S)?)\\*"), "$1").replace("`", "").trim()
    if (plain.isNotBlank() && plain.any(Char::isLetter) && !isRtlText(plain)) listOf(plain) else emptyList()
}

@Composable
fun AssistantMarkdown(text: String, languageCode: String?, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val settings by container.settings.settings.collectAsState(null)
    // Shared app engine: do not stop it on dispose, or scrolling a bubble away stops other audio.
    val tts = remember { createTts() }
    val canSpeakBlocks = languageCode != null && settings?.meaningLang == "fa"
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        text.lines().forEach { raw ->
            val line = raw.trim()
            if (line.isNotEmpty()) {
                val heading = line.startsWith("#")
                val bullet = line.startsWith("- ") || line.startsWith("* ")
                val cleaned = line.trimStart('#', ' ')
                val content = if (bullet) "• ${line.drop(2)}" else cleaned
                val blockText = speakableSegments(line).firstOrNull()
                val annotated = markdownInline(content, languageCode, tts, settings?.ttsVoices?.get(languageCode), settings?.speechRate ?: 1f)
                CompositionLocalProvider(LocalLayoutDirection provides if (isRtlText(content)) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(annotated, Modifier.weight(1f), style = if (heading) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                            textAlign = if (isRtlText(content)) TextAlign.Start else TextAlign.Left)
                        if (canSpeakBlocks && blockText != null && !isRtlText(blockText)) IconButton(onClick = { tts.stop(); tts.setVoice(settings?.ttsVoices?.get(languageCode)); tts.speak(blockText, languageCode!!, settings?.speechRate ?: 1f, {}, {}) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.VolumeUp, null, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun markdownInline(input: String, languageCode: String?, tts: com.ziaee.zabankhan.speech.Tts, voice: String?, rate: Float): AnnotatedString {
    val builder = AnnotatedString.Builder()
    val codeColor = MaterialTheme.colorScheme.surfaceVariant
    var i = 0
    while (i < input.length) {
        val delim = when { input.startsWith("**", i) -> "**"; input[i] == '*' -> "*"; input[i] == '`' -> "`"; else -> null }
        if (delim == null) { builder.append(input[i++]); continue }
        val end = input.indexOf(delim, i + delim.length)
        // "a * b": a star next to a space is a plain character, not emphasis.
        val loose = delim == "*" && end > 0 && (input[i + 1].isWhitespace() || input[end - 1].isWhitespace())
        if (end <= i + delim.length || loose) { builder.append(delim); i += delim.length; continue }
        val inner = input.substring(i + delim.length, end)
        val start = builder.length
        builder.append(inner)
        val style = when (delim) { "**" -> SpanStyle(fontWeight = FontWeight.Bold); "*" -> SpanStyle(fontStyle = FontStyle.Italic); else -> SpanStyle(background = codeColor, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        builder.addStyle(style, start, builder.length)
        i = end + delim.length
    }
    return builder.toAnnotatedString()
}

/** Use the platform text selection menu. The reader overrides the menu providers with its own
 * controller anchored in the reader window; inside a sheet (another window) that controller
 * crashes with "layouts are not part of the same hierarchy", so reset them here. */
@androidx.compose.runtime.Composable
fun PlatformTextMenu(content: @androidx.compose.runtime.Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuToolbarProvider provides null,
        androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuDropdownProvider provides null,
        content = content,
    )
}

@androidx.compose.runtime.Composable
fun AssistantSelectable(content: @androidx.compose.runtime.Composable () -> Unit) {
    PlatformTextMenu { androidx.compose.foundation.text.selection.SelectionContainer(content = content) }
}
