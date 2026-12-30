package com.ziaee.zabankhan.learning

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.Icon
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.contentStyle
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import org.jetbrains.compose.resources.stringResource

/** The learner's own writing questions, in folders they name. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun CustomWritingPractice(vm: AppViewModel, practice: LearningPracticePrefs, language: String, resumeId: String?) {
    val saved by remember(practice, language) { practice.observeCustomWriting(language) }.collectAsState(null)
    val data = saved ?: return
    var openId by rememberSaveable { mutableStateOf(resumeId?.substringAfterLast(':')) }
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<WritingTopic?>(null) }
    var deleting by remember { mutableStateOf<WritingTopic?>(null) }
    fun update(change: (CustomWriting) -> CustomWriting) = vm.action { practice.updateCustomWriting(language, change) }

    val topic = data.topics.firstOrNull { it.id == openId }
    BackHandler(enabled = topic != null || folder != null) { if (topic != null) openId = null else folder = null }
    if (topic != null) key(topic.id) {
        WritingScroll {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BackTo(folder ?: stringResource(Res.string.custom_writing_tab), Modifier.weight(1f)) { openId = null }
                EditMenu(stringResource(Res.string.edit), { editing = topic }, stringResource(Res.string.delete), { deleting = topic })
            }
            CustomWritingTask(topic, vm, practice, customWritingPracticeId(language, topic.id))
        }
    } else CustomWritingList(
        data, practice, language, folder, selectFolder = { folder = it },
        newTopic = { editing = WritingTopic("", "", "", folder.orEmpty()) }, open = { openId = it.id }, update = ::update,
    )

    editing?.let { draft ->
        WritingTopicDialog(draft, data.folders, dismiss = { editing = null }) { changed ->
            val stored = if (changed.id.isEmpty()) changed.copy(id = newWritingTopicId()) else changed
            update { it.withTopic(stored) }
            // The list follows the question into its folder, so a saved question is always on screen.
            folder = stored.folder.ifEmpty { null }
            editing = null
        }
    }
    deleting?.let { target ->
        ConfirmDelete(stringResource(Res.string.custom_writing_delete_title), stringResource(Res.string.custom_writing_delete_text), { deleting = null }) {
            vm.action { practice.deleteCustomTopic(language, target.id) }
            openId = null
        }
    }
}

@Composable
private fun CustomWritingList(
    data: CustomWriting, practice: LearningPracticePrefs, language: String,
    folder: String?, selectFolder: (String?) -> Unit,
    newTopic: () -> Unit, open: (WritingTopic) -> Unit, update: ((CustomWriting) -> CustomWriting) -> Unit,
) {
    val selected = folder?.takeIf { it in data.folders }
    // The name being edited; empty for a new folder.
    var naming by remember { mutableStateOf<String?>(null) }
    var deletingFolder by remember { mutableStateOf<String?>(null) }
    if (data == CustomWriting()) EmptyWriting(newTopic) { naming = "" }
    else WritingScroll {
        // Folders are rows to open, one below the other, so many of them stay as tidy as a few.
        val shown = data.topics.filter { it.folder == selected.orEmpty() }
        if (selected != null) BackTo(stringResource(Res.string.custom_writing_tab)) { selectFolder(null) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(selected ?: stringResource(Res.string.custom_writing_tab), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(stringResource(Res.string.custom_writing_count, formatReaderNumber(if (selected == null) data.topics.size else shown.size)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selected != null) EditMenu(stringResource(Res.string.library_rename_folder), { naming = selected },
                stringResource(Res.string.custom_writing_delete_folder), { deletingFolder = selected })
            else IconButton(onClick = { naming = "" }) { Icon(Icons.Default.CreateNewFolder, stringResource(Res.string.new_folder)) }
            NewTopicButton(newTopic)
        }
        if (selected == null && data.folders.isNotEmpty()) EditorialCard {
            data.folders.sortedBy(String::writingSearchKey).forEachIndexed { index, name ->
                if (index > 0) RowDivider()
                WritingFolderRow(name, data.topics.count { it.folder == name }) { selectFolder(name) }
            }
        }
        if (shown.isNotEmpty()) {
            if (selected == null && data.folders.isNotEmpty()) Text(stringResource(Res.string.library_no_folder), Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            EditorialCard {
                shown.forEachIndexed { index, topic -> key(topic.id) {
                    if (index > 0) RowDivider()
                    val state by remember(topic.id) { practice.observe(customWritingPracticeId(language, topic.id)) }.collectAsState(LearningPracticeState())
                    WritingTopicRow(topic, state) { open(topic) }
                } }
            }
        } else if (selected != null) Text(stringResource(Res.string.custom_writing_empty), Modifier.fillMaxWidth().padding(vertical = 32.dp),
            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    naming?.let { old ->
        FolderNameDialog(old, { naming = null }) { name ->
            update { if (old.isEmpty()) it.withFolder(name) else it.renameFolder(old, name) }
            selectFolder(name)
            naming = null
        }
    }
    deletingFolder?.let { name ->
        ConfirmDelete(stringResource(Res.string.custom_writing_delete_folder), stringResource(Res.string.custom_writing_delete_folder_text, name), { deletingFolder = null }) {
            update { it.withoutFolder(name) }
            selectFolder(null)
        }
    }
}

@Composable
private fun BackTo(place: String, modifier: Modifier = Modifier, back: () -> Unit) = Box(modifier) {
    TextButton(back, contentPadding = PaddingValues(horizontal = 8.dp)) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(18.dp))
        Text(place, Modifier.padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RowDivider() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))

@Composable
private fun WritingFolderRow(name: String, count: Int, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Folder, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.tertiary)
        Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
        Text(formatReaderNumber(count), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun NewTopicButton(onClick: () -> Unit) = FilledTonalButton(onClick, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
    Icon(Icons.Default.Add, null, Modifier.size(18.dp))
    Text(stringResource(Res.string.custom_writing_new), Modifier.padding(start = 8.dp))
}

@Composable
private fun EmptyWriting(newTopic: () -> Unit, newFolder: () -> Unit) = Column(
    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 48.dp),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
        Icon(Icons.Default.EditNote, null, Modifier.padding(16.dp).size(32.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
    }
    Text(stringResource(Res.string.custom_writing_intro), Modifier.widthIn(max = 360.dp), textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    NewTopicButton(newTopic)
    TextButton(newFolder) { Text(stringResource(Res.string.new_folder)) }
}

@Composable
private fun WritingTopicRow(topic: WritingTopic, state: LearningPracticeState, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val (icon, tint) = when {
            state.completed -> Icons.Default.CheckCircle to MaterialTheme.colorScheme.primary
            state.draft.isNotBlank() -> Icons.Default.Edit to MaterialTheme.colorScheme.tertiary
            else -> Icons.Default.RadioButtonUnchecked to MaterialTheme.colorScheme.outline
        }
        val status = when {
            state.completed -> Res.string.learn_daily_done
            state.draft.isNotBlank() -> Res.string.learn_daily_draft_saved
            else -> Res.string.learn_daily_not_started
        }
        Icon(icon, stringResource(status), Modifier.size(20.dp), tint = tint)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(topic.label, Modifier.fillMaxWidth(), maxLines = if (topic.title.isBlank()) 2 else 1, overflow = TextOverflow.Ellipsis,
                style = contentStyle(topic.label).merge(MaterialTheme.typography.bodyLarge))
            if (topic.title.isNotBlank()) Text(topic.question, Modifier.fillMaxWidth(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = contentStyle(topic.question).merge(MaterialTheme.typography.bodySmall), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun EditMenu(editLabel: String, edit: () -> Unit, deleteLabel: String, delete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Default.MoreVert, stringResource(Res.string.custom_writing_options)) }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text(editLabel) }, { open = false; edit() }, leadingIcon = { Icon(Icons.Default.Edit, null) })
            DropdownMenuItem({ Text(deleteLabel, color = MaterialTheme.colorScheme.error) }, { open = false; delete() },
                leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) })
        }
    }
}

@Composable
private fun FolderNameDialog(old: String, dismiss: () -> Unit, save: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(old) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(if (old.isEmpty()) Res.string.new_folder else Res.string.library_rename_folder)) },
        text = {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth().focusRequester(focus), shape = MaterialTheme.shapes.medium, label = { Text(stringResource(Res.string.custom_writing_folder_name)) },
                singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.merge(contentStyle(name)))
        },
        confirmButton = { TextButton(onClick = { save(name.trim()) }, enabled = name.isNotBlank()) { Text(stringResource(Res.string.save)) } },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

@Composable
private fun WritingTopicDialog(topic: WritingTopic, folders: List<String>, dismiss: () -> Unit, save: (WritingTopic) -> Unit) {
    var title by rememberSaveable { mutableStateOf(topic.title) }
    var question by rememberSaveable { mutableStateOf(topic.question) }
    var folder by rememberSaveable { mutableStateOf(topic.folder) }
    AlertDialog(
        // A tap outside must not throw away a question that was typed.
        onDismissRequest = { if (title == topic.title && question == topic.question && folder == topic.folder) dismiss() },
        title = { Text(stringResource(if (topic.id.isEmpty()) Res.string.custom_writing_new else Res.string.custom_writing_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(question, { question = it }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, label = { Text(stringResource(Res.string.custom_writing_question)) },
                    minLines = 3, maxLines = 8, textStyle = MaterialTheme.typography.bodyLarge.merge(contentStyle(question)))
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, label = { Text(stringResource(Res.string.custom_writing_title)) },
                    singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.merge(contentStyle(title)))
                if (folders.isNotEmpty()) FolderField(folder, folders) { folder = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { save(topic.copy(title = title, question = question, folder = folder)) }, enabled = question.isNotBlank()) {
                Text(stringResource(Res.string.save))
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolderField(folder: String, folders: List<String>, select: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val none = stringResource(Res.string.library_no_folder)
    ExposedDropdownMenuBox(open, { open = it }) {
        OutlinedTextField(folder.ifEmpty { none }, {}, Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable), readOnly = true,
            singleLine = true, shape = MaterialTheme.shapes.medium, label = { Text(stringResource(Res.string.folder)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) })
        ExposedDropdownMenu(open, { open = false }) {
            (listOf("") + folders.sortedBy(String::writingSearchKey)).forEach { name ->
                DropdownMenuItem({ Text(name.ifEmpty { none }) }, { select(name); open = false })
            }
        }
    }
}

@Composable
private fun ConfirmDelete(title: String, text: String, dismiss: () -> Unit, delete: () -> Unit) = AlertDialog(
    onDismissRequest = dismiss,
    title = { Text(title) },
    text = { Text(text) },
    confirmButton = { TextButton(onClick = { delete(); dismiss() }) { Text(stringResource(Res.string.delete), color = MaterialTheme.colorScheme.error) } },
    dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(Res.string.cancel)) } },
)
