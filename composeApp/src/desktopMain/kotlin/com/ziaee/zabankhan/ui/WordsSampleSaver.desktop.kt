package com.ziaee.zabankhan.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.ziaee.zabankhan.files.saveDesktopFile

@Composable internal actual fun rememberWordsSampleSaver(): (String, String) -> Unit = remember {
    { text, name -> saveDesktopFile(name) { it.writeText(text) } }
}
