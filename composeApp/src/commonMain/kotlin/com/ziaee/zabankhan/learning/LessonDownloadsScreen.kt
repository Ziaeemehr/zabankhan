package com.ziaee.zabankhan.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.EditorialTopAppBar
import com.ziaee.zabankhan.ui.contentStyle
import com.ziaee.zabankhan.ui.languageName
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

@Composable
internal fun rememberLessonDownloads(language: String, active: Boolean): LessonDownloadsState {
    val scope = rememberCoroutineScope()
    val state = remember { LessonDownloadsState(scope) }
    LaunchedEffect(language, active, state.reload) {
        if (active) {
            launch { state.loadCatalog(language) }
            launch { state.loadInstallations(language) }
        }
    }
    return state
}

internal enum class LessonDownloadAction(val errorMessage: StringResource) {
    Download(Res.string.learn_level_download_error),
    Delete(Res.string.learn_level_delete_error),
}

internal class LessonPackOperation(action: LessonDownloadAction) {
    var progress by mutableStateOf(0f.takeIf { action == LessonDownloadAction.Download })
}

internal class LessonDownloadsState(private val scope: CoroutineScope) {
    var catalogResult by mutableStateOf<Result<LearningPackCatalog>?>(null)
        private set
    var installations by mutableStateOf(emptyMap<String, Result<Map<String, LearningLevelInstallation?>>>())
        private set
    var operations by mutableStateOf(emptyMap<Pair<String, String>, LessonPackOperation>())
        private set
    var failures by mutableStateOf(emptyMap<Pair<String, String>, LessonDownloadAction>())
        private set
    var revision by mutableStateOf(0)
        private set
    var reload by mutableStateOf(0)
        private set

    private var catalogLanguage = ""

    suspend fun loadCatalog(language: String) {
        // Languages can have different catalogs, so the previous one must not answer for this language.
        if (language != catalogLanguage) catalogResult = null
        catalogLanguage = language
        catalogResult = downloadResult { appLearningPackRepository.fetchCatalog(language) }
    }

    suspend fun loadInstallations(language: String) {
        if (language.isEmpty() || language in installations) return
        val loaded = downloadResult {
            learningLevels.associateWith { appLearningPackRepository.installation(language, it) }
        }
        installations = installations + (language to loaded)
        // Levels downloaded by an older version, or on a bad connection, still lack pictures.
        scope.launch { learningLevels.forEach { level -> downloadResult { appLearningPackRepository.completeImages(language, level) } } }
    }

    fun retryCatalog() {
        catalogResult = null
        installations = installations.filterValues { it.isSuccess }
        reload++
    }

    fun changeInstallation(language: String, level: String, action: LessonDownloadAction) {
        val catalog = catalogResult?.getOrNull() ?: return
        if (installations[language]?.getOrNull() == null) return
        val pack = language to level
        if (pack in operations) return
        val operation = LessonPackOperation(action)
        operations = operations + (pack to operation)
        failures = failures - pack
        scope.launch {
            try {
                val result = downloadResult {
                    when (action) {
                        LessonDownloadAction.Download ->
                            appLearningPackRepository.downloadLevel(language, level, catalog) { operation.progress = it }
                        LessonDownloadAction.Delete -> appLearningPackRepository.deleteLevel(language, level)
                    }
                }
                if (result.isFailure) failures = failures + (pack to action)
                val refreshed = downloadResult { appLearningPackRepository.installation(language, level) }
                if (refreshed.isSuccess) {
                    val latest = installations[language]?.getOrNull().orEmpty()
                    installations = installations + (language to Result.success(latest + (level to refreshed.getOrNull())))
                } else {
                    failures = failures + (pack to action)
                }
            } finally {
                revision++
                operations = operations - pack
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
internal fun LessonDownloadsScreen(language: String, state: LessonDownloadsState, back: () -> Unit, openLevel: (String) -> Unit) {
    val catalog = state.catalogResult
    val installations = state.installations[language]
    val levels = learningLevels.mapNotNull { level ->
        catalog?.getOrNull()?.newestFor(language, level)
    }
    Column(Modifier.fillMaxSize()) {
        EditorialTopAppBar(stringResource(Res.string.learn_downloads_title), back = back)
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when {
                catalog?.isFailure == true || (levels.isNotEmpty() && installations?.isFailure == true) -> item {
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
                catalog == null || (levels.isNotEmpty() && installations == null) -> item {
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
                    items(levels, key = { it.level }) { entry ->
                        LevelDownloadRow(entry, state, openLevel = openLevel)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LevelDownloadRow(
    entry: LearningPackEntry,
    state: LessonDownloadsState,
    compact: Boolean = false,
    openLevel: ((String) -> Unit)? = null,
) {
    val language = entry.language
    val level = entry.level.uppercase()
    val pack = language to level
    val installations = state.installations[language]?.getOrNull()
    val installation = installations?.get(level)
    val operation = state.operations[pack]
    val working = operation != null
    val enabled = installations != null && !working
    val failure = state.failures[pack]
    val update = installation != null && entry.version > installation.version
    val downloaded = installation?.audioComplete == true && !update
    val needsNewerCatalog = installation != null && installation.version > entry.version && !downloaded
    val error = failure?.errorMessage ?: Res.string.learn_level_download_error.takeIf { needsNewerCatalog }
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    var menuOpen by remember(pack) { mutableStateOf(false) }
    var confirmDelete by remember(pack) { mutableStateOf(false) }
    val download = { state.changeInstallation(language, level, LessonDownloadAction.Download) }
    val actionHeight = with(LocalDensity.current) { 24.sp.toDp() } + 24.dp

    val overflow: @Composable () -> Unit = {
        Box {
            IconButton(onClick = { menuOpen = true }, enabled = enabled) {
                Icon(Icons.Default.MoreVert, stringResource(Res.string.more_actions))
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.learn_level_delete)) },
                    onClick = {
                        menuOpen = false
                        confirmDelete = true
                    },
                )
            }
        }
    }
    if (compact && downloaded && !working && error == null) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val label = stringResource(Res.string.learn_level_downloaded_at, level)
            Icon(Icons.Default.CheckCircle, null, Modifier.size(16.dp), tint = colors.tertiary)
            Text(label, Modifier.weight(1f), style = typography.labelMedium.merge(contentStyle(label)),
                color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            overflow()
        }
    } else EditorialCard {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(shape = MaterialTheme.shapes.medium, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer) {
                    Box(Modifier.size(if (compact) 40.dp else 48.dp), contentAlignment = Alignment.Center) {
                        Text(level, style = typography.titleMedium.merge(contentStyle(level)), maxLines = 1)
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val name = Languages.byCode(language)?.let { languageName(it) } ?: language
                    val title = stringResource(Res.string.learn_downloads_level_title, name, level)
                    Text(title, style = (if (compact) typography.titleSmall else typography.titleMedium).merge(contentStyle(title)))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        DownloadMeta(
                            Icons.AutoMirrored.Filled.MenuBook,
                            pluralStringResource(Res.plurals.learn_downloads_lessons, entry.lessons, formatReaderNumber(entry.lessons)),
                        )
                        DownloadMeta(
                            Icons.Default.Layers,
                            pluralStringResource(Res.plurals.learn_downloads_units, entry.units, formatReaderNumber(entry.units)),
                        )
                        DownloadMeta(Icons.Default.Download, formatResourceSize(entry.bytes + entry.audioBytes))
                        if (downloaded) DownloadMeta(
                            Icons.Default.CheckCircle, stringResource(Res.string.learn_level_downloaded),
                            tint = colors.tertiary,
                        )
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = actionHeight),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    working -> {
                        val progress = operation?.progress
                        if (progress == null) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            CircularProgressIndicator(progress = { progress }, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(
                                stringResource(Res.string.learn_downloads_percent, formatReaderNumber((progress * 100).roundToInt())),
                                style = typography.labelMedium,
                            )
                        }
                    }
                    error != null -> {
                        val message = stringResource(error)
                        Text(message, Modifier.weight(1f), color = colors.error, style = typography.labelMedium.merge(contentStyle(message)),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextButton(
                            enabled = enabled,
                            onClick = {
                                if (failure != null) state.changeInstallation(language, level, failure)
                                else state.retryCatalog()
                            },
                        ) { Text(stringResource(Res.string.learn_level_retry)) }
                    }
                    downloaded -> {
                        if (openLevel != null) FilledTonalButton(onClick = { openLevel(level) }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.padding(end = 6.dp).size(18.dp))
                            Text(stringResource(Res.string.learn_level_open), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        overflow()
                    }
                    update -> {
                        Text(
                            stringResource(Res.string.learn_level_new_version),
                            modifier = Modifier.weight(1f, fill = false),
                            color = colors.onSurfaceVariant,
                            style = typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Button(onClick = download, enabled = enabled) {
                            Text(stringResource(Res.string.learn_level_update), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    else -> FilledTonalButton(onClick = download, enabled = enabled) {
                        Icon(Icons.Default.Download, null, Modifier.padding(end = 6.dp).size(18.dp))
                        Text(
                            stringResource(if (installation == null) Res.string.learn_level_download else Res.string.learn_level_retry),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = {
                val title = stringResource(Res.string.learn_level_delete_title, level)
                Text(title, style = MaterialTheme.typography.headlineSmall.merge(contentStyle(title)))
            },
            text = { Text(stringResource(Res.string.learn_level_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    state.changeInstallation(language, level, LessonDownloadAction.Delete)
                }, enabled = enabled) { Text(stringResource(Res.string.learn_level_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(Res.string.cancel)) }
            },
        )
    }
}

@Composable
private fun DownloadMeta(icon: ImageVector, text: String, tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        val color = tint
        Icon(icon, null, Modifier.size(16.dp), tint = color)
        Text(text, style = MaterialTheme.typography.labelMedium.merge(contentStyle(text)), color = color,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
