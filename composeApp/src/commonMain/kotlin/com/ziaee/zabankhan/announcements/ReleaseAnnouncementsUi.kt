package com.ziaee.zabankhan.announcements

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
import com.ziaee.zabankhan.ui.IconButton
import com.ziaee.zabankhan.ui.Icon

@Composable
internal fun HomeReleaseAnnouncement(vm: AppViewModel, onOpen: () -> Unit) {
    val prefs = vm.container.settings.releaseAnnouncements
    val read by remember(prefs) { prefs.readIds.map<Set<String>, Set<String>?> { it }.catch { emit(null) } }.collectAsState(initial = null)
    val unread = read?.let { prefs.unreadIds(releaseAnnouncements.map { item -> item.id }, it) }.orEmpty()
    val announcement = releaseAnnouncements.firstOrNull { it.id in unread } ?: return
    val c = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(16.dp), color = c.surface,
        border = BorderStroke(1.dp, Brush.horizontalGradient(listOf(c.primary, c.tertiary)))) {
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(listOf(c.primary, c.tertiary))), contentAlignment = Alignment.Center) {
                Icon(announcement.icon, null, Modifier.size(22.dp), tint = c.onPrimary)
            }
            Column(Modifier.weight(1f)) {
                Text(announcement.release, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(announcement.title), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onOpen) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(Res.string.release_announcements_open))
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
    val deleted by prefs.deletedIds.collectAsState(initial = emptySet())
    val visible = releaseAnnouncements.filter { it.id !in deleted }
    LaunchedEffect(prefs) { vm.action { prefs.markRead(releaseAnnouncements.map { it.id }.toSet()) } }
    Scaffold(topBar = { EditorialTopAppBar(stringResource(Res.string.release_announcements_title), back = onBack, backLabel = stringResource(Res.string.accessibility_back)) }) { padding ->
        if (visible.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding).padding(32.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(Res.string.release_announcements_empty), style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(visible, key = { it.id }) { announcement ->
                val c = MaterialTheme.colorScheme
                ElevatedCard(shape = RoundedCornerShape(20.dp), colors = CardDefaults.elevatedCardColors(containerColor = c.surface)) {
                    Box(Modifier.fillMaxWidth().height(120.dp)
                        .background(Brush.linearGradient(listOf(c.primaryContainer, c.tertiaryContainer)))) {
                        Icon(announcement.icon, null, Modifier.align(Alignment.CenterEnd).padding(end = 12.dp).size(110.dp)
                            .alpha(0.18f), tint = c.onPrimaryContainer)
                        Box(Modifier.align(Alignment.CenterStart).padding(start = 20.dp).size(64.dp).clip(CircleShape)
                            .background(Brush.linearGradient(listOf(c.primary, c.tertiary))), contentAlignment = Alignment.Center) {
                            Icon(announcement.icon, null, Modifier.size(34.dp), tint = c.onPrimary)
                        }
                        Surface(Modifier.align(Alignment.TopEnd).padding(12.dp), shape = RoundedCornerShape(50), color = c.primary) {
                            Text(announcement.release, Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                                style = MaterialTheme.typography.labelMedium, color = c.onPrimary)
                        }
                    }
                    Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(announcement.title), Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleLarge, color = c.primary)
                        Box(Modifier.width(48.dp).height(3.dp).clip(RoundedCornerShape(2.dp))
                            .background(Brush.horizontalGradient(listOf(c.primary, c.tertiary))))
                        Text(stringResource(announcement.body), style = MaterialTheme.typography.bodyMedium.copy(
                            lineHeight = MaterialTheme.typography.bodyMedium.lineHeight * 1.25f))
                        TextButton(
                            onClick = { vm.action { prefs.delete(announcement.id) } },
                            modifier = Modifier.align(Alignment.End),
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            Icon(Icons.Default.Delete, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(Res.string.release_announcement_delete))
                        }
                    }
                }
            }
        }
    }
}
