package com.ziaee.zabankhan.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.content.DeckImages
import com.ziaee.zabankhan.images.encodeArticleJpeg
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.flashcard_image_description
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import okio.FileSystem
import okio.Path.Companion.toPath
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.stringResource

private const val FLASHCARD_IMAGE_EDGE = 720

internal suspend fun importFlashcardImage(path: String): String? = withContext(Dispatchers.IO) {
    if (path.isEmpty()) return@withContext null
    val file = path.toPath()
    try {
        val bytes = FileSystem.SYSTEM.read(file) { readByteArray() }
        encodeArticleJpeg(bytes, FLASHCARD_IMAGE_EDGE, 80, FLASHCARD_IMAGE_EDGE)?.toByteString()?.base64()
    } catch (_: Exception) {
        null
    } finally {
        FileSystem.SYSTEM.delete(file, mustExist = false)
    }
}

@Composable
internal fun FlashcardImage(encoded: String?, modifier: Modifier = Modifier, lang: String? = null, word: String? = null, large: Boolean = false) {
    if (encoded == null && (lang == null || word == null)) return
    val bitmap by produceState<ImageBitmap?>(null, encoded, lang, word) {
        value = null
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = encoded?.decodeBase64()?.toByteArray() ?: DeckImages.load(lang!!, word!!)
                bytes?.decodeToImageBitmap()
            }.getOrNull()
        }
    }
    bitmap?.let {
        val ratio = it.width.toFloat() / it.height
        val size = if (large) Modifier.fillMaxWidth().widthIn(max = 420.dp).aspectRatio(ratio)
        else Modifier.widthIn(max = (152f * ratio).dp).height(152.dp)
        Image(
            bitmap = it,
            contentDescription = stringResource(Res.string.flashcard_image_description),
            contentScale = ContentScale.Fit,
            modifier = modifier.then(size).clip(RoundedCornerShape(12.dp)),
        )
    }
}
