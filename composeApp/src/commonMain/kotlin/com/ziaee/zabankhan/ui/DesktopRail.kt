package com.ziaee.zabankhan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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
import com.ziaee.zabankhan.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal class RailEntry(val route: String, val label: StringResource, val icon: ImageVector)

internal const val RAIL_ADD_STUDY_TIME = "study-log/entry"

/** Sections that phones reach from the home tiles; a wide window has room for them beside every screen. */
internal fun railTools(language: String): List<RailEntry> = buildList {
    add(RailEntry("videos", Res.string.home_shortcut_videos, Icons.Default.PlayCircle))
    add(RailEntry("shadow", Res.string.home_shortcut_shadow, Icons.Default.Mic))
    add(RailEntry("news", Res.string.home_shortcut_news, Icons.Default.Newspaper))
    add(RailEntry("grammar", Res.string.home_shortcut_grammar, Icons.Default.Spellcheck))
    add(RailEntry("resources", Res.string.resources_title, Icons.Default.CollectionsBookmark))
    if (LanguageDataPacks.hasExams(language)) add(RailEntry("exams", Res.string.exams_title, Icons.Default.Quiz))
}

internal val railProgress = RailEntry("statistics", Res.string.h2_progress, Icons.Default.Insights)

internal const val RAIL_ASSISTANT = "assistant"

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
        railProgress.route -> tone(0xFF15803D, 0xFF86EFAC)
        RAIL_ADD_STUDY_TIME -> tone(0xFF0E7490, 0xFF7ADCF2)
        else -> error("No rail colour for $route")
    }
}

/** The rail entry a screen belongs to, or null when it can be opened from several places. */
internal fun railRouteOf(route: String?, tabs: List<String>): String? = when {
    route == null || route == RAIL_ADD_STUDY_TIME -> null
    route in tabs -> route
    route == "shadow-videos" -> "shadow"
    route.startsWith("grammar") -> "grammar"
    route.startsWith("study-log") -> railProgress.route
    route.startsWith("resources") || route.startsWith("learn/resources") || route == "datasets" -> "resources"
    route in setOf("videos", "shadow", "news", "exams", railProgress.route) -> route
    else -> null
}

@Composable
internal fun DesktopRail(tabs: List<RailEntry>, language: String, selected: String, colors: ColorScheme, open: (String) -> Unit) {
    NavigationRail(Modifier.tourTarget(TourTarget.TABS), containerColor = colors.surface) {
        // A low window cannot hold every entry, so the rail scrolls instead of cutting the last ones off.
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            tabs.forEach { entry ->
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
            RailDivider(colors)
            AssistantAccess({ generalAssistantContext(language) }) { shown, onClick ->
                RailTool(RailEntry(RAIL_ASSISTANT, Res.string.assistant_chat_title, AssistantIcon), shown, colors) { onClick() }
            }
            railTools(language).forEach { RailTool(it, selected == it.route, colors, open) }
            RailDivider(colors)
            RailTool(railProgress, selected == railProgress.route, colors, open)
            RailTool(RailEntry(RAIL_ADD_STUDY_TIME, Res.string.rail_add_study_time, Icons.Default.MoreTime), false, colors, open)
        }
    }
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
