package com.ziaee.zabankhan.images

import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

internal actual fun encodeArticleJpeg(bytes: ByteArray, maxWidth: Int, quality: Int, maxHeight: Int): ByteArray? =
    runCatching {
        val decoded = ImageIO.read(bytes.inputStream()) ?: Image.makeFromEncoded(bytes).use { image ->
            requireNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { ImageIO.read(it.bytes.inputStream()) }
        }
        val (width, height) = scaledDimensions(decoded.width, decoded.height, maxWidth, maxHeight)
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        image.createGraphics().let { graphics ->
            try {
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
                graphics.drawImage(decoded, 0, 0, width, height, Color.WHITE, null)
            } finally { graphics.dispose() }
        }
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        try {
            val output = ByteArrayOutputStream()
            ImageIO.createImageOutputStream(output).use {
                writer.output = it
                val params = writer.defaultWriteParam.apply {
                    compressionMode = ImageWriteParam.MODE_EXPLICIT
                    compressionQuality = quality.coerceIn(0, 100) / 100f
                }
                writer.write(null, IIOImage(image, null, null), params)
            }
            output.toByteArray()
        } finally { writer.dispose() }
    }.getOrNull()
