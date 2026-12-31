package com.ziaee.zabankhan.announcements

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.ziaee.zabankhan.resources.Res
import com.ziaee.zabankhan.resources.release_announcement_240_body
import com.ziaee.zabankhan.resources.release_announcement_240_title
import com.ziaee.zabankhan.resources.release_announcement_230_body
import com.ziaee.zabankhan.resources.release_announcement_230_title
import com.ziaee.zabankhan.resources.release_announcement_220_body
import com.ziaee.zabankhan.resources.release_announcement_220_title
import com.ziaee.zabankhan.resources.release_announcement_210_body
import com.ziaee.zabankhan.resources.release_announcement_210_title
import com.ziaee.zabankhan.resources.release_announcement_200_body
import com.ziaee.zabankhan.resources.release_announcement_200_title
import com.ziaee.zabankhan.resources.release_announcement_190_body
import com.ziaee.zabankhan.resources.release_announcement_190_title
import com.ziaee.zabankhan.resources.release_announcement_180_body
import com.ziaee.zabankhan.resources.release_announcement_180_title
import com.ziaee.zabankhan.resources.release_announcement_170_body
import com.ziaee.zabankhan.resources.release_announcement_170_title
import com.ziaee.zabankhan.resources.release_announcement_160_body
import com.ziaee.zabankhan.resources.release_announcement_160_title
import com.ziaee.zabankhan.resources.release_announcement_first_body
import com.ziaee.zabankhan.resources.release_announcement_first_title
import org.jetbrains.compose.resources.StringResource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Image
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal data class ReleaseAnnouncement(val id: String, val release: String, val title: StringResource, val body: StringResource, val icon: ImageVector = Icons.Default.Campaign)

internal val releaseAnnouncements = listOf(
    ReleaseAnnouncement("release-2.4.0-dictation-shadowing", "2.4.0", Res.string.release_announcement_240_title, Res.string.release_announcement_240_body),
    ReleaseAnnouncement("release-2.3.0-league-dictation", "2.3.0", Res.string.release_announcement_230_title, Res.string.release_announcement_230_body),
    ReleaseAnnouncement("release-2.2.0-italian-russian", "2.2.0", Res.string.release_announcement_220_title, Res.string.release_announcement_220_body),
    ReleaseAnnouncement("release-2.1.0-sync-spanish", "2.1.0", Res.string.release_announcement_210_title, Res.string.release_announcement_210_body),
    ReleaseAnnouncement("release-2.0.0-desktop-german", "2.0.0", Res.string.release_announcement_200_title, Res.string.release_announcement_200_body),
    ReleaseAnnouncement("release-1.9.0-interactive-lessons", "1.9.0", Res.string.release_announcement_190_title, Res.string.release_announcement_190_body),
    ReleaseAnnouncement("release-1.8.0-english", "1.8.0", Res.string.release_announcement_180_title, Res.string.release_announcement_180_body),
    ReleaseAnnouncement("release-1.7.0-anki-import", "1.7.0", Res.string.release_announcement_170_title, Res.string.release_announcement_170_body),
    ReleaseAnnouncement("release-1.6.0-card-images", "1.6.0", Res.string.release_announcement_160_title, Res.string.release_announcement_160_body, Icons.Default.Image),
    ReleaseAnnouncement("announcements-section-2026-12", "1.5.0", Res.string.release_announcement_first_title, Res.string.release_announcement_first_body),
)

internal class ReleaseAnnouncementPrefs(private val store: DataStore<Preferences>) {
    val readIds: Flow<Set<String>> = store.data.map { it[readIdsKey].orEmpty() }.distinctUntilChanged()
    fun unreadIds(catalogIds: List<String>, read: Set<String>): Set<String> = catalogIds.toSet() - read

    suspend fun markRead(ids: Set<String>) {
        if (ids.isEmpty()) return
        store.edit { prefs -> prefs[readIdsKey] = prefs[readIdsKey].orEmpty() + ids }
    }

    val deletedIds: Flow<Set<String>> = store.data.map { it[deletedIdsKey].orEmpty() }.distinctUntilChanged()

    suspend fun delete(id: String) {
        store.edit { prefs ->
            prefs[deletedIdsKey] = prefs[deletedIdsKey].orEmpty() + id
            prefs[readIdsKey] = prefs[readIdsKey].orEmpty() + id
        }
    }

    companion object {
        private val readIdsKey = stringSetPreferencesKey("release_announcement_read_ids")
        private val deletedIdsKey = stringSetPreferencesKey("release_announcement_deleted_ids")
    }
}
