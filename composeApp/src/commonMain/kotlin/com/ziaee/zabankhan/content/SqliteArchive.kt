package com.ziaee.zabankhan.content

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath

/** Opens SQLite bytes from an archive through a temporary, read-only database file. */
internal inline fun <T> withReadOnlySqlite(bytes: ByteArray, path: Path, block: (SQLiteConnection) -> T): T {
    require(bytes.size >= 100 && bytes.copyOfRange(0, 16).decodeToString() == "SQLite format 3\u0000") {
        "Invalid SQLite database"
    }
    val fs = FileSystem.SYSTEM
    fs.createDirectories(path.parent!!)
    try {
        fs.write(path) { write(bytes) }
        return BundledSQLiteDriver().open(path.toString(), 0x1).use(block)
    } finally {
        fs.delete(path, mustExist = false)
        listOf("-wal", "-shm", "-journal").forEach { suffix ->
            fs.delete(path.parent!! / (path.name + suffix), mustExist = false)
        }
    }
}

internal fun temporarySqlitePath(directory: String, name: String): Path =
    "$directory/$name-${kotlin.random.Random.nextLong().toULong()}.db".toPath()
