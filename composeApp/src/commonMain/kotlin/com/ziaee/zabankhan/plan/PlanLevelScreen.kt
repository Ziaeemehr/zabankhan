package com.ziaee.zabankhan.plan

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.statistics.localToday
import com.ziaee.zabankhan.ui.EditorialTopAppBar
import com.ziaee.zabankhan.ui.homeLibraryColors
import com.ziaee.zabankhan.ui.languageName
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import org.jetbrains.compose.resources.stringResource

internal val DoneColor = Color(0xFF2F6F6A)

@Composable
internal fun PlanLevelScreen(vm: AppViewModel, settings: AppSettings, back: () -> Unit) {
    val language = requireNotNull(Languages.byCode(settings.learningLang.orEmpty()))
    val plan by vm.container.settings.dailyPlan.state.collectAsState(null)
    var chosenLevel by rememberSaveable { mutableStateOf<String?>(null) }
    var chosenMinutes by rememberSaveable { mutableStateOf<Int?>(null) }
    val level = chosenLevel ?: plan?.levels?.get(language.code)
    // The nearest choice stands for a goal that was set to another value in Settings.
    val minutes = chosenMinutes ?: planMinuteChoices.minBy { kotlin.math.abs(it - settings.dailyGoalMinutes) }
    MaterialTheme(colorScheme = homeLibraryColors(MaterialTheme.colorScheme)) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                EditorialTopAppBar(stringResource(Res.string.plan_level_title, languageName(language)), back)
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text(stringResource(Res.string.plan_level_question), Modifier.padding(bottom = 4.dp), style = MaterialTheme.typography.bodyLarge)
                    val texts = listOf(
                        Res.string.plan_a1_title to Res.string.plan_a1_text, Res.string.plan_a2_title to Res.string.plan_a2_text,
                        Res.string.plan_b1_title to Res.string.plan_b1_text, Res.string.plan_b2_title to Res.string.plan_b2_text,
                        Res.string.plan_c1_title to Res.string.plan_c1_text)
                    planLevels.zip(texts).forEach { (code, text) ->
                        Choice(level == code, { chosenLevel = code }, Modifier.fillMaxWidth().heightIn(min = 70.dp)) {
                            Text(code, Modifier.width(48.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(text.first), style = MaterialTheme.typography.titleSmall)
                                Text(stringResource(text.second), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Text(stringResource(Res.string.plan_time_question), Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        planMinuteChoices.forEach { value ->
                            Choice(minutes == value, { chosenMinutes = value }, Modifier.weight(1f).heightIn(min = 48.dp)) {
                                Text(stringResource(Res.string.plan_minutes, formatReaderNumber(value)), Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(Res.string.plan_level_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    Button(enabled = level != null, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), onClick = {
                        vm.action {
                            vm.container.settings.setDailyGoalMinutes(minutes)
                            vm.container.settings.dailyPlan.setLevel(language.code, requireNotNull(level), localToday().toString())
                            back()
                        }
                    }) { Text(stringResource(Res.string.plan_make)) }
                }
            }
        }
    }
}

@Composable
private fun Choice(selected: Boolean, pick: () -> Unit, modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Surface(modifier.clip(shape).selectable(selected, role = Role.RadioButton, onClick = pick), shape = shape,
        color = if (selected) colors.primaryContainer else colors.surface,
        border = BorderStroke(2.dp, if (selected) colors.primary else colors.outlineVariant)) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}
