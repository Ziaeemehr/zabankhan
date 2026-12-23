package com.ziaee.zabankhan.pdf

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Undo and redo for the drawing of one open document. An edit is a whole page before and after, so erasing can be undone too. */
internal class PdfInkHistory {
    internal class Edit(val page: Int, val before: List<InkStroke>, val after: List<InkStroke>)

    private var done by mutableStateOf(emptyList<Edit>())
    private var undone by mutableStateOf(emptyList<Edit>())
    val canUndo get() = done.isNotEmpty()
    val canRedo get() = undone.isNotEmpty()

    fun record(page: Int, before: List<InkStroke>, after: List<InkStroke>) {
        if (before == after) return
        done = (done + Edit(page, before, after)).takeLast(LIMIT)
        undone = emptyList()
    }

    /** The page and the strokes to put back, or null when there is nothing to undo. */
    fun undo(): Pair<Int, List<InkStroke>>? {
        val edit = done.lastOrNull() ?: return null
        done = done.dropLast(1)
        undone = undone + edit
        return edit.page to edit.before
    }

    fun redo(): Pair<Int, List<InkStroke>>? {
        val edit = undone.lastOrNull() ?: return null
        undone = undone.dropLast(1)
        done = done + edit
        return edit.page to edit.after
    }

    private companion object { const val LIMIT = 100 }
}
