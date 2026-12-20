package com.ziaee.zabankhan.grammar

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.learning.downloadLessonImage
import com.ziaee.zabankhan.learning.interactiveLessonColors
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.poster_share_text
import com.ziaee.zabankhan.resources.poster_viewer_close
import com.ziaee.zabankhan.resources.poster_viewer_share
import com.ziaee.zabankhan.ui.loadImportImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun PosterViewer(file: String, title: String, onClose: () -> Unit) {
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { downloadLessonImage(file)?.let(::loadImportImage) }
    }
    val cachedPath by produceState<String?>(null, file) { value = withContext(Dispatchers.IO) { downloadLessonImage(file) } }
    var scale by remember(file) { mutableFloatStateOf(1f) }
    var offsetX by remember(file) { mutableFloatStateOf(0f) }
    var offsetY by remember(file) { mutableFloatStateOf(0f) }
    var viewport by remember(file) { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val share = rememberPosterShare()
    val shareText = stringResource(Res.string.poster_share_text, title, ZABANKHAN_STORE_URL)
    Box(Modifier.fillMaxSize().background(interactiveLessonColors().page).windowInsetsPadding(WindowInsets.statusBars), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().padding(12.dp).clipToBounds().onSizeChanged { viewport = it }.pointerInput(file) {
            detectTransformGestures { _, pan, zoomChange, _ ->
                scale = (scale * zoomChange).coerceIn(1f, 5f)
                val imageWidth = bitmap?.let { it.width.toFloat() } ?: viewport.width.toFloat()
                val imageHeight = bitmap?.let { it.height.toFloat() } ?: viewport.height.toFloat()
                val fit = minOf(viewport.width / imageWidth.coerceAtLeast(1f), viewport.height / imageHeight.coerceAtLeast(1f))
                val maxX = (imageWidth * fit * (scale - 1f) / 2f).coerceAtLeast(0f)
                val maxY = (imageHeight * fit * (scale - 1f) / 2f).coerceAtLeast(0f)
                offsetX = (offsetX + pan.x).coerceIn(-maxX, maxX)
                offsetY = (offsetY + pan.y).coerceIn(-maxY, maxY)
            }
        }.pointerInput(file) {
            detectTapGestures(onDoubleTap = {
                scale = 1f
                offsetX = 0f
                offsetY = 0f
            })
        }, contentAlignment = Alignment.Center) {
            if (bitmap == null) CircularProgressIndicator()
            else Image(bitmap!!, title, Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale, translationX = offsetX, translationY = offsetY))
        }
        IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.poster_viewer_close), tint = MaterialTheme.colorScheme.onSurface)
        }
        IconButton(onClick = { cachedPath?.let { share(it, shareText) } }, modifier = Modifier.align(Alignment.TopEnd), enabled = cachedPath != null) {
            Icon(Icons.Default.Share, stringResource(Res.string.poster_viewer_share), tint = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
internal fun PosterThumbnail(file: String, title: String, modifier: Modifier = Modifier) {
    val path by produceState<String?>(null, file) { value = withContext(Dispatchers.IO) { downloadLessonImage(file) } }
    val share = rememberPosterShare()
    val shareText = stringResource(Res.string.poster_share_text, title, ZABANKHAN_STORE_URL)
    Box(modifier.fillMaxWidth().aspectRatio(1080f / 1920f), contentAlignment = Alignment.Center) {
        PosterImage(file, title, Modifier.fillMaxSize())
        IconButton(onClick = { path?.let { share(it, shareText) } }, enabled = path != null,
            modifier = Modifier.align(Alignment.TopEnd).padding(2.dp).size(34.dp).background(MaterialTheme.colorScheme.surface.copy(alpha = .88f), androidx.compose.foundation.shape.CircleShape)) {
            Icon(Icons.Default.Share, stringResource(Res.string.poster_viewer_share), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface)
        }
    }
}
