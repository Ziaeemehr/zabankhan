package com.ziaee.zabankhan.learning

import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.ziaee.zabankhan.app.LocalAppContainer
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.lang.Languages
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.backhandler.BackHandler
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.action_clear
import com.ziaee.zabankhan.resources.learn_retell_detail
import com.ziaee.zabankhan.resources.learn_retell_edit_hint
import com.ziaee.zabankhan.resources.learn_retell_dialogue
import com.ziaee.zabankhan.resources.learn_retell_guide
import com.ziaee.zabankhan.resources.learn_retell_guide_hide
import com.ziaee.zabankhan.resources.learn_retell_guide_show
import com.ziaee.zabankhan.resources.learn_retell_main_idea
import com.ziaee.zabankhan.resources.learn_retell_reading
import com.ziaee.zabankhan.resources.learn_retell_rephrase
import com.ziaee.zabankhan.resources.learn_retell_title
import com.ziaee.zabankhan.resources.learn_retell_your_answer
import com.ziaee.zabankhan.resources.learn_retell_write_edit
import com.ziaee.zabankhan.resources.learn_retell_done
import com.ziaee.zabankhan.ui.contentStyle
import org.jetbrains.compose.resources.stringResource
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

/** The learner's text for [lesson], kept in the app settings and so in their backup too. */
@Composable
private fun rememberSavedRetelling(lesson: DialoguePreviewLesson): MutableState<String> {
    val store = LocalAppContainer.current.settings.learningPractice
    val id = "retell:${lesson.targetLanguage}:${lesson.id}"
    val text = remember(id) { mutableStateOf("") }
    LaunchedEffect(id) {
        val saved = store.observe(id).first().draft
        if (text.value.isEmpty()) text.value = saved
        // The last change must still reach the disk when the page closes right after it.
        snapshotFlow { text.value }.dropWhile { it == saved }.collect { withContext(NonCancellable) { store.updateDraft(id, it) } }
    }
    return text
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
internal fun RetellScreen(lesson: DialoguePreviewLesson, meaningLocale: String, back: () -> Unit, settings: AppSettings?) {
    var answer by rememberSavedRetelling(lesson)
    var editing by remember { mutableStateOf(false) }
    var speaking by remember { mutableStateOf(false) } // the editor would close the recording
    var guide by remember { mutableStateOf(false) }
    val colors = interactiveLessonColors()
    fun leaveEditor() { editing = false }
    BackHandler(enabled = editing) { leaveEditor() }
    val target = Languages.byCode(lesson.targetLanguage)
    val body: @Composable () -> Unit = {
        Column(Modifier.fillMaxSize().background(colors.page)) {
            LessonSubpageTopBar(stringResource(Res.string.learn_retell_title), back, colors)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(if (lesson.study?.readingText == null) Res.string.learn_retell_dialogue else Res.string.learn_retell_reading), color = colors.ink, style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(colors.card).clickable { guide = !guide }.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(stringResource(if (guide) Res.string.learn_retell_guide_hide else Res.string.learn_retell_guide_show), color = colors.ink)
                    Icon(if (guide) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = colors.muted)
                }
                if (guide) Card(colors = CardDefaults.cardColors(containerColor = colors.card)) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(Res.string.learn_retell_main_idea, Res.string.learn_retell_detail, Res.string.learn_retell_rephrase).forEach { Text("•  ${stringResource(it)}", color = colors.secondary) }
                    Text(stringResource(Res.string.learn_retell_guide), color = colors.secondary, style = MaterialTheme.typography.bodySmall)
                } }
                Card(colors = CardDefaults.cardColors(containerColor = colors.card), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (answer.isBlank()) stringResource(Res.string.learn_retell_your_answer) else answer, style = MaterialTheme.typography.bodyLarge.merge(contentStyle(answer)), color = if (answer.isBlank()) colors.muted else colors.ink, modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(enabled = !speaking) { editing = true }.padding(vertical = 12.dp))
                        if (answer.isNotBlank()) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(Res.string.learn_retell_edit_hint), Modifier.weight(1f), color = colors.secondary, style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = { answer = "" }, enabled = !speaking) { Text(stringResource(Res.string.action_clear)) }
                        }
                        if (target != null) RetellVoiceButton(target, onBusy = { speaking = it }) { answer = appendRetelling(answer, it) }
                    }
                }
                if (settings != null && target != null) RetellFeedback(lesson, target, meaningLocale, answer, settings)
            }
        }
    }
    if (editing) {
        Column(Modifier.fillMaxSize().background(colors.page).imePadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LessonSubpageTopBar(stringResource(Res.string.learn_retell_write_edit), ::leaveEditor, colors)
            OutlinedTextField(answer, { answer = it }, Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), textStyle = MaterialTheme.typography.bodyLarge.merge(contentStyle(answer)), label = { Text(stringResource(Res.string.learn_retell_your_answer)) })
            Button(onClick = ::leaveEditor, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { Text(stringResource(Res.string.learn_retell_done)) }
        }
    } else body()
}

@Composable
internal fun LessonSubpageTopBar(title: String, back: () -> Unit, colors: InteractiveLessonColors) {
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back, modifier = Modifier.size(44.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null, tint = colors.ink) }
            Text(title, color = colors.ink, style = MaterialTheme.typography.titleLarge)
        }
        androidx.compose.material3.HorizontalDivider(color = colors.border.copy(alpha = 0.75f), thickness = 1.dp)
    }
}
