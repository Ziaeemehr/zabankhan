package com.ziaee.zabankhan.league

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.data.nowMs
import com.ziaee.zabankhan.progress.ProgressSummary
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.statistics.WeekPointsCard
import com.ziaee.zabankhan.ui.*
import com.ziaee.zabankhan.ui.Icon
import com.ziaee.zabankhan.ui.reader.formatReaderDate
import com.ziaee.zabankhan.ui.reader.formatReaderNumber
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.datetime.*
import org.jetbrains.compose.resources.*

@Composable
fun LeagueScreen(vm: AppViewModel, review: () -> Unit, result: () -> Unit, back: () -> Unit) {
    val league = vm.container.league
    val state by league.state.collectAsState()
    val summary by vm.progress.collectAsState()
    val signIn = rememberLeagueSignIn()
    val scope = rememberCoroutineScope()
    var signingIn by remember { mutableStateOf(false) }
    /** False when the learner cancels or Google fails; only a failure leaves an error. */
    suspend fun withGoogle(block: suspend (String) -> Boolean): Boolean {
        if (signingIn) return false
        signingIn = true
        league.clearError()
        return try {
            signIn.idToken()?.let { block(it) } ?: false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            league.googleFailed()
            false
        } finally {
            signingIn = false
        }
    }
    val current = summary
    if (state.joined && current != null) LaunchedEffect(current.weekStart, current.weeklyPoints) { league.refresh(current) }
    // A finished week is shown once by itself; afterwards the row on the league page opens it.
    val finished = state.league?.takeIf { it.lastWeekFinal && it.lastWeek.isNotEmpty() && it.week != state.seenResultWeek }
    if (state.joined && finished != null) LaunchedEffect(finished.week) { result() }
    when {
        current == null -> Column(Modifier.fillMaxSize()) {
            EditorialTopAppBar(stringResource(Res.string.league_title), back)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
        !state.joined -> LeagueJoinContent(signingIn || state.busy, state.error?.let { errorText(it) }, back,
            google = if (signIn.configured) { name -> scope.launch { withGoogle { league.join(it, name, current) } } } else null) { name ->
            scope.launch { league.join(null, name, current) }
        }
        else -> LeagueContent(state, current, review, result, back, onRetry = { scope.launch { league.refresh(current) } },
            actions = object : LeagueActions {
                override suspend fun rename(name: LeagueName) = league.rename(name, current)
                override suspend fun createGroup(name: Int) = league.createGroup(name, current)
                override suspend fun joinGroup(code: String) = league.joinGroup(code, current)
                override suspend fun leaveGroup(code: String) = league.leaveGroup(code, current)
                override val canLink = signIn.configured
                override suspend fun link() = withGoogle { league.link(it, current) }
                override suspend fun pause() = league.pause()
                override suspend fun deleteAccount() = league.deleteAccount()
                override fun clearError() = league.clearError()
            })
    }
}

/** Each call returns whether it succeeded; the reason of a failure is in the state. */
internal interface LeagueActions {
    suspend fun rename(name: LeagueName): Boolean
    suspend fun createGroup(name: Int): Boolean
    suspend fun joinGroup(code: String): Boolean
    suspend fun leaveGroup(code: String): Boolean
    val canLink: Boolean
    suspend fun link(): Boolean
    suspend fun pause(): Boolean
    suspend fun deleteAccount(): Boolean
    fun clearError()
}

private sealed interface LeagueSheet {
    data object Settings : LeagueSheet
    data object Rename : LeagueSheet
    data object Pause : LeagueSheet
    data object Delete : LeagueSheet
    data object Create : LeagueSheet
    data object Join : LeagueSheet
    data class Leave(val code: String) : LeagueSheet
}

@Composable
internal fun LeagueContent(state: LeagueState, summary: ProgressSummary, review: () -> Unit, result: () -> Unit, back: () -> Unit,
    actions: LeagueActions, onRetry: () -> Unit, startWithFriends: Boolean = false) {
    var friends by rememberSaveable { mutableStateOf(startWithFriends) }
    var sheet by remember { mutableStateOf<LeagueSheet?>(null) }
    val scope = rememberCoroutineScope()
    val league = state.league
    // A table of an earlier week says nothing about this one.
    val table = league?.takeIf { it.week == summary.weekStart }?.table.orEmpty()
    fun open(next: LeagueSheet) { actions.clearError(); sheet = next }
    Column(Modifier.fillMaxSize()) {
        EditorialTopAppBar(stringResource(Res.string.league_title), back) {
            EditorialIconButton({ open(LeagueSheet.Settings) }, Icons.Default.MoreVert, stringResource(Res.string.league_settings))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant).padding(3.dp).selectableGroup()) {
            Tab(stringResource(Res.string.league_this_week), !friends, Modifier.weight(1f)) { friends = false }
            Tab(stringResource(Res.string.league_friends), friends, Modifier.weight(1f)) { friends = true }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.error != null && sheet == null) ErrorBanner(state, state.error, onRetry)
            if (league == null) {
                if (state.busy) Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else if (friends) FriendGroups(league.groups, { open(LeagueSheet.Leave(it)) }, { open(LeagueSheet.Join) }, { open(LeagueSheet.Create) })
            else WeekTable(table, summary)
            if (!friends && league != null && league.week == summary.weekStart && league.lastWeek.isNotEmpty()) {
                val rank = league.lastWeek.indexOfFirst { it.me } + 1
                EditorialCard(onClick = result) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LeaguePicture(Res.drawable.league_trophy, 34.dp)
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(Res.string.league_result), style = MaterialTheme.typography.titleSmall)
                            Text(rankText(rank, league.lastWeek.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        if (!friends && league != null) Surface(color = MaterialTheme.colorScheme.surface) {
            Column {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val rank = table.indexOfFirst { it.me }
                    Text(when (rank) {
                        -1 -> stringResource(Res.string.league_tip_start)
                        0 -> stringResource(Res.string.league_tip_leader)
                        else -> stringResource(Res.string.league_tip, formatReaderNumber(cardsForPoints(pointsToNextRank(table))))
                    }, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    EditorialPrimaryButton(stringResource(Res.string.league_review), review)
                }
            }
        }
    }
    sheet?.let { LeagueSheets(it, state, actions, scope, open = ::open) { sheet = null; actions.clearError() } }
}

@Composable private fun Tab(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.clip(CircleShape).background(if (selected) colors.primary else Color.Transparent)
        .selectable(selected, role = Role.Tab, onClick = onClick).heightIn(min = 44.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        Text(text, color = if (selected) colors.onPrimary else colors.onSurfaceVariant, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

@Composable private fun ErrorBanner(state: LeagueState, error: LeagueError, onRetry: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.medium, color = colors.tertiaryContainer, contentColor = colors.onTertiaryContainer) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (error == LeagueError.OFFLINE) Icon(Icons.Default.CloudOff, null)
            Text(when {
                error != LeagueError.OFFLINE -> errorText(error)
                state.updatedAtMs > 0 -> stringResource(Res.string.league_offline_since, formatReaderDate(state.updatedAtMs))
                else -> stringResource(Res.string.league_offline)
            }, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
            TextButton(onRetry, enabled = !state.busy, colors = ButtonDefaults.textButtonColors(contentColor = colors.onTertiaryContainer)) {
                Text(stringResource(Res.string.league_retry))
            }
        }
    }
}

@Composable private fun WeekTable(table: List<LeagueMember>, summary: ProgressSummary) {
    val rank = table.indexOfFirst { it.me } + 1
    val stage = table.size >= 3
    Surface(shape = MaterialTheme.shapes.large, color = StageColor, contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = if (stage) 0.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!stage) LeaguePicture(Res.drawable.league_trophy, 60.dp)
                Column(Modifier.weight(1f)) {
                    Text(if (rank == 0) stringResource(Res.string.league_entry) else rankText(rank, table.size),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(when (rank) {
                        0 -> stringResource(Res.string.league_entry_start)
                        1 -> stringResource(Res.string.league_leader)
                        else -> stringResource(Res.string.league_gap, formatReaderNumber(pointsToNextRank(table)), formatReaderNumber(rank - 1))
                    }, style = MaterialTheme.typography.bodyMedium, color = StageSoft)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Default.Schedule, null, Modifier.size(18.dp), tint = StageSoft)
                    Text(timeLeft(summary.weekStart), style = MaterialTheme.typography.bodySmall, color = StageSoft)
                }
            }
            if (stage) Podium(table)
        }
    }
    val rest = if (stage) table.drop(3) else table
    if (rest.isNotEmpty()) EditorialCard {
        Column(Modifier.padding(6.dp)) { rest.forEachIndexed { index, member -> RankRow(table.size - rest.size + index + 1, member) } }
    }
    if (table.size < 10) Text(stringResource(Res.string.league_fills), Modifier.padding(horizontal = 6.dp),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable private fun timeLeft(weekStart: String): String {
    val end = LocalDate.parse(weekStart).plus(7, DateTimeUnit.DAY).atStartOfDayIn(TimeZone.currentSystemDefault()).toEpochMilliseconds()
    val hours = ((end - nowMs()) / 3_600_000).coerceAtLeast(0).toInt()
    return if (hours >= 48) stringResource(Res.string.league_days_left, formatReaderNumber(hours / 24))
        else stringResource(Res.string.league_hours_left, formatReaderNumber(hours.coerceAtLeast(1)))
}

@Composable private fun groupTitle(name: Int) =
    stringResource(Res.string.league_group, stringArrayResource(Res.array.league_group_names).getOrNull(name).orEmpty())

@Composable private fun FriendGroups(groups: List<LeagueGroup>, leave: (String) -> Unit, join: () -> Unit, create: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf<String?>(null) }
    if (groups.isEmpty()) EditorialCard {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Groups, null, Modifier.size(72.dp), tint = colors.primary)
            Text(stringResource(Res.string.league_no_groups), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(Res.string.league_no_groups_body), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = colors.onSurfaceVariant)
        }
    }
    groups.forEach { group ->
        EditorialCard {
            Column(Modifier.fillMaxWidth().background(colors.secondaryContainer).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.Groups, null, Modifier.size(36.dp), tint = colors.onSecondaryContainer)
                    Column(Modifier.weight(1f)) {
                        Text(groupTitle(group.name), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.onSecondaryContainer)
                        Text(stringResource(Res.string.league_group_size, formatReaderNumber(group.members.size)), style = MaterialTheme.typography.bodySmall, color = colors.onSecondaryContainer)
                    }
                    TextButton({ leave(group.code) }) { Text(stringResource(Res.string.league_group_leave)) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(group.code, Modifier.weight(1f).clip(MaterialTheme.shapes.small).background(colors.surface).padding(8.dp), color = colors.onSurface,
                        style = MaterialTheme.typography.titleLarge.copy(textDirection = TextDirection.Ltr, letterSpacing = 3.sp), textAlign = TextAlign.Center, maxLines = 1)
                    Button({ clipboard.setText(AnnotatedString(group.code)); copied = group.code },
                        colors = ButtonDefaults.buttonColors(containerColor = colors.secondary, contentColor = colors.onSecondary)) {
                        Text(stringResource(if (copied == group.code) Res.string.league_copied else Res.string.league_copy))
                    }
                }
            }
            Column(Modifier.padding(6.dp)) { group.members.forEachIndexed { index, member -> RankRow(index + 1, member) } }
        }
    }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EditorialPrimaryButton(stringResource(Res.string.league_join_code), join, Modifier.weight(1f))
        OutlinedButton(create, Modifier.weight(1f).heightIn(min = 48.dp)) { Text(stringResource(Res.string.league_create)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun LeagueSheets(sheet: LeagueSheet, state: LeagueState, actions: LeagueActions,
    // The screen's scope: swiping the sheet away must not cut off a deletion.
    scope: CoroutineScope, open: (LeagueSheet) -> Unit, close: () -> Unit) {
    fun perform(block: suspend () -> Boolean) { scope.launch { if (block()) close() } }
    EditorialBottomSheet(close, rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(when (sheet) {
                LeagueSheet.Settings -> Res.string.league_settings
                LeagueSheet.Rename -> Res.string.league_rename
                LeagueSheet.Pause -> Res.string.league_pause
                LeagueSheet.Delete -> Res.string.league_delete
                LeagueSheet.Create -> Res.string.league_create
                LeagueSheet.Join -> Res.string.league_join_code
                is LeagueSheet.Leave -> Res.string.league_group_leave
            }), style = MaterialTheme.typography.titleLarge)
            when (sheet) {
                LeagueSheet.Settings -> {
                    // Until the league has loaded, saving would replace a name that is not shown.
                    SheetButton(stringResource(Res.string.league_rename), enabled = state.league != null) { open(LeagueSheet.Rename) }
                    if (state.league?.guest == true && actions.canLink) {
                        SheetButton(stringResource(Res.string.league_link), enabled = !state.busy) { actions.clearError(); perform(actions::link) }
                        Text(stringResource(Res.string.league_link_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        SheetError(state)
                    }
                    // What leaving means depends on the kind of account, known once the league has loaded.
                    SheetButton(stringResource(Res.string.league_pause), enabled = state.league != null) { open(LeagueSheet.Pause) }
                    SheetButton(stringResource(Res.string.league_delete), MaterialTheme.colorScheme.error) { open(LeagueSheet.Delete) }
                }
                LeagueSheet.Rename -> {
                    var name by rememberSaveable(stateSaver = nameSaver) { mutableStateOf(state.league?.me ?: randomName()) }
                    NameStage(name, Modifier.clip(MaterialTheme.shapes.large))
                    NamePicker(name) { name = it }
                    SheetButton(stringResource(Res.string.league_other_name)) { name = randomName(name) }
                    FirstNamePicker(name) { name = it }
                    SheetError(state)
                    EditorialPrimaryButton(stringResource(Res.string.league_save), { perform { actions.rename(name) } }, Modifier.fillMaxWidth(), loading = state.busy)
                }
                LeagueSheet.Pause -> {
                    // A guest has no way back to a paused account, so nothing may stay on the server.
                    val guest = state.league?.guest == true
                    Confirm(state, stringResource(if (guest) Res.string.league_pause_guest_body else Res.string.league_pause_body), stringResource(Res.string.league_pause), close) {
                        perform(if (guest) actions::deleteAccount else actions::pause)
                    }
                }
                LeagueSheet.Delete -> Confirm(state, stringResource(Res.string.league_delete_body), stringResource(Res.string.league_delete), close, danger = true) { perform(actions::deleteAccount) }
                is LeagueSheet.Leave -> Confirm(state, stringResource(Res.string.league_group_leave_body), stringResource(Res.string.league_group_leave), close) { perform { actions.leaveGroup(sheet.code) } }
                LeagueSheet.Create -> {
                    var picked by rememberSaveable { mutableIntStateOf(0) }
                    Text(stringResource(Res.string.league_create_body))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        stringArrayResource(Res.array.league_group_names).forEachIndexed { index, name -> FilterChip(index == picked, { picked = index }, { Text(name) }) }
                    }
                    SheetError(state)
                    EditorialPrimaryButton(stringResource(Res.string.league_create), { perform { actions.createGroup(picked) } }, Modifier.fillMaxWidth(), loading = state.busy)
                }
                LeagueSheet.Join -> {
                    var code by rememberSaveable { mutableStateOf("") }
                    OutlinedTextField(code, { code = cleanGroupCode(it) }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(stringResource(Res.string.league_code_label)) },
                        textStyle = MaterialTheme.typography.headlineSmall.copy(textDirection = TextDirection.Ltr, textAlign = TextAlign.Center, letterSpacing = 4.sp),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false))
                    Text(stringResource(Res.string.league_code_privacy), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    SheetError(state)
                    EditorialPrimaryButton(stringResource(Res.string.league_join_group), { perform { actions.joinGroup(code) } }, Modifier.fillMaxWidth(),
                        enabled = code.length == LEAGUE_CODE_LENGTH, loading = state.busy)
                }
            }
        }
    }
}

internal fun cleanGroupCode(text: String) = text.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(LEAGUE_CODE_LENGTH)

@Composable private fun SheetButton(text: String, color: Color = MaterialTheme.colorScheme.primary, enabled: Boolean = true, onClick: () -> Unit) =
    OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled, colors = ButtonDefaults.outlinedButtonColors(contentColor = color)) { Text(text) }

@Composable private fun SheetError(state: LeagueState) {
    state.error?.let { Text(errorText(it), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error) }
}

@Composable private fun Confirm(state: LeagueState, body: String, action: String, close: () -> Unit, danger: Boolean = false, confirm: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Text(body)
    SheetError(state)
    Button(confirm, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !state.busy,
        colors = if (danger) ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError) else ButtonDefaults.buttonColors()) { Text(action) }
    SheetButton(stringResource(Res.string.league_cancel), onClick = close)
}

@Composable internal fun errorText(error: LeagueError) = stringResource(when (error) {
    LeagueError.OFFLINE -> Res.string.league_error_offline
    LeagueError.SIGNED_OUT -> Res.string.league_error_signed_out
    LeagueError.BUSY -> Res.string.league_error_busy
    LeagueError.NO_GROUP -> Res.string.league_error_no_group
    LeagueError.GROUP_FULL -> Res.string.league_error_full
    LeagueError.TOO_MANY_GROUPS -> Res.string.league_error_many
    LeagueError.GOOGLE -> Res.string.league_error_google
    LeagueError.FAILED -> Res.string.league_error_failed
})

/** A new emblem every time, so the change is always visible. */
internal fun randomName(previous: LeagueName? = null) = (previous ?: LeagueName()).copy(
    emblem = (0 until LEAGUE_EMBLEMS).filter { it != previous?.emblem }.random(), color = (0 until LEAGUE_COLORS).random())

private val nameSaver = listSaver<LeagueName, Any?>({ listOf(it.emblem, it.color, it.firstName, it.namePublic) },
    { LeagueName(it[0] as Int, it[1] as Int, it[2] as Int?, it[3] as Boolean) })

@Composable private fun NameStage(name: LeagueName, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().background(StageColor).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        LeagueAvatar(name, 124.dp)
        Text(leagueName(name), Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = Color.White,
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(stringResource(if (name.firstName == null || name.namePublic) Res.string.league_seen_as else Res.string.league_seen_by_friends),
            textAlign = TextAlign.Center, color = StageSoft, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable private fun NamePicker(name: LeagueName, pick: (LeagueName) -> Unit) {
    val category = name.emblem / EMBLEMS_PER_CATEGORY
    val ring = MaterialTheme.colorScheme.primary
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        stringArrayResource(Res.array.league_categories).forEachIndexed { index, title ->
            FilterChip(index == category, { pick(name.copy(emblem = index * EMBLEMS_PER_CATEGORY + name.emblem % EMBLEMS_PER_CATEGORY)) }, { Text(title) })
        }
    }
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        for (emblem in category * EMBLEMS_PER_CATEGORY until (category + 1) * EMBLEMS_PER_CATEGORY) {
            val option = name.copy(emblem = emblem)
            val label = leagueName(option.copy(firstName = null))
            Box(Modifier.weight(1f).clip(MaterialTheme.shapes.medium).then(if (option == name) Modifier.border(2.dp, ring, MaterialTheme.shapes.medium) else Modifier)
                .selectable(option == name, role = Role.RadioButton) { pick(option) }.semantics { contentDescription = label }.padding(vertical = 5.dp),
                contentAlignment = Alignment.Center) { LeagueAvatar(option, 48.dp) }
        }
    }
    val colors = stringArrayResource(Res.array.league_colors)
    Column(Modifier.selectableGroup()) {
        emblemColors.indices.chunked(6).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { color ->
                    val label = colors.getOrNull(color).orEmpty()
                    Box(Modifier.weight(1f).height(48.dp).clip(CircleShape).selectable(color == name.color, role = Role.RadioButton) { pick(name.copy(color = color)) }
                        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(36.dp).then(if (color == name.color) Modifier.border(2.dp, ring, CircleShape) else Modifier).padding(4.dp)
                            .background(Brush.linearGradient(emblemColors[color].toList()), CircleShape))
                    }
                }
            }
        }
    }
}

@Composable private fun FirstNamePicker(name: LeagueName, pick: (LeagueName) -> Unit) {
    val names = stringArrayResource(Res.array.league_first_names)
    var open by rememberSaveable { mutableStateOf(false) }
    var group by rememberSaveable { mutableIntStateOf(firstNameGroups.indexOfFirst { name.firstName != null && name.firstName in it }.coerceAtLeast(0)) }
    OutlinedButton({ open = !open }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(Res.string.league_first_name), Modifier.weight(1f))
        Text(name.firstName?.let(names::getOrNull) ?: stringResource(Res.string.league_no_first_name), fontWeight = FontWeight.Bold)
        Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
    }
    if (open) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            val titles = stringArrayResource(Res.array.league_first_name_groups)
            titles.forEachIndexed { index, title -> SegmentedButton(index == group, { group = index }, SegmentedButtonDefaults.itemShape(index, titles.size), icon = {}) { Text(title) } }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(name.firstName == null, { pick(name.copy(firstName = null, namePublic = false)) }, { Text(stringResource(Res.string.league_no_first_name)) })
            firstNameGroups[group].forEach { index ->
                names.getOrNull(index)?.let { FilterChip(name.firstName == index, { pick(name.copy(firstName = index)) }, { Text(it) }) }
            }
        }
    }
    if (name.firstName != null) Row(Modifier.fillMaxWidth().toggleable(name.namePublic, role = Role.Switch) { pick(name.copy(namePublic = it)) }.heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.league_name_public))
            Text(stringResource(if (name.namePublic) Res.string.league_name_public_on else Res.string.league_name_public_off),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(name.namePublic, null)
    }
}

@Composable
internal fun LeagueJoinContent(busy: Boolean, error: String?, back: () -> Unit, initial: LeagueName = randomName(),
    google: ((LeagueName) -> Unit)? = null, join: (LeagueName) -> Unit) {
    var name by rememberSaveable(stateSaver = nameSaver) { mutableStateOf(initial) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        EditorialTopAppBar(stringResource(Res.string.league_join_title), back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            NameStage(name)
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton({ choosing = !choosing }, Modifier.weight(1f).heightIn(min = 48.dp)) { Text(stringResource(Res.string.league_change_name)) }
                    OutlinedButton({ name = randomName(name) }, Modifier.weight(1f).heightIn(min = 48.dp)) { Text(stringResource(Res.string.league_other_name)) }
                }
                if (choosing) NamePicker(name) { name = it }
                FirstNamePicker(name) { name = it }
                Text(stringResource(Res.string.league_join_heading), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(stringResource(Res.string.league_join_body), color = MaterialTheme.colorScheme.onSurfaceVariant)
                listOf(Res.string.league_privacy_guest, Res.string.league_privacy_name, Res.string.league_privacy_first_name, Res.string.league_privacy_points, Res.string.league_privacy_delete).forEach {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("•")
                        Text(stringResource(it), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                error?.let { Text(it, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error) }
                EditorialPrimaryButton(stringResource(Res.string.league_join_title), { join(name) }, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp), loading = busy)
                FlowRow(horizontalArrangement = Arrangement.Center) {
                    google?.let { TextButton({ it(name) }, Modifier.heightIn(min = 48.dp), enabled = !busy) { Text(stringResource(Res.string.league_sign_in)) } }
                    TextButton(back, Modifier.heightIn(min = 48.dp)) { Text(stringResource(Res.string.league_not_now)) }
                }
            }
        }
    }
}

@Composable
fun LeagueResultScreen(vm: AppViewModel, back: () -> Unit) {
    val league = vm.container.league
    val state by league.state.collectAsState()
    state.league?.takeIf { it.lastWeekFinal }?.let { LaunchedEffect(it.week) { league.resultSeen(it.week) } }
    LeagueResultContent(state, back)
}

@Composable
internal fun LeagueResultContent(state: LeagueState, back: () -> Unit) {
    val league = state.league
    val table = league?.lastWeek.orEmpty()
    val rank = table.indexOfFirst { it.me } + 1
    Column(Modifier.fillMaxSize()) {
        EditorialTopAppBar(stringResource(Res.string.league_result), back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (rank > 0) Column(Modifier.fillMaxWidth().background(StageColor).padding(start = 24.dp, end = 24.dp, top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                LeagueAvatar(table[rank - 1].name, 104.dp)
                Text(stringResource(Res.string.league_result_rank, formatReaderNumber(rank)), color = Color.White, style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(stringResource(Res.string.league_result_of, formatReaderNumber(table.size), formatReaderNumber(table[rank - 1].points)), color = StageSoft, textAlign = TextAlign.Center)
                if (league?.lastWeekFinal == false) Text(stringResource(Res.string.league_result_open), color = StageSoft, style = MaterialTheme.typography.bodySmall)
                Podium(table, Modifier.widthIn(max = 420.dp).padding(top = 16.dp), large = true)
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Points come from this device; the breakdown appears only when it has seen that week.
                state.lastSummary?.takeIf { league != null && it.weekStart == previousWeek(league.week) }?.let { WeekPointsCard(it, stringResource(Res.string.league_your_points)) }
                if (table.size > 3) EditorialCard { Column(Modifier.padding(6.dp)) { table.drop(3).forEachIndexed { index, member -> RankRow(index + 4, member) } } }
            }
        }
        EditorialPrimaryButton(stringResource(Res.string.league_new_week), back, Modifier.fillMaxWidth().padding(16.dp))
    }
}

internal fun previousWeek(week: String) = LocalDate.parse(week).minus(7, DateTimeUnit.DAY).toString()
