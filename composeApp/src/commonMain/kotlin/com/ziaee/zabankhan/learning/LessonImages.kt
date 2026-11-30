package com.ziaee.zabankhan.learning

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material3.MaterialTheme
import com.ziaee.zabankhan.pdf.AppFiles
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.loadImportImage
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath
import org.jetbrains.compose.resources.painterResource

private const val LEARNING_CONTENT_BASE = "https://ziaeemehr.github.io/zabankhan-learn/"

internal fun isRemoteLessonImageKey(key: String?): Boolean =
    key?.let { '/' in it && !it.startsWith('/') && '\\' !in it && it.split('/').none { part -> part == ".." || part.isEmpty() } } == true

internal fun learningImageCachePath(filesDir: String, path: String): String =
    "${filesDir.trimEnd('/')}/learning/images/$path"

private fun bundledLessonCover(key: String?) = when (key) {
    "meeting" -> Res.drawable.lesson_meeting
    "cafe" -> Res.drawable.lesson_cafe
    "directions" -> Res.drawable.lesson_directions
    "market" -> Res.drawable.lesson_market
    "train_station" -> Res.drawable.lesson_train_station
    "family" -> Res.drawable.lesson_family
    else -> null
}

internal suspend fun downloadLessonImage(path: String): String? = withContext(Dispatchers.IO) {
    if (!isRemoteLessonImageKey(path)) return@withContext null
    val target = learningImageCachePath(AppFiles.filesDir, path).toPath()
    val fs = FileSystem.SYSTEM
    try {
        if (fs.metadataOrNull(target)?.isRegularFile == true) return@withContext target.toString()
        val response = learningPackHttp.get(LEARNING_CONTENT_BASE + path)
        if (response.status != HttpStatusCode.OK) return@withContext null
        val parent = requireNotNull(target.parent)
        fs.createDirectories(parent)
        val temp = "$target.tmp".toPath()
        try {
            fs.write(temp) { write(response.bodyAsBytes()) }
            fs.atomicMove(temp, target)
        } catch (error: Throwable) {
            if (fs.exists(temp)) fs.delete(temp)
            throw error
        }
        target.toString()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun rememberRemoteLessonImage(path: String): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(null, path) {
        value = try {
            withContext(Dispatchers.IO) { downloadLessonImage(path)?.let(::loadImportImage) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }
    return bitmap
}

@Composable
internal fun LessonCoverImage(
    key: String?,
    modifier: Modifier = Modifier,
    placeholder: @Composable BoxScope.() -> Unit = {},
) {
    val bundled = bundledLessonCover(key)
    val remote = if (bundled == null && isRemoteLessonImageKey(key)) rememberRemoteLessonImage(requireNotNull(key)) else null
    val painter: Painter? = when {
        bundled != null -> painterResource(bundled)
        remote != null -> BitmapPainter(remote)
        else -> null
    }
    if (painter != null) {
        Image(painter, null, modifier, contentScale = ContentScale.Crop)
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), Alignment.Center, content = placeholder)
    }
}
