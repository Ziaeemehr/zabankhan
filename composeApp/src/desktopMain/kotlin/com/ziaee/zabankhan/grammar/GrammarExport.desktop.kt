package com.ziaee.zabankhan.grammar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.ziaee.zabankhan.files.saveDesktopFile
import java.io.File

@Composable actual fun rememberGrammarExport(): (String, String?, Boolean) -> Unit = remember {
    { text, name, _ -> saveDesktopFile(grammarExportFileName(name, "note.md")) { it.writeText(text) } }
}

@Composable actual fun rememberGrammarPdfExport(): (List<GrammarPdfBlock>, String, String) -> Unit = remember {
    { blocks, name, appName ->
        saveDesktopFile(grammarExportFileName(name, "note.pdf")) { writeGrammarPdf(blocks, appName, it) }
    }
}

@Composable actual fun rememberPosterShare(): (String, String) -> Unit = remember {
    { path, _ ->
        val poster = File(path)
        saveDesktopFile(poster.name) { poster.copyTo(it, overwrite = true) }
    }
}
