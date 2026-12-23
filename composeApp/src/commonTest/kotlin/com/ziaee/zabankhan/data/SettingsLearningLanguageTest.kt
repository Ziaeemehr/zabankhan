package com.ziaee.zabankhan.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.ziaee.zabankhan.lang.DebugPilot
import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.srs.excludeSuspendedLessons
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class SettingsLearningLanguageTest {
    @Test fun restoredMeaningLanguageMustBeSupportedAndDifferentFromLearningLanguage() = runTest {
        for ((learning, meaning, expected) in listOf(
            Triple(Languages.FRENCH.code, "unsupported", Languages.PERSIAN.code),
            Triple(Languages.ENGLISH.code, Languages.ENGLISH.code, Languages.ENGLISH.code),
            Triple(Languages.FRENCH.code, Languages.ENGLISH.code, Languages.ENGLISH.code),
        )) {
            val repository = SettingsRepository(MemoryStore(preferencesOf(
                stringPreferencesKey("learning_lang") to learning,
                stringPreferencesKey("meaning_lang") to meaning,
            )), secrets = FakeSecretStore())
            assertEquals(expected, repository.current().meaningLang)
        }
    }

    @Test fun suspensionPersistsPerDeckAndResumingReturnsTheOriginalScheduledCard() = runTest {
        val store = MemoryStore()
        val repo = SettingsRepository(store, secrets = FakeSecretStore())
        val language = Languages.FRENCH
        val deck = VocabList(id = 7, lang = language.code, name = "Communication", syncId = "communication")
        val otherDeck = deck.copy(id = 8, name = "Other deck", syncId = "other")
        val first = VocabEntry(
            id = 1, lang = language.code, word = "bonjour", meaning = "سلام — Leçon 12", listId = deck.id,
            leitnerBox = 3, nextReviewAtMs = 100L, lastReviewedAtMs = 80L, syncRevision = 5L,
        )
        val next = first.copy(id = 2, meaning = "عصر بخیر — Leçon 13")
        val other = first.copy(id = 3, listId = otherDeck.id)
        val entries = listOf(first, next, other)
        val decks = listOf(deck, otherDeck)
        val restored = SettingsRepository(store, secrets = FakeSecretStore())

        assertEquals(entries, excludeSuspendedLessons(entries, decks, language, repo.current().suspendedReviewLessons))
        repo.setSuspendedReviewLessons(deck.syncId, toSuspend = (1..12).toSet(), toResume = emptySet())
        repo.setSuspendedReviewLessons(otherDeck.syncId, toSuspend = setOf(22), toResume = emptySet())
        assertEquals(listOf(next, other), excludeSuspendedLessons(entries, decks, language, restored.current().suspendedReviewLessons))

        repo.setSuspendedReviewLessons(deck.syncId, toSuspend = emptySet(), toResume = (1..12).toSet())
        val remaining = restored.current().suspendedReviewLessons
        assertEquals(mapOf(otherDeck.syncId to setOf(22)), remaining)
        assertEquals(entries, excludeSuspendedLessons(entries, decks, language, remaining))
    }

    private class MemoryStore(initial: Preferences = emptyPreferences()) : DataStore<Preferences> {
        override val data = MutableStateFlow(initial)
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    @Test fun restoredEnglishLearningLanguageFallsBackToFrenchWithoutDeletingEnglishPreferences() = runTest {
        val store = MemoryStore(preferencesOf(
            stringPreferencesKey("learning_lang") to Languages.ENGLISH.code,
            stringPreferencesKey("learning_langs") to "${Languages.FRENCH.code},${Languages.ENGLISH.code}",
        ))
        val repository = SettingsRepository(store,
            secrets = FakeSecretStore())
        assertEquals(Languages.FRENCH.code, repository.current().learningLang)
        assertEquals(listOf(Languages.FRENCH.code), repository.current().learningLangs)
        assertEquals(Languages.ENGLISH.code, store.data.value[stringPreferencesKey("learning_lang")])
        assertEquals("fr,en", store.data.value[stringPreferencesKey("learning_langs")])
    }

    @Test fun englishLearningCannotBeAddedOrSelectedWhileTemporarilyDisabled() = runTest {
        val repository = SettingsRepository(MemoryStore(), secrets = FakeSecretStore())
        assertFailsWith<IllegalArgumentException> { repository.addLearningLang(Languages.ENGLISH.code) }
        assertFailsWith<IllegalArgumentException> { repository.setLearningLang(Languages.ENGLISH.code) }
    }

    @Test fun englishRemainsAvailableAsMeaningLanguageForFrench() = runTest {
        val repository = SettingsRepository(MemoryStore(preferencesOf(
            stringPreferencesKey("learning_lang") to Languages.FRENCH.code,
            stringPreferencesKey("meaning_lang") to Languages.ENGLISH.code,
        )), secrets = FakeSecretStore())
        assertEquals(Languages.ENGLISH.code, repository.current().meaningLang)
    }

    @Test fun restoredPersianWithEnglishPreferencesReturnsToFrench() = runTest {
        val repository = SettingsRepository(MemoryStore(preferencesOf(
            stringPreferencesKey("learning_lang") to Languages.PERSIAN.code,
            stringPreferencesKey("learning_langs") to "${Languages.PERSIAN.code},${Languages.ENGLISH.code}",
        )), secrets = FakeSecretStore())
        assertEquals(Languages.FRENCH.code, repository.current().learningLang)
        assertEquals(listOf(Languages.FRENCH.code), repository.current().learningLangs)
    }

    @Test fun restoredPersianOnlyPreferencesReturnToOnboarding() = runTest {
        val repository = SettingsRepository(MemoryStore(preferencesOf(
            stringPreferencesKey("learning_lang") to Languages.PERSIAN.code,
            stringPreferencesKey("learning_langs") to Languages.PERSIAN.code,
        )), secrets = FakeSecretStore())
        assertNull(repository.current().learningLang)
        assertTrue(repository.current().learningLangs.isEmpty())
    }

    @Test fun frenchDictionaryMeaningLanguageSurvivesSettingsReload() = runTest {
        val store = MemoryStore()
        SettingsRepository(store, secrets = FakeSecretStore()).setDictionaryMeaningLang(Languages.FRENCH.code)
        assertEquals(Languages.FRENCH.code, SettingsRepository(store, secrets = FakeSecretStore()).current().dictionaryMeaningLang)
    }

    @Test fun persianCannotBeAddedOrActivatedAsLearningLanguage() = runTest {
        val repository = SettingsRepository(MemoryStore(), secrets = FakeSecretStore())
        assertFailsWith<IllegalArgumentException> { repository.addLearningLang(Languages.PERSIAN.code) }
        assertFailsWith<IllegalArgumentException> { repository.setLearningLang(Languages.PERSIAN.code) }
        repository.addLearningLang(Languages.FRENCH.code)
        assertEquals(Languages.FRENCH.code, repository.current().learningLang)
    }

    @Test fun freshInstallStillRequiresOnboarding() = runTest {
        val repository = SettingsRepository(MemoryStore(), secrets = FakeSecretStore())
        assertNull(repository.current().learningLang)
        assertTrue(repository.current().learningLangs.isEmpty())
    }

    @Test fun englishContentRemainsSupportedWhileLearningChoiceIsDisabled() {
        assertTrue(Languages.ENGLISH in Languages.learnable)
        assertFalse(Languages.ENGLISH in Languages.enabledLearning)
        assertEquals(listOf(Languages.FRENCH), Languages.enabledLearning)
    }

    @Test fun restoredGermanLearningLanguageFallsBackAndCanBeRestoredInDebug() = runTest {
        val oldGermanEnabled = DebugPilot.germanEnabled
        val activeKey = stringPreferencesKey("learning_lang")
        val listKey = stringPreferencesKey("learning_langs")
        val german = Languages.GERMAN.code
        val french = Languages.FRENCH.code
        val store = MemoryStore(preferencesOf(activeKey to german, listKey to german))
        val repo = SettingsRepository(store, secrets = FakeSecretStore())
        try {
            DebugPilot.germanEnabled = false
            assertEquals(french, repo.current().learningLang)
            assertEquals(listOf(french), repo.current().learningLangs)
            assertFailsWith<IllegalArgumentException> { repo.addLearningLang(german) }
            assertFailsWith<IllegalArgumentException> { repo.setLearningLang(german) }
            assertEquals(german, store.data.value[activeKey])
            assertEquals(german, store.data.value[listKey])

            DebugPilot.germanEnabled = true
            assertEquals(german, repo.current().learningLang)
            assertEquals(listOf(german), repo.current().learningLangs)
        } finally {
            DebugPilot.germanEnabled = oldGermanEnabled
        }
    }

}
