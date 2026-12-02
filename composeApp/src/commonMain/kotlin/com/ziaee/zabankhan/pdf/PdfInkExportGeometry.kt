package com.ziaee.zabankhan.pdf

/** Maps the displayed, top-left-origin ink overlay into crop-local PDF coordinates. */
internal class PdfInkExportGeometry(
    private val width: Double,
    private val height: Double,
    rotationDegrees: Int,
) {
    private val rotation = (rotationDegrees % 360 + 360) % 360
    val displayedWidth: Double = if (rotation == 90 || rotation == 270) height else width
    val displayedHeight: Double = if (rotation == 90 || rotation == 270) width else height

    fun x(u: Float, v: Float): Double = width * when (rotation) {
        90 -> v.toDouble()
        180 -> 1.0 - u
        270 -> 1.0 - v
        else -> u.toDouble()
    }

    fun y(u: Float, v: Float): Double = height * when (rotation) {
        90 -> u.toDouble()
        180 -> v.toDouble()
        270 -> 1.0 - u
        else -> 1.0 - v
    }
}
