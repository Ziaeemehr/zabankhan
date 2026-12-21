package com.ziaee.zabankhan.assistant

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

val AssistantIcon: ImageVector by lazy {
    ImageVector.Builder("AssistantIcon", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(4f, 4f); lineTo(18f, 4f); quadTo(20f, 4f, 20f, 6f); lineTo(20f, 14f)
            quadTo(20f, 16f, 18f, 16f); lineTo(10f, 16f); lineTo(5f, 20f); lineTo(5f, 16f)
            quadTo(3f, 16f, 3f, 14f); lineTo(3f, 6f); quadTo(3f, 4f, 4f, 4f); close()
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(16.5f, 1f); lineTo(17.5f, 4f); lineTo(20.5f, 5f); lineTo(17.5f, 6f); lineTo(16.5f, 9f)
            lineTo(15.5f, 6f); lineTo(12.5f, 5f); lineTo(15.5f, 4f); close()
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(10f, 10f); lineTo(13f, 10f); lineTo(13f, 13f); lineTo(10f, 13f); close()
        }
    }.build()
}
