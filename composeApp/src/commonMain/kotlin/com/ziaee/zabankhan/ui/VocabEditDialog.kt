package com.ziaee.zabankhan.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.Alignment
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.data.VocabEntry
import com.ziaee.zabankhan.files.FileKind
import com.ziaee.zabankhan.files.rememberFilePicker
import kotlinx.coroutines.launch

@Composable
internal fun VocabEditDialog(entry: VocabEntry, onDismiss: () -> Unit, onSave: (VocabEntry) -> Unit) {
    var word by remember(entry.id) { mutableStateOf(entry.word) }
    var meaning by remember(entry.id) { mutableStateOf(entry.meaning.orEmpty()) }
    var sentence by remember(entry.id) { mutableStateOf(entry.sentence) }
    var image by remember(entry.id) { mutableStateOf(entry.imageBase64) }
    var selectingImage by remember(entry.id) { mutableStateOf(false) }
    var imageError by remember(entry.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val pickImage = rememberFilePicker(listOf(FileKind.CARD_IMAGE)) { picked ->
        scope.launch {
            try {
                if (picked != null) {
                    val imported = importFlashcardImage(picked.path)
                    imageError = imported == null
                    if (imported != null) image = imported
                }
            } finally {
                selectingImage = false
            }
        }
    }
    val dismiss = { if (!selectingImage) onDismiss() }
    AlertDialog(
        onDismissRequest = dismiss,
        modifier = Modifier.padding(horizontal = 12.dp).widthIn(max = 560.dp).fillMaxWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(stringResource(Res.string.b_words_vocab_edit_title)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                FlashcardImage(image)
                Row {
                    TextButton(
                        enabled = !selectingImage,
                        onClick = {
                            selectingImage = true
                            imageError = false
                            pickImage()
                        },
                    ) {
                        Text(stringResource(if (image == null) Res.string.flashcard_image_add else Res.string.flashcard_image_replace))
                    }
                    if (image != null) {
                        TextButton(enabled = !selectingImage, onClick = { image = null; imageError = false }) {
                            Text(stringResource(Res.string.flashcard_image_remove))
                        }
                    }
                }
                if (imageError) {
                    Text(stringResource(Res.string.flashcard_image_error), color = MaterialTheme.colorScheme.error)
                }
                VocabEditorField(word, { word = it }, stringResource(Res.string.b_words_vocab_edit_word), singleLine = true)
                VocabEditorField(meaning, { meaning = it }, stringResource(Res.string.b_words_vocab_edit_meaning))
                VocabEditorField(sentence, { sentence = it }, stringResource(Res.string.b_words_vocab_edit_sentence))
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(entry.copy(
                        word = word.trim(), meaning = meaning.trim().ifBlank { null },
                        sentence = sentence.trim(), imageBase64 = image,
                    ))
                },
                enabled = word.isNotBlank() && !selectingImage
            ) { Text(stringResource(Res.string.b_words_action_save)) }
        },
        dismissButton = { TextButton(onClick = dismiss, enabled = !selectingImage) { Text(stringResource(Res.string.b_words_action_cancel)) } }
    )
}


@Composable
private fun VocabEditorField(value: String, onChange: (String) -> Unit, label: String, singleLine: Boolean = false) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = singleLine,
        shape = MaterialTheme.shapes.medium,
        textStyle = MaterialTheme.typography.bodyLarge.merge(contentStyle(value)),
    )
}
