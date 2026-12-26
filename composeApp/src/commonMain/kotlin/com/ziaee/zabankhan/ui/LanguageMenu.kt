package com.ziaee.zabankhan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ziaee.zabankhan.lang.LanguageSpec
import com.ziaee.zabankhan.resources.*
import org.jetbrains.compose.resources.stringResource

/** The learning language on Home: a pill that opens the learner's languages and the ones that can be added. */
@Composable
internal fun LanguageMenu(
    current: LanguageSpec,
    learning: List<LanguageSpec>,
    available: List<LanguageSpec>,
    select: (LanguageSpec) -> Unit,
    add: (LanguageSpec) -> Unit,
    remove: (LanguageSpec) -> Unit,
    level: String? = null,
    changeLevel: () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    fun close(then: () -> Unit = {}) {
        open = false
        then()
    }
    Box {
        val menuLabel = stringResource(Res.string.learning_languages)
        // The pill is slimmer than its 44 dp touch area.
        Box(
            Modifier.heightIn(min = 44.dp).clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = menuLabel) {
                editing = false
                open = true
            },
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                Modifier.background(if (open) colors.primaryContainer else colors.surfaceContainerHigh, CircleShape)
                    .padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                LanguageBadge(current, 24, active = true)
                Text(languageName(current) + level?.let { " · $it" }.orEmpty(), Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Default.KeyboardArrowDown, null, Modifier.size(18.dp).rotate(if (open) 180f else 0f), tint = colors.onSurfaceVariant)
            }
        }
        DropdownMenu(
            open, { close() }, Modifier.width(288.dp).padding(horizontal = 8.dp),
            offset = DpOffset(0.dp, 4.dp), shape = RoundedCornerShape(24.dp), containerColor = colors.surfaceContainerLow,
        ) {
            if (!editing) Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { close(changeLevel) }
                    .heightIn(min = 48.dp).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(Res.string.plan_change_level), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = colors.primary)
                Text(level ?: "", style = MaterialTheme.typography.labelLarge, color = colors.primary)
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(menuLabel, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                if (learning.size > 1) TextButton({ editing = !editing }) { Text(stringResource(if (editing) Res.string.done else Res.string.edit)) }
            }
            learning.forEach { option ->
                val active = option == current
                if (editing) LanguageRow(option, active, Icons.Outlined.Delete, colors.error, stringResource(Res.string.remove)) { close { remove(option) } }
                else LanguageRow(option, active, if (active) Icons.Default.Check else null, colors.primary) { close { select(option) } }
            }
            if (!editing && available.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), color = colors.outlineVariant)
                Text(
                    stringResource(Res.string.add_language), Modifier.padding(horizontal = 10.dp, vertical = 6.dp).semantics { heading() },
                    style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant,
                )
                available.forEach { option -> LanguageRow(option, false, Icons.Default.Add, colors.onSurfaceVariant, stringResource(Res.string.add)) { close { add(option) } } }
            }
        }
    }
}

@Composable
private fun LanguageRow(
    language: LanguageSpec,
    active: Boolean,
    icon: ImageVector?,
    tint: Color,
    iconLabel: String? = null,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(16.dp))
            .background(if (active) colors.primaryContainer.copy(alpha = .6f) else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick).semantics { selected = active }
            .heightIn(min = 52.dp).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LanguageBadge(language, 34, active)
        Column(Modifier.weight(1f)) {
            val name = languageName(language)
            Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
            val details = listOfNotNull(
                language.nativeName.takeIf { it != name },
                stringResource(Res.string.language_experimental).takeIf { language.experimental },
            )
            if (details.isNotEmpty()) Text(details.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        icon?.let { Icon(it, iconLabel, Modifier.size(20.dp), tint = tint) }
    }
}

@Composable
internal fun LanguageBadge(language: LanguageSpec, size: Int, active: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.size(size.dp).background(if (active) colors.primary else colors.surface, CircleShape)
            .border(1.dp, if (active) colors.primary else colors.outlineVariant, CircleShape).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Text(
            language.code.uppercase(), color = if (active) colors.onPrimary else colors.onSurfaceVariant, maxLines = 1, softWrap = false,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = (size * .36f).sp, lineHeight = (size * .5f).sp, letterSpacing = 0.sp, fontWeight = FontWeight.Bold),
        )
    }
}
