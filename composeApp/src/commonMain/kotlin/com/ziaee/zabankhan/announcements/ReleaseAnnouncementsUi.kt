package com.ziaee.zabankhan.announcements

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ziaee.zabankhan.app.AppViewModel
import com.ziaee.zabankhan.resources.*
import com.ziaee.zabankhan.ui.EditorialCard
import com.ziaee.zabankhan.ui.EditorialTopAppBar
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun HomeReleaseAnnouncement(vm: AppViewModel, onOpen: () -> Unit) {
    val prefs = vm.container.settings.releaseAnnouncements
    val read by remember(prefs) { prefs.readIds.map<Set<String>, Set<String>?> { it }.catch { emit(null) } }.collectAsState(initial = null)
    val unread = read?.let { prefs.unreadIds(releaseAnnouncements.map { item -> item.id }, it) }.orEmpty()
    val announcement = releaseAnnouncements.firstOrNull { it.id in unread } ?: return
    EditorialCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(announcement.release, style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(stringResource(announcement.title), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium)
                Text(stringResource(announcement.body), style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                TextButton(onClick = onOpen, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text(stringResource(Res.string.release_announcements_open))
                }
            }
            IconButton(onClick = { vm.action { prefs.markRead(setOf(announcement.id)) } }) {
                Icon(Icons.Default.Close, contentDescription = stringResource(Res.string.release_announcement_dismiss))
            }
        }
    }
}

@Composable
internal fun ReleaseAnnouncementsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val prefs = vm.container.settings.releaseAnnouncements
    LaunchedEffect(prefs) { vm.action { prefs.markRead(releaseAnnouncements.map { it.id }.toSet()) } }
    Scaffold(topBar = { EditorialTopAppBar(stringResource(Res.string.release_announcements_title), back = onBack, backLabel = stringResource(Res.string.accessibility_back)) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(releaseAnnouncements, key = { it.id }) { announcement ->
                EditorialCard {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(announcement.release, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(stringResource(announcement.title), Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(announcement.body), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
