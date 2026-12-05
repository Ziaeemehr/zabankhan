package com.ziaee.zabankhan.announcements

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ReleaseAnnouncementPrefsTest {
    @Test fun bundledAnnouncementsHaveUniqueStableIdsAndReleaseLabels() {
        assertEquals(releaseAnnouncements.size, releaseAnnouncements.map { it.id }.toSet().size)
        assertTrue(releaseAnnouncements.all { it.id.isNotBlank() && it.release.isNotBlank() })
    }

    private class Store : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    @Test fun freshAndEmptyCatalogsHaveNoReadIdsAndCatalogAdditionsStayUnread() = runTest {
        val prefs = ReleaseAnnouncementPrefs(Store())
        assertEquals(emptySet(), prefs.readIds.first())
        assertEquals(setOf("release-1"), prefs.unreadIds(listOf("release-1"), emptySet()))
        prefs.markRead(emptySet())
        assertEquals(emptySet(), prefs.unreadIds(emptyList(), emptySet()))
    }

    @Test fun readIdsPersistAndPreserveUnrelatedPreferences() = runTest {
        val store = Store()
        val unrelated = stringSetPreferencesKey("unrelated")
        store.edit { it[unrelated] = setOf("keep") }
        ReleaseAnnouncementPrefs(store).markRead(setOf("release-1"))
        val restored = ReleaseAnnouncementPrefs(store)
        assertEquals(setOf("release-1"), restored.readIds.first())
        assertEquals(setOf("release-2"), restored.unreadIds(listOf("release-1", "release-2"), restored.readIds.first()))
        assertEquals(setOf("keep"), store.data.first()[unrelated])
        restored.markRead(setOf("release-2"))
        restored.markRead(setOf("release-2"))
        assertEquals(setOf("release-1", "release-2"), ReleaseAnnouncementPrefs(store).readIds.first())
    }

    @Test fun persistenceFailuresAndCancellationPropagate() = runTest {
        val failure = IllegalStateException("write failed")
        val store = object : DataStore<Preferences> {
            override val data = MutableStateFlow(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences = throw failure
        }
        assertTrue(assertFailsWith<IllegalStateException> { ReleaseAnnouncementPrefs(store).markRead(setOf("x")) } === failure)

        val cancelled = object : DataStore<Preferences> {
            override val data = MutableStateFlow(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences = throw CancellationException()
        }
        assertFailsWith<CancellationException> { ReleaseAnnouncementPrefs(cancelled).markRead(setOf("x")) }
    }
}
