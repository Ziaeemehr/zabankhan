package com.ziaee.zabankhan.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.data.*
import com.ziaee.zabankhan.datapack.LanguageDataPacks
import com.ziaee.zabankhan.lang.*
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.srs.*
import com.ziaee.zabankhan.ui.reader.*
import kotlinx.coroutines.*
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.pluralStringResource
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun BrowseCardsScreen(
    appVm: AppViewModel,
    settings: AppSettings,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val vm = remember(appVm, settings.learningLang, settings.meaningLang) { VocabListViewModel(appVm, settings, scope) }
    val entries by vm.entries.collectAsState()
    val lists by vm.lists.collectAsState()
    var query by remember { mutableStateOf("") }
    var meaningsVisible by remember { mutableStateOf(true) }
    var previewEntryId by remember { mutableStateOf<Long?>(null) }
    var dictionaryEntry by remember { mutableStateOf<VocabEntry?>(null) }
    var dictionaryTappedWord by remember { mutableStateOf<String?>(null) }
    var editingText by remember { mutableStateOf<VocabEntry?>(null) }
    var scopeMenuExpanded by remember { mutableStateOf(false) }
    val expandedDecks = rememberSaveable { mutableStateOf(longArrayOf()) }
    var selectedScope by rememberSaveable { mutableStateOf(VOCAB_SCOPE_ALL) }
    var selectedLessonNumbers by rememberSaveable { mutableStateOf(intArrayOf()) }
    var showLessons by remember { mutableStateOf(false) }
    var showLessonSuspensions by remember { mutableStateOf(false) }
    fun selectScope(scope: Long) {
        if (scope != selectedScope) selectedLessonNumbers = intArrayOf()
        selectedScope = scope
        scopeMenuExpanded = false
    }
    var showNewListDialog by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var showMoveToListDialog by remember { mutableStateOf(false) }
    var pendingBulkDelete by remember { mutableStateOf(false) }

    val scoped = remember(entries, selectedScope, lists) {
        when (selectedScope) {
            VOCAB_SCOPE_ALL -> entries
            VOCAB_SCOPE_UNFILED -> entries.filter { it.listId == null }
            else -> {
                val deckIds = deckSubtreeIds(selectedScope, lists)
                entries.filter { it.listId?.let(deckIds::contains) == true }
            }
        }
    }
    val spec = requireNotNull(Languages.byCode(requireNotNull(settings.learningLang)))
    val selectedDeck = lists.firstOrNull { it.id == selectedScope }
    val suspendedInDeck = selectedDeck?.let { settings.suspendedReviewLessons[it.syncId] }.orEmpty().filter { it > 0 }.toSet()
    val structuredDeck = selectedDeck?.let { deck ->
        deck.datasetLesson != null || lists.any { it.parentSyncId == deck.syncId && it.datasetLesson != null }
    } == true
    val lessonsByCard = remember(scoped, spec, structuredDeck, selectedDeck?.id) {
        scoped.asSequence().filter { !structuredDeck || it.listId == selectedDeck?.id }
            .associate { it.id to vocabularyLessonNumbers(it, spec) }
    }
    val availableLessons = remember(lessonsByCard) { lessonsByCard.values.flatten().distinct().sorted() }
    val showLegacyLessons = selectedDeck != null && selectedDeck.datasetLesson == null &&
        (!structuredDeck || availableLessons.isNotEmpty())
    val suspendedDecks = remember(lists, settings.suspendedReviewLessons) {
        suspendedDeckIds(lists, settings.suspendedReviewLessons)
    }
    val selectedLessons = remember(selectedLessonNumbers) { selectedLessonNumbers.toSet() }
    val lessonScoped = remember(scoped, lessonsByCard, selectedLessons, showLegacyLessons) {
        if (!showLegacyLessons || selectedLessons.isEmpty()) scoped
        else scoped.filter { card -> lessonsByCard[card.id].orEmpty().any { it in selectedLessons } }
    }
    val filtered = remember(lessonScoped, query, spec) {
        filterVocabulary(lessonScoped, VOCAB_SCOPE_ALL, query, status = null, language = spec)
    }
    if (showLessons && showLegacyLessons) {
        VocabLessonFilterDialog(availableLessons, selectedLessons, onDismiss = { showLessons = false }) {
            selectedLessonNumbers = it.sorted().toIntArray()
            showLessons = false
        }
    }
    if (showLessonSuspensions && showLegacyLessons && selectedDeck != null) {
        VocabLessonSuspensionDialog(
            lessons = (availableLessons + suspendedInDeck).distinct().sorted(),
            suspended = suspendedInDeck,
            onDismiss = { showLessonSuspensions = false },
            onSave = { draft ->
                appVm.container.settings.setSuspendedReviewLessons(
                    selectedDeck.syncId, draft - suspendedInDeck, suspendedInDeck - draft,
                )
                showLessonSuspensions = false
            },
        )
    }
    val lemmaWords by produceState<Set<String>>(emptySet(), settings.learningLang) {
        value = settings.learningLang?.let { LanguageDataPacks.load(it) }?.lemmas?.wordForms.orEmpty()
    }
    val completions by produceState<List<String>>(emptyList(), entries, query, spec, lemmaWords) {
        value = if (query.trim().length < 2) emptyList()
        else withContext(Dispatchers.Default) { vocabularyCompletions(entries, query, spec, lemmaWords) }
    }
    val counts = remember(entries, lists, spec, settings.suspendedReviewLessons) {
        val reviewable = excludeSuspendedLessons(entries, lists, spec, settings.suspendedReviewLessons)
        countVocabDeckCards(entries, reviewable, nowMs())
    }
    val visibleIds = remember(filtered) { filtered.mapTo(mutableSetOf()) { it.id } }
    val isSelecting = selectedIds.isNotEmpty()

    LaunchedEffect(visibleIds) {
        selectedIds = selectedIds.intersect(visibleIds)
    }
    LaunchedEffect(selectedIds) {
        if (selectedIds.isEmpty()) {
            showMoveToListDialog = false
            pendingBulkDelete = false
            showNewListDialog = false
        }
    }
    BackHandler(enabled = isSelecting) { selectedIds = emptySet() }

    Scaffold(
        topBar = {
            if (isSelecting) {
                TopAppBar(
                    title = {
                        Text(pluralStringResource(Res.plurals.b_words_vocab_selection_count, selectedIds.size, selectedIds.size))
                    },
                    navigationIcon = {
                        IconButton(onClick = { selectedIds = emptySet() }) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(Res.string.b_words_vocab_selection_close))
                        }
                    },
                    actions = {
                        IconButton(onClick = { selectedIds = visibleIds }) {
                            Icon(Icons.Default.SelectAll, contentDescription = stringResource(Res.string.b_words_vocab_select_all))
                        }
                        IconButton(onClick = { showMoveToListDialog = true }) {
                            Icon(Icons.Default.Folder, contentDescription = stringResource(Res.string.b_words_vocab_bulk_move))
                        }
                        IconButton(onClick = { pendingBulkDelete = true }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(Res.string.b_words_vocab_bulk_delete))
                        }
                    }
                )
            } else {
                TopAppBar(
                    title = { Text(stringResource(Res.string.vocab_browse_cards)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.b_words_accessibility_back))
                        }
                    },
                    actions = {
                        IconButton(onClick = { meaningsVisible = !meaningsVisible }) {
                            Icon(
                                if (meaningsVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = stringResource(Res.string.b_words_accessibility_hide_meaning)
                            )
                        }
                    }
                )
            }
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                val scopeName = when (selectedScope) {
                    VOCAB_SCOPE_ALL -> stringResource(Res.string.b_words_vocab_list_all)
                    VOCAB_SCOPE_UNFILED -> stringResource(Res.string.b_words_vocab_list_uncategorized)
                    else -> selectedDeck?.let { vocabDeckPath(it, lists) }
                        ?: stringResource(Res.string.b_words_vocab_list_all)
                }
                OutlinedButton(
                    onClick = { scopeMenuExpanded = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        scopeName,
                        modifier = Modifier.weight(1f),
                        style = contentStyle(scopeName),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                }
                if (scopeMenuExpanded) {
                    VocabDeckTreeDialog(
                        decks = lists,
                        selected = selectedScope,
                        suspended = suspendedDecks,
                        expandedState = expandedDecks,
                        counts = counts,
                        onSelect = ::selectScope,
                        onDismiss = { scopeMenuExpanded = false },
                        onUnfiled = { selectScope(VOCAB_SCOPE_UNFILED) },
                    )
                }
            }

            LazyColumn(modifier = Modifier.fillMaxSize()) {
                if (showLegacyLessons && (availableLessons.isNotEmpty() || selectedLessons.isNotEmpty())) item {
                    OutlinedButton(
                        onClick = { showLessons = true },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        Text(
                            if (selectedLessons.isEmpty()) stringResource(Res.string.vocab_lessons_all)
                            else stringResource(Res.string.vocab_lessons_selected, selectedLessonNumbers.joinToString(", ")),
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                    }
                }
                if (showLegacyLessons && (availableLessons.isNotEmpty() || suspendedInDeck.isNotEmpty())) item {
                    TextButton(
                        onClick = { showLessonSuspensions = true },
                        modifier = Modifier.padding(horizontal = 12.dp),
                    ) {
                        Text(
                            if (suspendedInDeck.isEmpty()) stringResource(Res.string.vocab_lesson_suspend)
                            else stringResource(Res.string.vocab_lesson_suspend_count, suspendedInDeck.size)
                        )
                    }
                }
                item {
                    WordAutocompleteField(
                        value = query,
                        onValueChange = { query = it },
                        suggestions = completions,
                        label = stringResource(Res.string.b_words_vocab_search_hint),
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                    )
                }

                if (filtered.isEmpty()) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text(
                                if (entries.isEmpty())
                                    stringResource(Res.string.b_words_vocab_empty_hint)
                                else stringResource(Res.string.b_words_vocab_search_no_results)
                            )
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { entry ->
                        VocabRow(
                            entry = entry,
                            showMeaning = meaningsVisible,
                            selected = entry.id in selectedIds,
                            selectionMode = isSelecting,
                            onClick = {
                                if (isSelecting) selectedIds = selectedIds.toggle(entry.id)
                                else {
                                    previewEntryId = entry.id
                                }
                            },
                            onLongClick = { selectedIds = selectedIds + entry.id },
                            onEdit = { editingText = entry },
                            onToggleLearned = { vm.setLearned(entry, !entry.learned) },
                            onDelete = { vm.delete(entry) }
                        )
                    }
                }
            }
        }
    }

    editingText?.let { entry ->
        VocabEditDialog(entry, onDismiss = { editingText = null }) { updated ->
            vm.edit(updated)
            editingText = null
        }
    }

    val previewEntry = previewEntryId?.let { id -> entries.firstOrNull { it.id == id } }
    previewEntry?.let { entry ->
        Dialog(
            onDismissRequest = { previewEntryId = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                modifier = Modifier.padding(horizontal = 12.dp).widthIn(max = 560.dp).fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                tonalElevation = 6.dp
            ) {
                Column(
                    Modifier.padding(12.dp).verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    VocabPreviewFlashcard(entry, appVm, settings) { word ->
                        dictionaryTappedWord = word
                        dictionaryEntry = entry
                        previewEntryId = null
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { dictionaryEntry = entry; previewEntryId = null }) {
                            Text(stringResource(Res.string.b_words_vocab_open_dictionary))
                        }
                        TextButton(onClick = { editingText = entry; previewEntryId = null }) {
                            Text(stringResource(Res.string.b_words_action_edit))
                        }
                        TextButton(onClick = { previewEntryId = null }) { Text(stringResource(Res.string.b_words_action_close)) }
                    }
                }
            }
        }
    }
    dictionaryEntry?.let { entry ->
        DictionarySheet(appVm, settings,
            TextDocument(id = entry.textId ?: 0L, lang = entry.lang, title = entry.word, body = entry.sentence),
            ReaderSelection(dictionaryTappedWord ?: entry.word, entry.sentence, 0..0, false),
            entries, emptyList(), { dictionaryEntry = null; dictionaryTappedWord = null })
    }

    if (showNewListDialog) {
        NewVocabDeckDialog(
            parent = null,
            onDismiss = { showNewListDialog = false },
            onCreate = { name ->
                val ids = selectedIds.toList()
                vm.createList(name) { newId ->
                    vm.moveToList(ids, newId)
                    selectedIds = emptySet()
                }
                showNewListDialog = false
            },
        )
    }

    if (showMoveToListDialog) {
        VocabDeckTreeDialog(
            decks = lists,
            selected = VOCAB_SCOPE_UNFILED,
            suspended = suspendedDecks,
            onSelect = { destination ->
                vm.moveToList(selectedIds.toList(), destination)
                selectedIds = emptySet()
                showMoveToListDialog = false
            },
            onDismiss = { showMoveToListDialog = false },
            onUnfiled = {
                vm.moveToList(selectedIds.toList(), null)
                selectedIds = emptySet()
                showMoveToListDialog = false
            },
            onNew = {
                showMoveToListDialog = false
                showNewListDialog = true
            },
            showAll = false,
        )
    }

    if (pendingBulkDelete && selectedIds.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { pendingBulkDelete = false },
            title = {
                Text(pluralStringResource(Res.plurals.b_words_vocab_bulk_delete_title, selectedIds.size, selectedIds.size))
            },
            text = { Text(stringResource(Res.string.b_words_vocab_bulk_delete_message)) },
            confirmButton = {
                TextButton(onClick = {
                    vm.delete(selectedIds.toList())
                    selectedIds = emptySet()
                    pendingBulkDelete = false
                }) { Text(stringResource(Res.string.b_words_action_delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingBulkDelete = false }) {
                    Text(stringResource(Res.string.b_words_action_cancel))
                }
            },
        )
    }
}

@Composable
private fun VocabLessonFilterDialog(
    availableLessons: List<Int>,
    selectedLessons: Set<Int>,
    onDismiss: () -> Unit,
    onApply: (Set<Int>) -> Unit,
) {
    var draft by remember(selectedLessons) { mutableStateOf(selectedLessons) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.vocab_lessons_title)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                item {
                    val all = draft.isEmpty()
                    Row(
                        Modifier.fillMaxWidth().clickable { draft = emptySet() }.heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = all, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(Res.string.vocab_lessons_all))
                    }
                }
                items(availableLessons, key = { it }) { lesson ->
                    val checked = lesson in draft
                    VocabLessonCheckbox(lesson, checked) {
                        draft = if (checked) draft - lesson else draft + lesson
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(draft) }) { Text(stringResource(Res.string.vocab_lessons_apply)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.b_words_action_cancel)) }
        },
    )
}

@Composable
private fun VocabLessonSuspensionDialog(
    lessons: List<Int>,
    suspended: Set<Int>,
    onDismiss: () -> Unit,
    onSave: suspend (Set<Int>) -> Unit,
) {
    var draft by remember(suspended) { mutableStateOf(suspended) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(Res.string.vocab_lesson_suspend)) },
        text = {
            Column {
                Text(stringResource(Res.string.vocab_lesson_suspend_help))
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 320.dp).weight(1f, fill = false)) {
                    items(lessons, key = { it }) { lesson ->
                        val checked = lesson in draft
                        VocabLessonCheckbox(lesson, checked, enabled = !saving) {
                            draft = if (checked) draft - lesson else draft + lesson
                        }
                    }
                }
                if (failed) {
                    Text(stringResource(Res.string.vocab_lesson_suspend_failed), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving && draft != suspended,
                onClick = {
                    saving = true
                    failed = false
                    scope.launch {
                        try {
                            onSave(draft)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            failed = true
                        } finally {
                            saving = false
                        }
                    }
                },
            ) { Text(stringResource(Res.string.b_words_action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(Res.string.b_words_action_cancel)) }
        },
    )
}

@Composable
private fun VocabLessonCheckbox(lesson: Int, checked: Boolean, enabled: Boolean = true, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Checkbox) { onToggle() }
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Spacer(Modifier.width(12.dp))
        Text(stringResource(Res.string.vocab_lesson_number, lesson))
    }
}

private fun Set<Long>.toggle(id: Long): Set<Long> = if (id in this) this - id else this + id

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VocabRow(
    entry: VocabEntry,
    showMeaning: Boolean,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onEdit: () -> Unit,
    onToggleLearned: () -> Unit,
    onDelete: () -> Unit
) {
    val status = entry.srsState().status()
    val statusColor = status.color()
    val surface = MaterialTheme.colorScheme.surface
    // Very light status tint over the theme surface, so text always keeps the
    // theme's own on-surface contrast (whatever the app/system theme is).
    val cardColor = if (selected) MaterialTheme.colorScheme.primaryContainer
    else statusColor.copy(alpha = 0.08f).compositeOver(surface)
    val shape = RoundedCornerShape(16.dp)
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = cardColor, contentColor = MaterialTheme.colorScheme.onSurface),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.28f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)
                .desktopSecondaryClick(onLongClick)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onClick() },
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
            Box(
                Modifier.padding(vertical = 12.dp, horizontal = 10.dp).width(4.dp).fillMaxHeight()
                    .background(statusColor, RoundedCornerShape(2.dp))
            )
            Column(modifier = Modifier.weight(1f).padding(vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        entry.word,
                        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.width(8.dp))
                    Row(
                        modifier = Modifier
                            .background(statusColor.copy(alpha = 0.16f), RoundedCornerShape(50))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(Modifier.size(6.dp).background(statusColor, RoundedCornerShape(50)))
                        Text(
                            stringResource(status.labelRes()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    entry.sentence,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val displayMeaning = entry.meaning
                if (showMeaning && displayMeaning != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(displayMeaning, style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(modifier = Modifier.width(92.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        repeat(5) { index ->
                            Surface(
                                modifier = Modifier.weight(1f).height(5.dp),
                                shape = RoundedCornerShape(50),
                                color = if (index < entry.leitnerBox) leitnerBoxColor(index + 1)
                                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                            ) {}
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        nextReviewText(entry),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (!selectionMode) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(onClick = onToggleLearned) {
                    Icon(
                        if (entry.learned) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        contentDescription = stringResource(
                            if (entry.learned) Res.string.b_words_vocab_mark_learning else Res.string.b_words_vocab_mark_known
                        ),
                        tint = if (entry.learned) statusColor else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        Icons.Default.Edit,
                        contentDescription = stringResource(Res.string.b_words_action_edit),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = stringResource(Res.string.b_words_accessibility_delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun nextReviewText(entry: VocabEntry): String = when (
    val bucket = wordsDueBucket(entry.nextReviewAtMs, nowMs(), entry.srsState().status() == VocabStatus.LEARNED)
) {
    WordsDueBucket.Learned -> stringResource(Res.string.b_words_vocab_next_review_learned)
    WordsDueBucket.Today -> stringResource(Res.string.b_words_vocab_next_review_today)
    is WordsDueBucket.InDays -> if (bucket.days == 1L) {
        stringResource(Res.string.b_words_vocab_next_review_tomorrow)
    } else {
        stringResource(Res.string.b_words_vocab_next_review_in_days, bucket.days)
    }
}
