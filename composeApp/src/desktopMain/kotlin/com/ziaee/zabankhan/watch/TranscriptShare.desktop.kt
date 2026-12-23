package com.ziaee.zabankhan.watch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.ziaee.zabankhan.files.saveDesktopFile

@Composable internal actual fun rememberTranscriptShare(): (String, String?) -> Unit = remember {
    { text, name -> saveDesktopFile(name ?: "transcript.txt") { it.writeText(text) } }
}
