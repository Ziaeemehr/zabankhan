package com.ziaee.zabankhan.ui

// Words screen: deck tree with scope rows, based on French Reader ui/VocabListScreen.kt and since diverged; platform services use the shared container.
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ManageSearch
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.content.*
import com.ziaee.zabankhan.data.*
import com.ziaee.zabankhan.files.*
import com.ziaee.zabankhan.lang.*
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.srs.*
import com.ziaee.zabankhan.ui.reader.containerColor
import com.ziaee.zabankhan.ui.reader.pieColor
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import okio.FileSystem
import okio.Path.Companion.toPath
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.getString
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

/** Scope sentinels for deck filters. Room-generated deck IDs are positive. */
const val VOCAB_SCOPE_ALL = -1L
const val VOCAB_SCOPE_UNFILED = -2L

class VocabListViewModel(
    private val app: AppViewModel, private val settings: AppSettings, private val scope: CoroutineScope,
) {
    private val db = app.container.database
    private val lang = requireNotNull(settings.learningLang)
    private val repository = ImportRepository(db, requireNotNull(Languages.byCode(lang)), settings.meaningLang)
    val entries = db.vocab().observeAll(lang).stateIn(scope, SharingStarted.Eagerly, emptyList())
    val lists = db.vocab().observeLists(lang).stateIn(scope, SharingStarted.Eagerly, emptyList())
    val logs = flow { while (true) { emit(db.vocab().reviewLogSince(lang, 0)); delay(30_000) } }
    fun setLearned(entry: VocabEntry, learned: Boolean) = app.action {
        db.vocab().update(if (!learned && entry.leitnerBox >= 5)
            entry.copy(learned = false, leitnerBox = 4, nextReviewAtMs = nowMs())
            else entry.copy(learned = learned))
    }
    fun edit(entry: VocabEntry) = app.action {
        db.vocab().editCard(entry)
    }
    fun delete(entry: VocabEntry) = app.action { db.vocab().delete(entry) }
    fun delete(ids: List<Long>) = app.action { ids.chunked(900).forEach { db.vocab().deleteIds(it) } }
    fun moveToList(ids: List<Long>, listId: Long?) = app.action { ids.chunked(900).forEach { db.vocab().moveToList(it, listId) } }
    fun createList(name: String, parentSyncId: String? = null, onCreated: (Long) -> Unit) = app.action {
        if (name.isNotBlank()) onCreated(db.vocab().insertList(VocabList(lang = lang, name = name.trim(), parentSyncId = parentSyncId)))
    }
    fun moveDeck(deck: VocabList, parentId: Long?) = app.action { db.vocab().moveDeck(deck.id, parentId) }

    fun toggleDeckSuspension(deck: VocabList, paused: Boolean) = app.action {
        val (key, number) = deck.suspensionPreference()
        app.container.settings.setSuspendedReviewLessons(
            key, toSuspend = if (paused) setOf(number) else emptySet(),
            toResume = if (paused) emptySet() else setOf(number),
        )
    }
    fun renameList(list: VocabList, name: String) = app.action {
        if (name.isNotBlank()) db.vocab().renameList(list.id, name.trim())
    }
    fun deleteList(list: VocabList, deleteCards: Boolean, includeSubDecks: Boolean = false) =
        app.action { db.vocab().deleteListAndCards(list.id, deleteCards, includeSubDecks) }
    fun importAnki(file: PickedFile, keepProgress: Boolean, onDone: (WordImportResult?) -> Unit) = scope.launch {
        val path = file.path.toPath()
        val result = try {
            if (file.displayName.substringAfterLast('.', "").lowercase() in FileKind.ANKI.extensions) {
                val bytes = withContext(Dispatchers.IO) {
                    val size = FileSystem.SYSTEM.metadata(path).size
                    require(size != null && size in 1L..(256L * 1024 * 1024)) { "Invalid Anki package size" }
                    FileSystem.SYSTEM.read(path) { readByteArray(size) }
                }
                repository.anki(bytes, keepProgress)
            } else {
                val json = withContext(Dispatchers.IO) { FileSystem.SYSTEM.read(path) { readUtf8() } }
                repository.anki(json, keepProgress)
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { null }
        onDone(result)
    }
    fun importCsv(file: CsvWordFile, target: CsvImportTarget, onDone: (WordImportResult?) -> Unit) = scope.launch {
        onDone(try { repository.csv(file, target) } catch (e: CancellationException) { throw e } catch (_: Exception) { null })
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun VocabListScreen(
    appVm: AppViewModel,
    settings: AppSettings,
    onBack: () -> Unit,
    onOpenReview: (Long) -> Unit,
    onOpenDataset: () -> Unit,
    asTab: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val vm = remember(appVm, settings.learningLang, settings.meaningLang) { VocabListViewModel(appVm, settings, scope) }
    val entries by vm.entries.collectAsState()
    val lists by vm.lists.collectAsState()
    val (archivedDecks, visibleDecks) = remember(lists) { lists.partition { it.archived } }
    var expandedIds by rememberSaveable { mutableStateOf(longArrayOf()) }
    var showArchived by remember { mutableStateOf(false) }
    var showScreenActions by remember { mutableStateOf(false) }
    var showNewListDialog by remember { mutableStateOf(false) }
    var newListParent by remember { mutableStateOf<VocabList?>(null) }
    var movingDeck by remember { mutableStateOf<VocabList?>(null) }
    var pendingDeleteList by remember { mutableStateOf<VocabList?>(null) }
    var renamingList by remember { mutableStateOf<VocabList?>(null) }
    var showManualDictionary by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingAnkiFile by remember { mutableStateOf<PickedFile?>(null) }
    var importingAnki by remember { mutableStateOf(false) }
    var keepAnkiProgress by remember { mutableStateOf(true) }
    var showImportHelp by remember { mutableStateOf(false) }
    val sampleSaver = rememberWordsSampleSaver()
    val sample = wordsCsvSample(requireNotNull(settings.learningLang))
    var pendingCsv by remember { mutableStateOf<Pair<String, CsvWordFile>?>(null) }
    val ankiPicker = rememberFilePicker(listOf(FileKind.JSON, FileKind.CSV, FileKind.TEXT, FileKind.ANKI)) { picked ->
        if (picked != null) scope.launch {
            try {
                val extension = picked.displayName.substringAfterLast('.', "").lowercase()
                if (extension in FileKind.ANKI.extensions || extension in FileKind.JSON.extensions) {
                    keepAnkiProgress = true
                    pendingAnkiFile = picked
                } else {
                    val raw = withContext(Dispatchers.IO) { FileSystem.SYSTEM.read(picked.path.toPath()) { readUtf8() } }
                    val file = parseCsvWords(raw)
                    if (file.words.isEmpty() && file.malformedRows == 0)
                        snackbarHostState.showSnackbar(getString(Res.string.b_words_csv_import_empty))
                    else pendingCsv = picked.displayName.substringBeforeLast('.') to file
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { snackbarHostState.showSnackbar(getString(Res.string.b_words_csv_import_failed)) }
        }
    }

    val spec = requireNotNull(Languages.byCode(requireNotNull(settings.learningLang)))
    val suspendedDecks = remember(lists, settings.suspendedReviewLessons) {
        suspendedDeckIds(lists, settings.suspendedReviewLessons)
    }
    val activeForReview = remember(entries, lists, spec, settings.suspendedReviewLessons) {
        excludeSuspendedLessons(excludeArchivedCards(entries, lists), lists, spec, settings.suspendedReviewLessons)
    }
    val now by produceState(nowMs()) {
        while (true) {
            delay(30_000)
            value = nowMs()
        }
    }
    val counts = remember(entries, activeForReview, now) { countVocabDeckCards(entries, activeForReview, now) + countVocabScopes(entries, activeForReview, now) }

    val logs by vm.logs.collectAsState(emptyList())
    val dueCount = remember(activeForReview, logs, settings.dailyNewCards, now) {
        val remainingNew = remainingNewCards(logs, settings.dailyNewCards, VocabSrs.startOfDayMs(now))
        reviewableCount(activeForReview.map { it.reviewCard() }, now, remainingNew)
    }
    val statusCounts = remember(entries) { entries.groupingBy { it.srsState().status() }.eachCount() }

    if (showImportHelp) {
        AlertDialog(
            onDismissRequest = { showImportHelp = false },
            title = { Text(stringResource(Res.string.b_words_csv_import_help_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(Res.string.b_words_csv_import_help_body))
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        // Left-to-right even in the Persian UI: it's a file's contents.
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                sample.trim(),
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(Res.string.b_words_csv_import_help_excel),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = { sampleSaver(sample, "zabankhan_words.csv") }) {
                        Text(stringResource(Res.string.b_words_csv_import_save_sample))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showImportHelp = false
                    ankiPicker()
                }) { Text(stringResource(Res.string.b_words_csv_import_choose_file)) }
            },
            dismissButton = {
                TextButton(onClick = { showImportHelp = false }) { Text(stringResource(Res.string.b_words_action_cancel)) }
            }
        )
    }

    if (importingAnki) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(Res.string.b_words_anki_importing)) },
            text = { CircularProgressIndicator() },
            confirmButton = {},
        )
    }

    pendingCsv?.let { (fileName, file) ->
        CsvImportDialog(
            fileName = fileName,
            file = file,
            lists = lists,
            onDismiss = { pendingCsv = null },
            onImport = { target ->
                pendingCsv = null
                vm.importCsv(file, target) { r ->
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            if (r == null) getString(Res.string.b_words_csv_import_failed)
                            else getString(Res.string.b_words_anki_import_done, r.imported, r.skipped, r.decks)
                        )
                    }
                }
            }
        )
    }

    pendingAnkiFile?.let { file ->
        AlertDialog(
            onDismissRequest = { pendingAnkiFile = null },
            title = { Text(stringResource(Res.string.b_words_anki_import_title)) },
            text = {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { keepAnkiProgress = !keepAnkiProgress },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = keepAnkiProgress, onCheckedChange = { keepAnkiProgress = it })
                    Text(stringResource(Res.string.b_words_anki_import_keep_progress))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val keep = keepAnkiProgress
                    pendingAnkiFile = null
                    importingAnki = true
                    vm.importAnki(file, keep) { result ->
                        importingAnki = false
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                if (result == null) getString(Res.string.b_words_anki_import_failed)
                                else getString(Res.string.b_words_anki_import_done, result.imported, result.skipped, result.decks)
                            )
                        }
                    }
                }) { Text(stringResource(Res.string.b_words_anki_import_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingAnkiFile = null }) { Text(stringResource(Res.string.b_words_action_cancel)) }
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            EditorialTopAppBar(
                title = stringResource(Res.string.b_words_vocab_screen_title),
                back = onBack.takeUnless { asTab },
                backLabel = stringResource(Res.string.b_words_accessibility_back),
                windowInsets = TopAppBarDefaults.windowInsets,
                actions = {
                    Box {
                        EditorialIconButton(
                            onClick = { showScreenActions = true },
                            icon = Icons.Default.MoreVert,
                            contentDescription = stringResource(Res.string.more_actions),
                        )
                        EditorialActionMenu(showScreenActions, onDismissRequest = { showScreenActions = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.new_deck)) },
                                leadingIcon = { Icon(Icons.Default.Add, null) },
                                onClick = {
                                    showScreenActions = false
                                    newListParent = null
                                    showNewListDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.b_words_anki_import_action)) },
                                leadingIcon = { Icon(Icons.Default.Upload, null) },
                                onClick = { showScreenActions = false; showImportHelp = true },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.b_words_dataset_title)) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, null) },
                                onClick = { showScreenActions = false; onOpenDataset() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.b_words_manual_dictionary_action)) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.ManageSearch, null) },
                                onClick = { showScreenActions = false; showManualDictionary = true },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            EditorialCard {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(Res.string.b_words_vocab_due_now, dueCount),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        if (dueCount == 0) {
                            Text(
                                stringResource(Res.string.b_words_vocab_nothing_due),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    EditorialPrimaryButton(
                        text = stringResource(Res.string.b_words_vocab_review_start),
                        onClick = { onOpenReview(VOCAB_SCOPE_ALL) },
                        enabled = dueCount > 0,
                    )
                }
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                    if (entries.isNotEmpty()) {
                        Canvas(Modifier.size(64.dp)) {
                            var startAngle = -90f
                            for (status in VocabStatus.entries) {
                                val sweepAngle = 360f * (statusCounts[status] ?: 0) / entries.size
                                if (sweepAngle > 0f) {
                                    drawArc(status.pieColor(dark), startAngle, sweepAngle, useCenter = true)
                                }
                                startAngle += sweepAngle
                            }
                        }
                    }
                    FlowRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (status in VocabStatus.entries) {
                            Surface(
                                shape = CircleShape,
                                color = status.containerColor(dark),
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(Modifier.size(8.dp).background(status.pieColor(dark), CircleShape))
                                    Text(
                                        "${stringResource(status.labelRes())} ${statusCounts[status] ?: 0}",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            DeckTree(
                decks = visibleDecks,
                expandedIds = remember(expandedIds) { expandedIds.toSet() },
                onToggle = { expandedIds = expandedIds.toggleExpandedDeck(it) },
                onSelect = onOpenReview,
                modifier = Modifier.weight(1f, fill = false),
                suspendedIds = suspendedDecks,
                counts = counts,
                emptyContent = {
                    EditorialEmptyState(
                        icon = Icons.Default.Style,
                        title = stringResource(Res.string.vocab_deck_empty_title),
                        body = stringResource(
                            if (entries.isEmpty()) Res.string.b_words_vocab_empty_hint else Res.string.vocab_deck_empty_body,
                        ),
                    )
                },
                footer = {
                    if (archivedDecks.isNotEmpty()) {
                        item(key = "archived-decks") {
                            HorizontalDivider()
                            TextButton(
                                onClick = { showArchived = !showArchived },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(if (showArchived) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                                Text(stringResource(Res.string.deck_archived_section, archivedDecks.size))
                            }
                        }
                        if (showArchived) {
                            items(archivedDecks, key = { it.id }) { deck ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(deck.name, Modifier.weight(1f), style = contentStyle(deck.name))
                                    TextButton(onClick = { appVm.unarchiveDeck(deck) }) {
                                        Text(stringResource(Res.string.deck_unarchive))
                                    }
                                }
                            }
                        }
                    }
                },
                overflow = { deck ->
                    var menu by remember(deck.id) { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { menu = true }) {
                            Icon(Icons.Default.MoreVert, stringResource(Res.string.vocab_deck_actions))
                        }
                        EditorialActionMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.vocab_deck_add_child)) },
                                onClick = {
                                    menu = false
                                    newListParent = deck
                                    showNewListDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.b_words_vocab_rename_list)) },
                                onClick = { menu = false; renamingList = deck },
                            )
                            if (deck.datasetLesson == null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.vocab_deck_move)) },
                                    onClick = { menu = false; movingDeck = deck },
                                )
                            }
                            val (key, number) = deck.suspensionPreference()
                            val directlyPaused = number in settings.suspendedReviewLessons[key].orEmpty()
                            DropdownMenuItem(
                                text = {
                                    Text(stringResource(if (directlyPaused) Res.string.vocab_deck_resume else Res.string.vocab_deck_pause))
                                },
                                onClick = { menu = false; vm.toggleDeckSuspension(deck, !directlyPaused) },
                            )
                            if (!deck.archived) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(Res.string.deck_archive)) },
                                    onClick = { menu = false; appVm.archiveDeck(deck) },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.b_words_accessibility_delete_list, deck.name)) },
                                onClick = { menu = false; pendingDeleteList = deck },
                            )
                        }
                    }
                },
            )
        }
    }

    ManualDictionaryHost(appVm, settings, showManualDictionary, { showManualDictionary = false })
    renamingList?.let { list ->
        var name by remember(list.id) { mutableStateOf(list.name) }
        AlertDialog(onDismissRequest = { renamingList = null },
            title = { Text(stringResource(Res.string.b_words_vocab_rename_list)) },
            text = { OutlinedTextField(name, { name = it }, label = { Text(stringResource(Res.string.b_words_vocab_list_name_field)) }, singleLine = true) },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { vm.renameList(list, name); renamingList = null }) { Text(stringResource(Res.string.b_words_action_save)) } },
            dismissButton = { TextButton(onClick = { renamingList = null }) { Text(stringResource(Res.string.b_words_action_cancel)) } })
    }

    if (showNewListDialog) {
        NewVocabDeckDialog(
            parent = newListParent,
            onDismiss = { showNewListDialog = false },
            onCreate = { name ->
                val parent = newListParent
                vm.createList(name, parent?.syncId) {
                    if (parent != null && parent.id !in expandedIds) expandedIds += parent.id
                }
                showNewListDialog = false
            },
        )
    }

    pendingDeleteList?.let { list ->
        var deleteCards by remember(list.id) { mutableStateOf(false) }
        val subCount = remember(list.id, lists) { deckSubtreeIds(list.id, lists).size - 1 }
        var deleteSubDecks by remember(list.id) { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { pendingDeleteList = null },
            title = { Text(stringResource(Res.string.b_words_vocab_delete_list_title)) },
            text = {
                Column {
                    if (subCount > 0) {
                        if (!deleteSubDecks) {
                            Text(stringResource(Res.string.vocab_deck_delete_children_kept))
                            Spacer(Modifier.height(8.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = deleteSubDecks, onCheckedChange = { deleteSubDecks = it })
                            Text(stringResource(Res.string.vocab_deck_delete_subdecks, subCount))
                        }
                    }
                    Text(
                        stringResource(
                            if (deleteCards) Res.string.b_words_vocab_delete_list_with_cards_message else Res.string.b_words_vocab_delete_list_message,
                            list.name
                        )
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = deleteCards, onCheckedChange = { deleteCards = it })
                        Text(stringResource(Res.string.b_words_vocab_delete_list_cards))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteList(list, deleteCards, subCount > 0 && deleteSubDecks)
                    pendingDeleteList = null
                }) { Text(stringResource(Res.string.b_words_action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteList = null }) { Text(stringResource(Res.string.b_words_action_cancel)) }
            }
        )
    }

    movingDeck?.let { deck ->
        val subtree = remember(deck.id, lists) { deckSubtreeIds(deck.id, lists) }
        VocabDeckTreeDialog(
            decks = visibleDecks.filterNot { it.id in subtree },
            selected = lists.firstOrNull { it.syncId == deck.parentSyncId }?.id ?: VOCAB_SCOPE_ALL,
            suspended = suspendedDecks,
            onSelect = { parent ->
                vm.moveDeck(deck, parent.takeIf { it > 0 })
                movingDeck = null
            },
            onDismiss = { movingDeck = null },
            allLabel = stringResource(Res.string.vocab_deck_top_level),
            title = stringResource(Res.string.vocab_deck_move),
        )
    }
}

@Composable
internal fun NewVocabDeckDialog(parent: VocabList?, onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var newListName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(parent?.let { stringResource(Res.string.vocab_deck_new_child, it.name) }
                ?: stringResource(Res.string.new_deck))
        },
        text = {
            OutlinedTextField(
                value = newListName,
                onValueChange = { newListName = it },
                label = { Text(stringResource(Res.string.b_words_vocab_list_name_field)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = { onCreate(newListName) }, enabled = newListName.isNotBlank()) {
                Text(stringResource(Res.string.b_words_action_create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.b_words_action_cancel)) }
        },
    )
}

private enum class CsvTargetChoice { COLUMN, EXISTING, NEW }

/** Choose where spreadsheet words go: the file's deck column, an existing deck, or a new one. */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun CsvImportDialog(
    fileName: String,
    file: CsvWordFile,
    lists: List<VocabList>,
    onDismiss: () -> Unit,
    onImport: (CsvImportTarget) -> Unit
) {
    var choice by remember {
        mutableStateOf(
            when {
                file.hasDeckColumn -> CsvTargetChoice.COLUMN
                lists.isNotEmpty() -> CsvTargetChoice.EXISTING
                else -> CsvTargetChoice.NEW
            }
        )
    }
    var existing by remember { mutableStateOf(lists.firstOrNull()) }
    var newName by remember { mutableStateOf(fileName) }
    var menuOpen by remember { mutableStateOf(false) }
    val target: CsvImportTarget? = when (choice) {
        CsvTargetChoice.COLUMN -> CsvImportTarget.DeckColumn(fallbackDeck = fileName)
        CsvTargetChoice.EXISTING -> existing?.let { CsvImportTarget.Deck(it.name, it.id) }
        CsvTargetChoice.NEW -> newName.trim().takeIf { it.isNotEmpty() }?.let { CsvImportTarget.Deck(it) }
    }

    @Composable
    fun ChoiceRow(value: CsvTargetChoice, label: String) {
        Row(
            Modifier.fillMaxWidth().clickable { choice = value },
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = choice == value, onClick = { choice = value })
            Text(label)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.b_words_csv_import_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(pluralStringResource(Res.plurals.b_words_csv_import_found, file.words.size, file.words.size))
                if (file.malformedRows > 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        pluralStringResource(Res.plurals.b_words_csv_import_malformed, file.malformedRows, file.malformedRows),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("csvMalformedWarning")
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (file.hasDeckColumn) ChoiceRow(CsvTargetChoice.COLUMN, stringResource(Res.string.b_words_csv_import_target_column))
                if (lists.isNotEmpty()) {
                    ChoiceRow(CsvTargetChoice.EXISTING, stringResource(Res.string.b_words_csv_import_target_existing))
                    if (choice == CsvTargetChoice.EXISTING) {
                        ExposedDropdownMenuBox(expanded = menuOpen, onExpandedChange = { menuOpen = it }) {
                            OutlinedTextField(
                                value = existing?.name.orEmpty(),
                                shape = MaterialTheme.shapes.medium,
                                onValueChange = {},
                                readOnly = true,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = menuOpen) },
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                lists.forEach { list ->
                                    DropdownMenuItem(
                                        text = { Text(vocabDeckPath(list, lists)) },
                                        leadingIcon = { if (existing?.id == list.id) Icon(Icons.Default.Check, null) },
                                        onClick = { existing = list; menuOpen = false }
                                    )
                                }
                            }
                        }
                    }
                }
                ChoiceRow(CsvTargetChoice.NEW, stringResource(Res.string.b_words_csv_import_target_new))
                if (choice == CsvTargetChoice.NEW) {
                    OutlinedTextField(
                        value = newName,
                        shape = MaterialTheme.shapes.medium,
                        onValueChange = { newName = it },
                        singleLine = true,
                        label = { Text(stringResource(Res.string.b_words_csv_import_new_name)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(Res.string.b_words_csv_import_duplicates_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { target?.let(onImport) }, enabled = target != null) {
                Text(stringResource(Res.string.b_words_anki_import_confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.b_words_action_cancel)) } }
    )
}

internal fun VocabStatus.labelRes() = when (this) {
    VocabStatus.NEW -> Res.string.b_words_vocab_status_new
    VocabStatus.LEARNING -> Res.string.b_words_vocab_status_learning
    VocabStatus.REVIEWING -> Res.string.b_words_vocab_status_reviewing
    VocabStatus.LEARNED -> Res.string.b_words_vocab_status_learned
}
