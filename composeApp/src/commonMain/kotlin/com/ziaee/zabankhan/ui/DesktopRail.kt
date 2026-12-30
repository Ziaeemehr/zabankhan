package com.ziaee.zabankhan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.assistant.AssistantAccess
import com.ziaee.zabankhan.assistant.AssistantIcon
import com.ziaee.zabankhan.assistant.generalAssistantContext
import com.ziaee.zabankhan.datapack.LanguageDataPacks
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The parts of the rail, with a line between them. An entry is reordered inside its own part. */
internal enum class RailPart { MAIN, TOOLS, PROGRESS }

internal class RailEntry(val route: String, val label: StringResource, val icon: ImageVector, val part: RailPart = RailPart.MAIN)

internal const val RAIL_ADD_STUDY_TIME = "study-log/entry"
internal const val RAIL_DICTATION = "dictation"
internal const val RAIL_WRITING = "learn/daily-writing"
internal const val RAIL_LESSONS = "learn/dialogues"
private const val RAIL_PROGRESS = "statistics"

internal const val RAIL_ASSISTANT = "assistant"
internal const val RAIL_CUSTOMIZE = "customize"

/** The icon colour of a rail entry, light enough or dark enough to stand out on [surface]. */
internal fun railTint(route: String, surface: Color): Color {
    fun tone(day: Long, night: Long) = Color(if (surface.luminance() < .5f) night else day)
    return when (route) {
        "home" -> tone(0xFFC2413B, 0xFFFFA8A0)
        "library" -> tone(0xFF2F5FC4, 0xFFA3C0FF)
        "learn" -> tone(0xFF15803D, 0xFF86EFAC)
        "dictionary" -> tone(0xFF0E7490, 0xFF7ADCF2)
        "review" -> tone(0xFFB45309, 0xFFFFC56B)
        RAIL_ASSISTANT -> tone(0xFFA21CAF, 0xFFF0ABFC)
        "videos" -> tone(0xFF2563EB, 0xFF93B8FF)
        "shadow" -> tone(0xFF7C3AED, 0xFFC9B5FF)
        "news" -> tone(0xFFC2410C, 0xFFFFB083)
        "grammar" -> tone(0xFF0F766E, 0xFF5EEAD4)
        "resources" -> tone(0xFF946200, 0xFFF2D06B)
        "exams" -> tone(0xFFBE185D, 0xFFFFA6CB)
        RAIL_PROGRESS -> tone(0xFF15803D, 0xFF86EFAC)
        RAIL_ADD_STUDY_TIME -> tone(0xFF0E7490, 0xFF7ADCF2)
        RAIL_WRITING -> tone(0xFF4D7C0F, 0xFFC5EC7A)
        RAIL_DICTATION -> tone(0xFF0369A1, 0xFF7DD3FC)
        "words" -> tone(0xFFB45309, 0xFFFFC56B)
        RAIL_LESSONS -> tone(0xFF9333EA, 0xFFD8B4FE)
        "league" -> tone(0xFF946200, 0xFFF2D06B)
        "achievements" -> tone(0xFFC2413B, 0xFFFFA8A0)
        "settings", RAIL_CUSTOMIZE -> tone(0xFF56616F, 0xFFC3CCD8)
        else -> error("No rail colour for $route")
    }
}

/** The rail before the learner changes it. */
internal val standardRail = listOf(
    "home", "library", "learn", "dictionary", "review",
    RAIL_ASSISTANT, "videos", "shadow", "news", "grammar", "resources", "exams",
    RAIL_PROGRESS, RAIL_ADD_STUDY_TIME,
)

/** Every entry the rail can show for [language]. */
internal fun railCatalog(tabs: List<RailEntry>, language: String): List<RailEntry> = tabs + buildList {
    fun tool(route: String, label: StringResource, icon: ImageVector) = add(RailEntry(route, label, icon, RailPart.TOOLS))
    fun progress(route: String, label: StringResource, icon: ImageVector) = add(RailEntry(route, label, icon, RailPart.PROGRESS))
    tool(RAIL_ASSISTANT, Res.string.assistant_chat_title, AssistantIcon)
    tool("videos", Res.string.home_shortcut_videos, Icons.Default.PlayCircle)
    tool("shadow", Res.string.home_shortcut_shadow, Icons.Default.Mic)
    tool("news", Res.string.home_shortcut_news, Icons.Default.Newspaper)
    tool("grammar", Res.string.home_shortcut_grammar, Icons.Default.Spellcheck)
    tool("resources", Res.string.resources_title, Icons.Default.CollectionsBookmark)
    if (LanguageDataPacks.hasExams(language)) tool("exams", Res.string.exams_title, Icons.Default.Quiz)
    if (language == Languages.FRENCH.code) tool(RAIL_WRITING, Res.string.rail_writing, Icons.Default.EditNote)
    tool(RAIL_DICTATION, Res.string.dictation_title, Icons.Default.Keyboard)
    tool("words", Res.string.nav_words, Icons.Default.Bookmarks)
    tool(RAIL_LESSONS, Res.string.points_lesson, Icons.Default.AutoStories)
    progress(RAIL_PROGRESS, Res.string.h2_progress, Icons.Default.Insights)
    progress(RAIL_ADD_STUDY_TIME, Res.string.rail_add_study_time, Icons.Default.MoreTime)
    progress("league", Res.string.league_title, Icons.Default.EmojiEvents)
    progress("achievements", Res.string.progress_achievements, Icons.Default.MilitaryTech)
    progress("settings", Res.string.nav_settings, Icons.Default.Settings)
}

/** The entries on the rail, in the learner's order. Home always stays, as the way back from everywhere. */
internal fun List<RailEntry>.onRail(chosen: List<String>?): List<RailEntry> {
    val order = chosen ?: standardRail
    return filter { it.route in order || it.route == "home" }.sortedBy { order.indexOf(it.route) }
}

internal fun railToggled(chosen: List<String>?, route: String): List<String> =
    (chosen ?: standardRail).let { if (route in it) it - route else it + route }

/** [route] changes places with [neighbour]; entries of other languages in between keep theirs. */
internal fun railSwapped(chosen: List<String>?, route: String, neighbour: String): List<String> =
    (chosen ?: standardRail).map { when (it) { route -> neighbour; neighbour -> route; else -> it } }

/** The rail entry a screen belongs to, or null when it can be opened from several places. */
internal fun railRouteOf(route: String?, shown: List<String>): String? = when {
    route == null || route == RAIL_ADD_STUDY_TIME -> null
    route == "shadow-videos" -> "shadow"
    route.startsWith("grammar") -> "grammar"
    route.startsWith("study-log") -> RAIL_PROGRESS
    route.startsWith("resources") || route.startsWith("learn/resources") || route == "datasets" -> "resources"
    route.startsWith(RAIL_LESSONS) -> RAIL_LESSONS
    route.startsWith(RAIL_DICTATION) -> RAIL_DICTATION
    route.startsWith("league") -> "league"
    else -> route
}.takeIf { it in shown }

@Composable
internal fun DesktopRail(
    tabs: List<RailEntry>, language: String, chosen: List<String>?, selected: String, colors: ColorScheme,
    edit: ((List<String>?) -> List<String>?) -> Unit, open: (String) -> Unit,
) {
    val catalog = railCatalog(tabs, language)
    val parts = catalog.onRail(chosen).groupBy { it.part }
    var editing by remember { mutableStateOf(false) }
    NavigationRail(Modifier.tourTarget(TourTarget.TABS), containerColor = colors.surface) {
        // A low window cannot hold every entry, so the rail scrolls instead of cutting the last ones off.
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            parts[RailPart.MAIN].orEmpty().forEach { entry ->
                val tint = railTint(entry.route, colors.surface)
                NavigationRailItem(
                    selected = selected == entry.route,
                    onClick = { open(entry.route) },
                    icon = { Icon(entry.icon, null) },
                    label = { EditorialNavigationLabel(stringResource(entry.label)) },
                    colors = NavigationRailItemDefaults.colors(
                        selectedIconColor = tint,
                        selectedTextColor = colors.primary,
                        unselectedIconColor = tint,
                        unselectedTextColor = colors.onSurfaceVariant,
                        indicatorColor = tint.copy(alpha = .18f),
                    ),
                )
            }
            listOf(RailPart.TOOLS, RailPart.PROGRESS).mapNotNull { parts[it] }.forEach { entries ->
                RailDivider(colors)
                entries.forEach { entry ->
                    if (entry.route == RAIL_ASSISTANT) AssistantAccess({ generalAssistantContext(language) }) { shown, onClick ->
                        RailTool(entry, shown, colors) { onClick() }
                    } else RailTool(entry, selected == entry.route, colors, open)
                }
            }
            RailDivider(colors)
            RailTool(RailEntry(RAIL_CUSTOMIZE, Res.string.rail_customize, Icons.Default.Tune), false, colors) { editing = true }
        }
    }
    if (editing) RailEditor(catalog, chosen, edit) { editing = false }
    VerticalDivider(color = colors.outlineVariant)
}

@Composable
private fun RailDivider(colors: ColorScheme) =
    HorizontalDivider(Modifier.width(44.dp).padding(vertical = 6.dp), color = colors.outlineVariant)

@Composable
private fun RailTool(entry: RailEntry, selected: Boolean, colors: ColorScheme, open: (String) -> Unit) {
    val tint = railTint(entry.route, colors.surface)
    Column(
        Modifier.width(80.dp).selectable(selected, role = Role.Tab) { open(entry.route) }.padding(vertical = 3.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(width = 44.dp, height = 24.dp).clip(CircleShape)
                .background(if (selected) tint.copy(alpha = .18f) else colors.surface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(entry.icon, null, Modifier.size(19.dp), tint = tint)
        }
        ProvideTextStyle(MaterialTheme.typography.labelSmall.copy(color = if (selected) colors.primary else colors.onSurfaceVariant)) {
            EditorialNavigationLabel(stringResource(entry.label))
        }
    }
}

/** Chooses what the rail shows, and in which order. Every change is visible on the rail at once. */
@Composable
private fun RailEditor(catalog: List<RailEntry>, chosen: List<String>?, edit: ((List<String>?) -> List<String>?) -> Unit, dismiss: () -> Unit) {
    val shown = catalog.onRail(chosen)
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(Res.string.rail_customize_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                RailPart.entries.forEach { part ->
                    if (part != RailPart.MAIN) HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    val visible = shown.filter { it.part == part }
                    visible.forEachIndexed { index, entry -> key(entry.route) {
                        RailEditorRow(entry, true, { edit { railToggled(it, entry.route) } },
                            up = visible.getOrNull(index - 1)?.let { above -> { edit { railSwapped(it, entry.route, above.route) } } },
                            down = visible.getOrNull(index + 1)?.let { below -> { edit { railSwapped(it, entry.route, below.route) } } })
                    } }
                    catalog.filter { it.part == part && it !in shown }.forEach { entry -> key(entry.route) {
                        RailEditorRow(entry, false, { edit { railToggled(it, entry.route) } }, null, null)
                    } }
                }
            }
        },
        confirmButton = { TextButton(dismiss) { Text(stringResource(Res.string.close)) } },
        dismissButton = { TextButton({ edit { null } }, enabled = chosen != null) { Text(stringResource(Res.string.rail_reset)) } },
    )
}

@Composable
internal fun RailEditorRow(
    entry: RailEntry, shown: Boolean, toggle: () -> Unit, up: (() -> Unit)?, down: (() -> Unit)?, enabled: Boolean = entry.route != "home",
) {
    val label = stringResource(entry.label)
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).fillMaxHeight().toggleable(shown, enabled = enabled, role = Role.Checkbox) { toggle() },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Checkbox(shown, null, enabled = enabled)
            Icon(entry.icon, null, Modifier.size(20.dp), tint = railTint(entry.route, colors.surfaceContainerHigh))
            Text(label, maxLines = 1, style = MaterialTheme.typography.bodyLarge, color = if (shown) colors.onSurface else colors.onSurfaceVariant)
        }
        if (shown) {
            IconButton(onClick = { up?.invoke() }, enabled = up != null, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.KeyboardArrowUp, stringResource(Res.string.rail_move_up, label))
            }
            IconButton(onClick = { down?.invoke() }, enabled = down != null, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Default.KeyboardArrowDown, stringResource(Res.string.rail_move_down, label))
            }
        }
    }
}
