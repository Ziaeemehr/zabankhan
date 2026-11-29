package com.ziaee.zabankhan.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.EditorialTopAppBar
import com.ziaee.zabankhan.ui.contentStyle
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

@Composable
internal fun rememberLessonDownloads(active: Boolean): LessonDownloadsState {
    val scope = rememberCoroutineScope()
    val state = remember { LessonDownloadsState(scope) }
    LaunchedEffect(active, state.reload) {
        if (active) {
            launch { state.loadCatalog() }
            launch { state.loadInstallations() }
        }
    }
    return state
}

internal enum class LessonDownloadAction(val errorMessage: StringResource) {
    Download(Res.string.learn_level_download_error),
    Delete(Res.string.learn_level_delete_error),
}

internal class LessonDownloadsState(private val scope: CoroutineScope) {
    var catalogResult by mutableStateOf<Result<LearningPackCatalog>?>(null)
        private set
    var installations by mutableStateOf<Result<Map<String, LearningLevelInstallation?>>?>(null)
        private set
    var workingLevel by mutableStateOf<String?>(null)
        private set
    var progress by mutableStateOf<Float?>(null)
        private set
    var failures by mutableStateOf(emptyMap<String, LessonDownloadAction>())
        private set
    var revision by mutableStateOf(0)
        private set
    var reload by mutableStateOf(0)
        private set

    suspend fun loadCatalog() {
        catalogResult = downloadResult { appLearningPackRepository.fetchCatalog() }
    }

    suspend fun loadInstallations() {
        if (installations != null) return
        installations = downloadResult {
            learningLevels.associateWith { appLearningPackRepository.installation(it) }
        }
    }

    fun retryCatalog() {
        catalogResult = null
        if (installations?.isFailure == true) installations = null
        reload++
    }

    fun shouldOffer(level: String): Boolean {
        val installed = installations?.getOrNull() ?: return false
        val installation = installed[level] ?: return true
        val entry = catalogResult?.getOrNull()?.newestFor(level)
        return !installation.audioComplete || (entry != null && entry.version > installation.version)
    }

    fun changeInstallation(level: String, action: LessonDownloadAction) {
        if (workingLevel != null) return
        val catalog = catalogResult?.getOrNull() ?: return
        val installed = installations?.getOrNull() ?: return
        workingLevel = level
        progress = null
        failures = failures - level
        scope.launch {
            try {
                val result = downloadResult {
                    when (action) {
                        LessonDownloadAction.Download -> appLearningPackRepository.downloadLevel(level, catalog) { progress = it }
                        LessonDownloadAction.Delete -> appLearningPackRepository.deleteLevel(level)
                    }
                }
                if (result.isFailure) failures = failures + (level to action)
                installations = downloadResult {
                    installed + (level to appLearningPackRepository.installation(level))
                }
            } finally {
                revision++
                workingLevel = null
            }
        }
    }
}

private inline fun <T> downloadResult(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Result.failure(error)
    }

@Composable
internal fun LessonDownloadsScreen(state: LessonDownloadsState, back: () -> Unit) {
    val catalog = state.catalogResult
    val installations = state.installations
    val levels = learningLevels.mapNotNull { level ->
        catalog?.getOrNull()?.newestFor(level)?.let { level to it }
    }
    val rowHeight = with(LocalDensity.current) { 128.sp.toDp() }.coerceAtLeast(128.dp)
    Column(Modifier.fillMaxSize()) {
        EditorialTopAppBar(stringResource(Res.string.learn_downloads_title), back = back)
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when {
                catalog?.isFailure == true || installations?.isFailure == true -> item {
                    EditorialCard {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Text(
                                stringResource(Res.string.learn_level_catalog_offline),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = state::retryCatalog) {
                                Text(stringResource(Res.string.learn_level_retry))
                            }
                        }
                    }
                }
                catalog == null || installations == null -> item {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                levels.isEmpty() -> item {
                    Text(
                        stringResource(Res.string.learn_downloads_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                else -> {
                    item {
                        Text(
                            stringResource(Res.string.learn_downloads_intro),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(levels, key = { it.first }) { (level, entry) ->
                        LevelDownloadRow(
                            level = level,
                            entry = entry,
                            installation = installations.getOrThrow()[level],
                            working = state.workingLevel == level,
                            progress = if (state.workingLevel == level) state.progress else null,
                            failure = state.failures[level],
                            enabled = state.workingLevel == null,
                            modifier = Modifier.height(rowHeight),
                            change = { state.changeInstallation(level, it) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LevelDownloadRow(
    level: String,
    entry: LearningPackEntry,
    installation: LearningLevelInstallation?,
    working: Boolean,
    progress: Float?,
    failure: LessonDownloadAction?,
    enabled: Boolean,
    modifier: Modifier,
    change: (LessonDownloadAction) -> Unit,
) {
    val update = installation != null && entry.version > installation.version
    val downloaded = installation?.audioComplete == true && !update
    val needsNewerCatalog = installation != null && installation.version > entry.version && !downloaded
    val error = failure?.errorMessage ?: if (needsNewerCatalog) Res.string.learn_level_download_error else null
    EditorialCard(modifier) {
        Row(
            Modifier.fillMaxSize().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(.56f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val title = stringResource(Res.string.learn_select_level, level)
                val summary = stringResource(
                    Res.string.learn_downloads_summary,
                    pluralStringResource(Res.plurals.learn_downloads_lessons, entry.lessons, formatReaderNumber(entry.lessons)),
                    pluralStringResource(Res.plurals.learn_downloads_units, entry.units, formatReaderNumber(entry.units)),
                    formatResourceSize(entry.bytes + entry.audioBytes),
                )
                Text(title, style = MaterialTheme.typography.titleMedium.merge(contentStyle(title)))
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall.merge(contentStyle(summary)),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (working) {
                    if (progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                } else if (error != null) {
                    val message = stringResource(error)
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall.merge(contentStyle(message)),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            Box(Modifier.weight(.44f), contentAlignment = Alignment.CenterEnd) {
                when {
                    working -> progress?.let {
                        val percent = stringResource(
                            Res.string.learn_downloads_percent,
                            formatReaderNumber((it * 100).roundToInt()),
                        )
                        Text(percent, style = MaterialTheme.typography.labelMedium)
                    }
                    downloaded && failure == null -> Column(horizontalAlignment = Alignment.End) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Default.CheckCircle, null, Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            val label = stringResource(Res.string.learn_level_downloaded)
                            Text(label, style = MaterialTheme.typography.labelMedium.merge(contentStyle(label)))
                        }
                        TextButton(onClick = { change(LessonDownloadAction.Delete) }, enabled = enabled) {
                            Text(stringResource(Res.string.learn_level_delete))
                        }
                    }
                    needsNewerCatalog && failure == null -> {
                        TextButton(onClick = { change(LessonDownloadAction.Delete) }, enabled = enabled) {
                            Text(stringResource(Res.string.learn_level_delete))
                        }
                    }
                    else -> FilledTonalButton(
                        onClick = { change(failure ?: LessonDownloadAction.Download) },
                        enabled = enabled,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        val label = stringResource(when {
                            failure != null || (!update && installation != null) -> Res.string.learn_level_retry
                            update -> Res.string.learn_level_update
                            else -> Res.string.learn_level_download
                        })
                        Text(label, style = contentStyle(label), textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}
