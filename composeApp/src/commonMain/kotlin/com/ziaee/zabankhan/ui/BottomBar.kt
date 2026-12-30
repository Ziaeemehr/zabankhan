package com.ziaee.zabankhan.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.data.AppSettings
import com.ziaee.zabankhan.resources.*
import org.jetbrains.compose.resources.stringResource

internal val mainTabs = listOf(
    RailEntry("home", Res.string.nav_home, Icons.Default.Home),
    RailEntry("library", Res.string.nav_library, Icons.AutoMirrored.Filled.LibraryBooks),
    RailEntry("learn", Res.string.learn_title, Icons.Default.School),
    RailEntry("dictionary", Res.string.nav_dictionary, Icons.Default.Translate),
    RailEntry("review", Res.string.nav_review, Icons.Default.Style),
)

private val standardBar = mainTabs.map { it.route }
internal const val BAR_MIN = 3
internal const val BAR_MAX = 5

/** Sections the phone bar can show. The assistant has its own button, and settings stay on Home. */
internal fun barCatalog(language: String): List<RailEntry> =
    railCatalog(mainTabs, language).filter { it.route !in setOf(RAIL_ASSISTANT, RAIL_ADD_STUDY_TIME, "settings") }

/** The bar in the learner's order. Standard tabs fill up the places of sections that this language does not have. */
internal fun List<RailEntry>.onBar(chosen: List<String>?): List<RailEntry> {
    val shown = onRail(chosen ?: standardBar)
    val fill = filter { it.route in standardBar && it !in shown }.take((BAR_MIN - shown.size).coerceAtLeast(0))
    return (shown.filter { it.route == "home" || shown.indexOf(it) < BAR_MAX } + fill).let { bar ->
        if (bar.size > BAR_MAX) bar - bar.last { it.route != "home" } else bar
    }
}

/** What is saved: sections of other languages keep their place, and tabs that only filled up the bar become chosen ones. */
private fun List<RailEntry>.barOrder(chosen: List<String>?): List<String> =
    (chosen ?: standardBar).let { saved -> saved + onBar(chosen).map { it.route }.filter { it !in saved } }

internal fun List<RailEntry>.barCanToggle(chosen: List<String>?, route: String): Boolean {
    val shown = onBar(chosen)
    return route != "home" && if (shown.any { it.route == route }) shown.size > BAR_MIN else shown.size < BAR_MAX
}

internal fun List<RailEntry>.barToggled(chosen: List<String>?, route: String): List<String>? =
    if (barCanToggle(chosen, route)) railToggled(barOrder(chosen), route) else chosen

internal fun List<RailEntry>.barSwapped(chosen: List<String>?, route: String, neighbour: String): List<String> =
    railSwapped(barOrder(chosen), route, neighbour)

/** The bar entry of a screen, or null when it is not on the bar. */
internal fun barRouteOf(route: String?, shown: List<RailEntry>): String? =
    (if (route?.startsWith(RAIL_LESSONS) == true) RAIL_LESSONS else route)?.takeIf { it in shown.map(RailEntry::route) }

/** Screens for typing and exams need the whole height. A main tab keeps the bar even when the learner removed its button. */
internal fun showsBar(route: String?, shown: List<RailEntry>): Boolean =
    route !in setOf("dictionary", "exams", RAIL_WRITING) && (route in standardBar || barRouteOf(route, shown) != null)

@Composable
internal fun BottomBar(vm: AppViewModel, settings: AppSettings, route: String?, colors: ColorScheme, open: (String) -> Unit) {
    val shown = barCatalog(settings.learningLang.orEmpty()).onBar(settings.barEntries)
    val selected = barRouteOf(route, shown)
    var editing by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    Column {
        HorizontalDivider(color = colors.outlineVariant)
        NavigationBar(Modifier.tourTarget(TourTarget.TABS).onLongPress {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            editing = true
        }, containerColor = colors.surface) {
            shown.forEach { entry ->
                NavigationBarItem(
                    selected = selected == entry.route,
                    onClick = { open(entry.route) },
                    icon = { Icon(entry.icon, null) },
                    label = { EditorialNavigationLabel(stringResource(entry.label)) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = colors.onPrimaryContainer,
                        selectedTextColor = colors.primary,
                        unselectedIconColor = colors.onSurfaceVariant,
                        unselectedTextColor = colors.onSurfaceVariant,
                        indicatorColor = colors.primaryContainer,
                    ),
                )
            }
        }
    }
    if (editing) BottomBarEditor(vm, settings) { editing = false }
}

/** Sees the press before the buttons do, so holding a button does not open its section as well. */
private fun Modifier.onLongPress(action: () -> Unit): Modifier = composed {
    val current by rememberUpdatedState(action)
    pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            try {
                withTimeout(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation(PointerEventPass.Initial) }
            } catch (_: PointerEventTimeoutCancellationException) {
                current()
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }
    }
}

/** Chooses three to five sections for the bar, and their order. Every change is saved at once. */
@Composable
internal fun BottomBarEditor(vm: AppViewModel, settings: AppSettings, dismiss: () -> Unit) {
    val catalog = barCatalog(settings.learningLang.orEmpty())
    val chosen = settings.barEntries
    val shown = catalog.onBar(chosen)
    fun edit(change: (List<String>?) -> List<String>?) = vm.action { vm.container.settings.updateBarEntries(change) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(Res.string.bar_customize_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(Res.string.bar_customize_text), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium)
                shown.forEachIndexed { index, entry -> key(entry.route) {
                    RailEditorRow(entry, true, { edit { catalog.barToggled(it, entry.route) } },
                        up = shown.getOrNull(index - 1)?.let { above -> { edit { catalog.barSwapped(it, entry.route, above.route) } } },
                        down = shown.getOrNull(index + 1)?.let { below -> { edit { catalog.barSwapped(it, entry.route, below.route) } } },
                        enabled = catalog.barCanToggle(chosen, entry.route))
                } }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                catalog.filter { it.route !in shown.map(RailEntry::route) }.forEach { entry -> key(entry.route) {
                    RailEditorRow(entry, false, { edit { catalog.barToggled(it, entry.route) } }, null, null,
                        enabled = catalog.barCanToggle(chosen, entry.route))
                } }
            }
        },
        confirmButton = { TextButton(dismiss) { Text(stringResource(Res.string.close)) } },
        dismissButton = { TextButton({ edit { null } }, enabled = chosen != null) { Text(stringResource(Res.string.rail_reset)) } },
    )
}

/** Main tabs that the learner took off the bar. */
internal fun tabsOffBar(settings: AppSettings): List<RailEntry> {
    val shown = barCatalog(settings.learningLang.orEmpty()).onBar(settings.barEntries).map { it.route }
    return mainTabs.filter { it.route !in shown }
}

@Composable
internal fun TabsOffBar(tabs: List<RailEntry>, open: (String) -> Unit) {
    val surface = MaterialTheme.colorScheme.surface
    Column {
        Text(stringResource(Res.string.bar_other_sections), Modifier.padding(top = 6.dp, start = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tabs.forEach { entry ->
                AssistChip({ open(entry.route) }, { Text(stringResource(entry.label)) },
                    leadingIcon = { Icon(entry.icon, null, Modifier.size(18.dp), tint = railTint(entry.route, surface)) })
            }
        }
    }
}
