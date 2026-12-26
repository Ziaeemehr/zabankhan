package com.ziaee.zabankhan.learning

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.Alignment
import androidx.compose.ui.layout.ContentScale
import androidx.compose.material3.MaterialTheme
import com.ziaee.zabankhan.lang.learnBase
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

private val learningImageCache = linkedMapOf<String, ImageBitmap>()

internal fun isRemoteLessonImageKey(key: String?): Boolean =
    key?.let { '/' in it && !it.startsWith('/') && '\\' !in it && it.split('/').none { part -> part == ".." || part.isEmpty() } } == true

/** Bump when the remote grammar posters are re-rendered so devices drop the old cached files. */
internal const val POSTER_CACHE_VERSION = 3

internal fun learningImageCachePath(filesDir: String, path: String): String {
    val dir = if ("/infographics/" in path) "images-posters-v$POSTER_CACHE_VERSION" else "images"
    return "${filesDir.trimEnd('/')}/learning/$dir/$path"
}

internal fun bundledLessonCover(key: String?) = when (key) {
    "meeting" -> Res.drawable.lesson_meeting
    "cafe" -> Res.drawable.lesson_cafe
    "directions" -> Res.drawable.lesson_directions
    "market" -> Res.drawable.lesson_market
    "train_station" -> Res.drawable.lesson_train_station
    "family" -> Res.drawable.lesson_family
    "pilot_a2_visite" -> Res.drawable.lesson_pilot_a2_visite
    "pilot_a2_atelier" -> Res.drawable.lesson_pilot_a2_atelier
    "pilot_a2_retrait" -> Res.drawable.lesson_pilot_a2_retrait
    "pilot_a2_bibliotheque" -> Res.drawable.lesson_pilot_a2_bibliotheque
    "pilot_a2_livraison" -> Res.drawable.lesson_pilot_a2_livraison
    "pilot_a2_cinema" -> Res.drawable.lesson_pilot_a2_cinema
    "pilot_b1_concert" -> Res.drawable.lesson_pilot_b1_concert
    "pilot_b1_exposition" -> Res.drawable.lesson_pilot_b1_exposition
    "pilot_b1_atelier" -> Res.drawable.lesson_pilot_b1_atelier
    "pilot_a1_boulangerie" -> Res.drawable.lesson_pilot_a1_boulangerie
    "pilot_a2_parapluie" -> Res.drawable.lesson_pilot_a2_parapluie
    "pilot_b1_arret" -> Res.drawable.lesson_pilot_b1_arret
    "pilot_b1_location" -> Res.drawable.lesson_pilot_b1_location
    "pilot_b1_correspondance" -> Res.drawable.lesson_pilot_b1_correspondance
    "pilot_b1_accueil" -> Res.drawable.lesson_pilot_b1_accueil
    "pilot_b1_expose" -> Res.drawable.lesson_pilot_b1_expose
    "pilot_b1_article" -> Res.drawable.lesson_pilot_b1_article
    "pilot_b1_reparation" -> Res.drawable.lesson_pilot_b1_reparation
    "pilot_b1_velo" -> Res.drawable.lesson_pilot_b1_velo
    "pilot_b1_acces" -> Res.drawable.lesson_pilot_b1_acces
    "pilot_b1_fete" -> Res.drawable.lesson_pilot_b1_fete
    "pilot_b1_trajets" -> Res.drawable.lesson_pilot_b1_trajets
    "pilot_b1_hotel" -> Res.drawable.lesson_pilot_b1_hotel
    "pilot_b1_chauffage" -> Res.drawable.lesson_pilot_b1_chauffage
    "pilot_b1_support" -> Res.drawable.lesson_pilot_b1_support
    "pilot_b1_relais" -> Res.drawable.lesson_pilot_b1_relais
    "pilot_b1_report" -> Res.drawable.lesson_pilot_b1_report
    "pilot_b1_retour" -> Res.drawable.lesson_pilot_b1_retour
    "pilot_b1_sources" -> Res.drawable.lesson_pilot_b1_sources
    "pilot_b1_rectificatif" -> Res.drawable.lesson_pilot_b1_rectificatif
    "pilot_b1_couture" -> Res.drawable.lesson_pilot_b1_couture
    "pilot_b1_pluie" -> Res.drawable.lesson_pilot_b1_pluie
    else -> null
}

internal fun deleteLessonImage(path: String) {
    if (!isRemoteLessonImageKey(path)) return
    learningImageCache.remove(path)
    FileSystem.SYSTEM.delete(learningImageCachePath(AppFiles.filesDir, path).toPath(), mustExist = false)
}

internal suspend fun downloadLessonImage(path: String): String? = withContext(Dispatchers.IO) {
    if (!isRemoteLessonImageKey(path)) return@withContext null
    val target = learningImageCachePath(AppFiles.filesDir, path).toPath()
    val fs = FileSystem.SYSTEM
    try {
        if (fs.metadataOrNull(target)?.isRegularFile == true) return@withContext target.toString()
        val base = if (path.startsWith("images/en/")) ENGLISH_CONTENT_BASE else learnBase(path.split('/')[1])
        val response = learningPackHttp.get(base + path)
        if (response.status != HttpStatusCode.OK) return@withContext null
        val bytes = response.bodyAsBytes()
        val parent = requireNotNull(target.parent)
        fs.createDirectories(parent)
        val temp = "$target.tmp".toPath()
        try {
            fs.write(temp) { write(bytes) }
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
        value = loadLearningImage(path)
    }
    return bitmap
}

internal suspend fun loadLearningImage(path: String): ImageBitmap? = try {
    learningImageCache[path] ?: withContext(Dispatchers.IO) { downloadLessonImage(path)?.let(::loadImportImage) }?.also { bitmap ->
        learningImageCache[path] = bitmap
        if (learningImageCache.size > 12) learningImageCache.remove(learningImageCache.keys.first())
    }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}


@Composable
internal fun LessonCoverImage(
    key: String?,
    modifier: Modifier = Modifier,
    showPlaceholder: Boolean = true,
    overlay: (@Composable BoxScope.() -> Unit)? = null,
    contentScale: ContentScale = ContentScale.Crop,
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
        if (overlay == null) {
            Image(painter, null, modifier, contentScale = contentScale, alignment = Alignment.TopCenter)
        } else {
            Box(modifier) {
                Image(painter, null, Modifier.fillMaxWidth(), contentScale = contentScale, alignment = Alignment.TopCenter)
                overlay()
            }
        }
    } else if (showPlaceholder) {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), Alignment.Center, content = placeholder)
    }
}
