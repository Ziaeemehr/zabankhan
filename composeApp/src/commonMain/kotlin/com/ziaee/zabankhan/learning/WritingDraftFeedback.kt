package com.ziaee.zabankhan.learning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.intl.Locale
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WritingDraftFeedback(
    vm: AppViewModel,
    practice: LearningPracticePrefs,
    context: String,
    instructions: String,
    criteria: List<String>,
    draft: String,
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
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Box {
            TextButton(onClick = { expanded = true }) {
                Text(stringResource(Res.string.learn_feedback_language, language.label))
            }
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
        FilledTonalButton(
            onClick = {
                clipboard.setText(AnnotatedString(prompt))
                copied = true
            },
        ) {
            Text(stringResource(if (copied) Res.string.learn_feedback_copied else Res.string.learn_copy_feedback))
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
            buttonLabel = stringResource(Res.string.assistant_feedback_button),
        )
    }
}
