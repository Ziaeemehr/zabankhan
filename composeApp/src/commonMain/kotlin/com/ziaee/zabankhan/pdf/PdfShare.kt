package com.ziaee.zabankhan.pdf

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Platform share sheet for the PDF; [ink] (page index to strokes) is burned in where the platform supports it. */
@Composable internal expect fun rememberPdfShare(): (path: String, ink: Map<Int, List<InkStroke>>, color: (InkStroke) -> Color) -> Unit
