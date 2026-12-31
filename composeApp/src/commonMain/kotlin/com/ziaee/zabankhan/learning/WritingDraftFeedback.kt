package com.ziaee.zabankhan.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.assistant.AssistantFeedbackPanel
import com.ziaee.zabankhan.assistant.FeedbackKind
import com.ziaee.zabankhan.assistant.buildFeedbackSystemPrompt
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal enum class WritingFeedbackLanguage(val label: String, val template: StringResource) {
    FRENCH("Français", Res.string.learn_feedback_prompt_french),
    PERSIAN("فارسی", Res.string.learn_feedback_prompt_persian),
    ENGLISH("English", Res.string.learn_feedback_prompt_english),
}

@Composable
internal fun WritingDraftFeedback(
    vm: AppViewModel,
    practice: LearningPracticePrefs,
    context: String,
    instructions: String,
    criteria: List<String>,
    draft: String,
    taskId: String,
    graded: Boolean = false,
) {
    val clipboard = LocalClipboardManager.current
    val savedLanguage by remember(practice) { practice.observeFeedbackLanguage() }.collectAsState(initial = null)
    val settings by vm.settings.collectAsState()
    val uiLanguage = settings?.uiLang?.takeUnless { it == "system" } ?: Locale.current.language
    val language = savedLanguage ?: when (uiLanguage) {
        Languages.PERSIAN.code -> WritingFeedbackLanguage.PERSIAN
        Languages.FRENCH.code -> WritingFeedbackLanguage.FRENCH
        else -> WritingFeedbackLanguage.ENGLISH
    }
    var expanded by remember { mutableStateOf(false) }
    var copied by remember(draft, language, context, instructions, criteria) { mutableStateOf(false) }
    val prompt = stringResource(
        language.template,
        context,
        instructions,
        criteria.joinToString("\n") { "• $it" },
        draft,
    )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                WritingAction(stringResource(Res.string.learn_feedback_language, language.label), Modifier.fillMaxWidth().fillMaxHeight(), menu = true) { expanded = true }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    WritingFeedbackLanguage.entries.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label) },
                            onClick = {
                                expanded = false
                                vm.action { practice.setFeedbackLanguage(option) }
                            },
                        )
                    }
                }
            }
            WritingAction(stringResource(if (copied) Res.string.learn_feedback_copied else Res.string.learn_copy_feedback), Modifier.weight(1f).fillMaxHeight()) {
                clipboard.setText(AnnotatedString(prompt))
                copied = true
            }
        }
        val target = settings?.learningLang?.let(Languages::byCode)
        settings?.let { cfg ->
            if (target != null) AssistantFeedbackPanel(
                system = buildFeedbackSystemPrompt(FeedbackKind.WRITING, target.englishName, cfg.meaningLang,
                    "Use these task instructions and criteria:\n$prompt"),
                user = draft,
                languageCode = target.code,
                settings = cfg,
                buttonLabel = stringResource(if (graded) Res.string.pack_get_grade else Res.string.assistant_feedback_button),
                buttonModifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                taskId = taskId,
                graded = graded,
            )
        }
    }
}

/** A secondary button of the writing page; two of them share a row. */
@Composable
internal fun WritingAction(label: String, modifier: Modifier = Modifier, menu: Boolean = false, onClick: () -> Unit) {
    OutlinedButton(onClick, modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)) {
        Text(label, Modifier.weight(1f, fill = false), textAlign = TextAlign.Center)
        if (menu) Icon(Icons.Default.ArrowDropDown, null)
    }
}
