package com.ziaee.zabankhan.content

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import okio.FileSystem

class AnkiPackageTest {
    @Test fun `collection preference is modern then legacy`() {
        val entries = mapOf(
            "collection.anki2" to byteArrayOf(1),
            "collection.anki21" to byteArrayOf(2),
            "collection.anki21b" to byteArrayOf(3),
        )
        assertEquals("collection.anki21b", selectAnkiCollection(entries).first)
        assertEquals("collection.anki21", selectAnkiCollection(entries - "collection.anki21b").first)
        assertEquals("collection.anki2", selectAnkiCollection(entries - "collection.anki21b" - "collection.anki21").first)
        assertFailsWith<IllegalStateException> { selectAnkiCollection(emptyMap()) }
    }

    @Test fun `update notice is recognized as an Anki stub`() {
        assertEquals(true, isAnkiUpdateStub("Please update to the latest Anki version, then import again"))
        assertEquals(false, isAnkiUpdateStub("Un vrai mot"))
    }

    @Test fun `rejects the legacy collection update stub`() {
        BundledSQLiteDriver().open(":memory:").use { db ->
            createCollection(db, modern = false, fields = "Please update to the latest Anki version\u001f")
            db.prepare("INSERT INTO col VALUES (1000, '{}')").use { it.step() }
            assertFailsWith<IllegalArgumentException> { readAnkiCollection(db, nowMs = 1_000_000L) }
        }
    }

    @Test fun `reads joined cards from legacy deck json`() {
        BundledSQLiteDriver().open(":memory:").use { db ->
            createCollection(db, modern = false)
            db.prepare("INSERT INTO col VALUES (1000, '{\"4\":{\"name\":\"Parent::Child\"}}')").use { it.step() }
            val export = readAnkiCollection(db, nowMs = 1000_000L + 3 * 86_400_000L)
            assertEquals(3, export.todayDay)
            assertEquals("Parent::Child", export.cards.single().deck)
            assertEquals("mot", export.cards.single().front)
            assertEquals("meaning<br>example", export.cards.single().back)
            assertEquals(2, export.cards.single().type)
            assertEquals(5, export.cards.single().interval)
        }
    }

    @Test fun `reads modern deck table and level separator`() {
        BundledSQLiteDriver().open(":memory:").use { db ->
            createCollection(db, modern = true)
            db.prepare("INSERT INTO col VALUES (1000, '{}')").use { it.step() }
            db.prepare("INSERT INTO decks VALUES (4, 'Parent\u001fChild')").use { it.step() }
            val export = readAnkiCollection(db, nowMs = 1000_000L)
            assertEquals("Parent::Child", export.cards.single().deck)
        }
    }

    @Test fun `legacy media uses the filename from the package map`() {
        val fs = FileSystem.SYSTEM
        val directory = FileSystem.SYSTEM_TEMPORARY_DIRECTORY.toString()
        val path = temporarySqlitePath(directory, "anki-media-test")
        try {
            BundledSQLiteDriver().open(path.toString()).use { db ->
                createCollection(db, modern = false, fields = "mot<img src=\"image.png\">\u001fmeaning")
                db.prepare("INSERT INTO col VALUES (1000, '{}')").use { it.step() }
            }
            val image = byteArrayOf(1, 2, 3)
            val packageBytes = ZipArchive.writeStored(
                mapOf(
                    "collection.anki2" to fs.read(path) { readByteArray() },
                    "media" to """{"0":"image.png"}""".encodeToByteArray(),
                    "0" to image,
                ),
            )
            val parsed = readAnkiPackage(packageBytes, 1_000_000L, directory)
            val name = requireNotNull(firstAnkiImage(parsed.export.cards.single().front))
            assertContentEquals(image, parsed.images.getValue(name))
        } finally {
            fs.delete(path, mustExist = false)
        }
    }

    private fun createCollection(
        db: androidx.sqlite.SQLiteConnection,
        modern: Boolean,
        fields: String = "mot\u001fmeaning\u001fexample",
    ) {
        listOf(
            "CREATE TABLE col (crt INTEGER, decks TEXT)",
            "CREATE TABLE notes (id INTEGER PRIMARY KEY, flds TEXT)",
            "CREATE TABLE cards (id INTEGER PRIMARY KEY, nid INTEGER, did INTEGER, type INTEGER, ivl INTEGER, due INTEGER, reps INTEGER, lapses INTEGER)",
        ).forEach { sql -> db.prepare(sql).use { it.step() } }
        if (modern) db.prepare("CREATE TABLE decks (id INTEGER, name TEXT)").use { it.step() }
        val escapedFields = fields.replace("'", "''")
        db.prepare("INSERT INTO notes VALUES (11, '$escapedFields')").use { it.step() }
        db.prepare("INSERT INTO cards VALUES (1, 11, 4, 2, 5, 12, 3, 1)").use { it.step() }
    }
}
