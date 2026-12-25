package com.ziaee.zabankhan.backup

import com.ziaee.zabankhan.data.desktopDatabase
import java.nio.file.Files
import kotlin.test.Test
import kotlinx.coroutines.test.runTest

class BackupSchemaTest {
    /** Restore refused every backup of a database newer than the version named in the backup code. */
    @Test fun aBackupOfTheCurrentDatabaseCanBeRestored() = runTest {
        val directory = Files.createTempDirectory("zabankhan-schema-").toFile()
        System.setProperty("zabankhan.home", directory.absolutePath)
        val file = directory.resolve("app.db")
        try {
            val db = desktopDatabase(file.absolutePath)
            try { db.vocab().getAll("fr") } finally { db.close() }
            val bytes = file.readBytes()
            validateDatabaseHeader(bytes, BACKUP_SCHEMA_VERSION)
            // Versions 1.9.0 to 2.1.1 wrote 11 into the manifest of a version 14 database.
            validateDatabaseHeader(bytes, 11)
        } finally { directory.deleteRecursively() }
    }
}
