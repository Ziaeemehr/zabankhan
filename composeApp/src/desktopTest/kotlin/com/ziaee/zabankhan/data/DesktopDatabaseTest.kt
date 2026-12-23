package com.ziaee.zabankhan.data

import java.nio.file.Files
import com.ziaee.zabankhan.sync.library.assertSavedVideoBackupRebase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopDatabaseTest {
    @Test fun opensInTemporaryDirectoryAndPersistsAnInsert() = runTest {
        val directory = Files.createTempDirectory("zabankhan-room-").toFile()
        val path = directory.resolve("test.db").absolutePath
        try {
            val database = desktopDatabase(path)
            try { database.cache().put(CacheEntry("test-key", "test-value")) }
            finally { database.close() }
            val reopened = desktopDatabase(path)
            try { assertEquals("test-value", reopened.cache().get("test-key")) }
            finally { reopened.close() }
        } finally { directory.deleteRecursively() }
        Unit
    }

    @Test fun rebasesBackupPathsFromEveryPlatform() = runTest { assertSavedVideoBackupRebase { desktopDatabase(it) } }

    @Test fun settingsWorkInANewScopeAfterRestoreClosesTheOldOne() = runTest {
        val directory = Files.createTempDirectory("zabankhan-prefs-").toFile()
        val secrets = FileSecretStore(directory.resolve("secrets").toPath())
        fun open(): Pair<SettingsRepository, CoroutineScope> {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            return SettingsRepository(createPrefsStore(directory.resolve("a.preferences_pb").path, scope), scope, secrets) to scope
        }
        try {
            val (before) = open()
            before.setSpeechRate(.75f)
            before.closeForRestore()
            val (after, scope) = open()
            assertEquals(.75f, after.settings.first().speechRate)
            after.setSpeechRate(1.25f)
            assertEquals(1.25f, after.settings.first().speechRate)
            scope.cancel()
        } finally { directory.deleteRecursively() }
    }
}
