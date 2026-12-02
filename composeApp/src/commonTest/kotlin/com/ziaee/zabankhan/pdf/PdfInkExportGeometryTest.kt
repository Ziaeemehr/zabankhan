package com.ziaee.zabankhan.pdf

import kotlin.test.Test
import kotlin.test.assertEquals

class PdfInkExportGeometryTest {
    @Test fun mapsAnAsymmetricInkPointIntoTheUnrotatedCropBox() {
        val expected = mapOf(
            0 to (100.0 to 300.0),
            90 to (250.0 to 200.0),
            180 to (300.0 to 500.0),
            270 to (150.0 to 600.0),
            -90 to (150.0 to 600.0),
        )
        expected.forEach { (rotation, point) ->
            val geometry = PdfInkExportGeometry(400.0, 800.0, rotation)
            assertEquals(point.first, geometry.x(.25f, .625f), "x at $rotation°")
            assertEquals(point.second, geometry.y(.25f, .625f), "y at $rotation°")
            val swapsAxes = rotation % 180 != 0
            assertEquals(if (swapsAxes) 800.0 else 400.0, geometry.displayedWidth)
            assertEquals(if (swapsAxes) 400.0 else 800.0, geometry.displayedHeight)
        }
    }
}
