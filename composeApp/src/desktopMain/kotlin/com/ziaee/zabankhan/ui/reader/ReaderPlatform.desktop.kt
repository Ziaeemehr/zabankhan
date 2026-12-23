package com.ziaee.zabankhan.ui.reader

import androidx.compose.runtime.Composable
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date

@Composable
internal actual fun rememberReaderProcessTextActions(text: String): List<ProcessTextAction> = emptyList()
internal actual val needsReadOnlyTouchSelection = false
internal actual fun formatReaderDate(timestampMs: Long): String =
    DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(timestampMs))
internal actual fun formatReaderNumber(number: Int): String = NumberFormat.getIntegerInstance().format(number)
