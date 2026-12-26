package com.ziaee.zabankhan.learning

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodedPath
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import okio.ByteString.Companion.toByteString
import okio.FileSystem

class LearningPackRepositoryTest {
    internal class MemoryStorage : LearningPackStorage {
        val files = mutableMapOf<String, ByteArray>()
        override fun exists(path: String) = path in files
        override fun read(path: String) = files.getValue(path)
        override fun write(path: String, bytes: ByteArray) { files[path] = bytes }
        override fun move(source: String, target: String) { files[target] = files.getValue(source); files.remove(source) }
        override fun delete(path: String) { files.remove(path) }
        override fun list() = files.keys.toList()
    }

    private suspend fun sample() = loadDialogueBundle({ readDialoguePreviewFixture(it) })

    @Test fun shaMismatchIsRejected() = runTest {
        val bundle = sample()
        val payload = Json.encodeToString(LearningPackBody(
            bundle.units.map { LearningPackUnit(it.id, it.level, it.titleFr, it.titleFa, it.order, it.cover) }, bundle.lessons,
        )).encodeToByteArray()
        val storage = MemoryStorage()
        storage.write("a1-v1.json", payload)
        val entry = LearningPackEntry("A1", 1, "packs/a1-v1.json", "0".repeat(64), payload.size.toLong(), bundle.units.size, bundle.lessons.size, language = "fr")
        assertFailsWith<IllegalArgumentException> { verifiedLearningPack(payload, entry) }
        assertEquals(bundle.lessons.size, decodeInstalledLearningPack("fr", "A1", storage)?.lessons?.size)
    }

    // Published packs keep each unit's source `file` path; strict decoding must still accept them.
    @Test fun packWithUnitFileKeyVerifies() = runTest {
        val bundle = sample()
        val payload = Json.encodeToString(LearningPackBody(
            bundle.units.map { LearningPackUnit(it.id, it.level, it.titleFr, it.titleFa, it.order, it.cover, file = "a1/${it.id}.json") }, bundle.lessons,
        )).encodeToByteArray()
        val entry = LearningPackEntry("A1", 2, "packs/a1-v2.json", payload.toByteString().sha256().hex(), payload.size.toLong(), bundle.units.size, bundle.lessons.size, language = "fr")
        assertEquals(bundle.lessons.size, verifiedLearningPack(payload, entry).lessons.size)
        assertFailsWith<IllegalArgumentException> { verifiedLearningPack(payload, entry.copy(language = "en")) }
    }

    @Test fun installedPackIsPreferredOverBundled() = runTest {
        val bundled = sample()
        val installed = bundled.copy(lessons = bundled.lessons.map { it.copy(titleFr = "installed") })
        val storage = MemoryStorage()
        storage.write("a1-v1.json", Json.encodeToString(LearningPackBody(
            installed.units.map { LearningPackUnit(it.id, it.level, it.titleFr, it.titleFa, it.order, it.cover) }, installed.lessons,
        )).encodeToByteArray())
        assertEquals("installed", chooseDialogueBundle(decodeInstalledLearningPack("fr", "A1", storage), bundled).lessons.first().titleFr)
    }

    @Test fun legacyFrenchInstallationIsReadableAndLanguageQualifiedFilesTakePrecedence() = runTest {
        val bundle = sample()
        val storage = MemoryStorage()
        fun pack(language: String, title: String) = Json.encodeToString(LearningPackBody(
            bundle.units.map { LearningPackUnit(it.id, it.level, it.titleFr, it.titleFa, it.order, it.cover) },
            bundle.lessons.map { it.copy(targetLanguage = language, titleFr = title) },
        )).replace("\"targetLanguage\":\"fr\"", "\"targetLanguage\":\"$language\"").encodeToByteArray()
        storage.write("a1-v7.json", pack("fr", "legacy"))
        storage.write("a1-v7.json.audio", byteArrayOf())
        val http = HttpClient(MockEngine { error("An installed pack needs no network request") })
        val repository = LearningPackRepository(http, storage, FileSystem.SYSTEM_TEMPORARY_DIRECTORY)
        try {
            assertEquals(LearningLevelInstallation(7, true), repository.installation("fr", "A1"))
            assertEquals("legacy", repository.readInstalled("fr", "A1")?.lessons?.first()?.titleFr)
            assertNull(repository.installation("en", "A1"))
            assertNull(repository.readInstalled("en", "A1"))

            storage.write("fr-a1-v7.json", pack("fr", "current"))
            storage.write("en-a1-v4.json", pack("en", "English"))
            assertEquals("current", repository.readInstalled("fr", "A1")?.lessons?.first()?.titleFr)
            assertEquals("English", repository.readInstalled("en", "A1")?.lessons?.first()?.titleFr)
            assertEquals(LearningLevelInstallation(4, false), repository.installation("en", "A1"))
        } finally {
            http.close()
        }
    }

    @Test fun catalogRequiresLanguageAndAndSelectsNewestEntryForLanguageAndLevel() {
        val catalog = strictJson.decodeFromString<LearningPackCatalog>(
            """{"schemaVersion":1,"packs":[
                {"language":"fr","level":"A1","version":1,"file":"a1.json","sha256":"${"a".repeat(64)}","bytes":100,"units":1,"lessons":1},
                {"language":"en","level":"A1","version":3,"file":"en-a1.json","sha256":"${"b".repeat(64)}","bytes":200,"units":1,"lessons":1,"audioBytes":3000000000}
            ]}""",
        )
        assertEquals(listOf("fr", "en"), catalog.packs.map { it.language })
        assertEquals(listOf(0L, 3_000_000_000L), catalog.packs.map { it.audioBytes })
        assertEquals(1, catalog.newestFor("fr", "a1")?.version)
        assertEquals(3, catalog.newestFor("en", "A1")?.version)
        assertNull(catalog.newestFor("en", "A2"))
        assertNull(catalog.newestFor("fa", "A1"))
    }

    @Test fun downloadLevelUsesNewestPackAndCanRetryAudioThenDelete() = runTest {
        val bundled = sample()
        val lesson = bundled.lessons.first().copy(titleFr = "installed")
        val unit = bundled.units.first { it.id == lesson.unitId }
        val payload = Json.encodeToString(LearningPackBody(
            listOf(LearningPackUnit(unit.id, unit.level, unit.titleFr, unit.titleFa, unit.order)),
            listOf(lesson),
        )).encodeToByteArray()
        val latest = LearningPackEntry("A1", 3, "packs/a1-v3.json", payload.toByteString().sha256().hex(), payload.size.toLong(), 1, 1, language = "fr")
        val older = latest.copy(version = 1, file = "packs/a1-v1.json")
        val unrelated = latest.copy(level = "A2", version = 10, file = "packs/a2-v10.json")
        val english = latest.copy(language = "en", version = 9, file = "packs/en-a1-v9.json")
        val catalog = LearningPackCatalog(1, listOf(latest, unrelated, english, older))
        val audio = byteArrayOf(1, 2, 3)
        val turn = lesson.turns.first()
        val file = "${unit.id}/${turn.id}.mp3"
        val manifest = """{"level":"A1","clips":[{"lesson":"${lesson.id}","turn":"${turn.id}","unit":"${unit.id}","file":"$file","bytes":3,"sha256":"${audio.toByteString().sha256().hex()}"}]}"""
        var clipReady = false
        val requests = mutableListOf<String>()
        val http = HttpClient(MockEngine { request ->
            val path = request.url.encodedPath.removePrefix("/zabankhan-learn/")
            requests += path
            when (path) {
                "catalog.json" -> respond(Json.encodeToString(catalog))
                latest.file -> respond(payload)
                "audio/fr/a1/manifest.json" -> respond("", HttpStatusCode.NotFound)
                "audio/a1/manifest.json" -> respond(manifest)
                "audio/a1/$file" -> if (clipReady) respond(audio) else respond("", HttpStatusCode.ServiceUnavailable)
                else -> error("Unexpected request: $path")
            }
        })
        val fs = FileSystem.SYSTEM
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "level-audio-${Random.nextLong()}"
        val storage = MemoryStorage()
        storage.write("a1-v1.json", payload)
        storage.write("a1-v1.json.audio", byteArrayOf())
        storage.write("a2-v10.json", payload)
        storage.write("en-a1-v9.json", payload)
        val repository = LearningPackRepository(http, storage, root, englishCatalog = { null })
        try {
            assertEquals(catalog, repository.fetchCatalog("fr"))
            assertEquals(listOf("catalog.json"), requests)
            assertNull(repository.installation("fr", "B1"))
            assertFalse(fs.exists(root))

            assertFailsWith<IllegalStateException> { repository.downloadLevel("fr", "A1") }
            assertEquals(LearningLevelInstallation(3, false), repository.installation("fr", "A1"))
            assertEquals("installed", repository.readInstalled("fr", "A1")?.lessons?.single()?.titleFr)

            clipReady = true
            val progress = mutableListOf<Float>()
            repository.downloadLevel("fr", "A1", catalog) { progress += it }
            assertEquals(LearningLevelInstallation(3, true), repository.installation("fr", "A1"))
            assertEquals(listOf(0f, 1f), progress)
            val frenchAudio = root / ".levels" / "fr" / "a1" / lesson.id / "${turn.id}.mp3"
            val englishAudio = root / ".levels" / "en" / "a1" / lesson.id / "${turn.id}.mp3"
            val legacyAudio = root / lesson.id / "${turn.id}.mp3"
            assertTrue(fs.exists(frenchAudio))
            for (path in listOf(englishAudio, legacyAudio)) {
                fs.createDirectories(requireNotNull(path.parent))
                fs.write(path) { write(audio) }
            }
            assertTrue(storage.exists("fr-a1-v3.json"))
            assertEquals(
                listOf("catalog.json", "catalog.json", latest.file, "audio/fr/a1/manifest.json", "audio/a1/manifest.json", "audio/a1/$file",
                    "audio/fr/a1/manifest.json", "audio/a1/manifest.json", "audio/a1/$file"),
                requests,
            )

            repository.deleteLevel("fr", "A1")
            assertEquals(setOf("a2-v10.json", "en-a1-v9.json"), storage.list().toSet())
            assertFalse(fs.exists(frenchAudio))
            assertFalse(fs.exists(legacyAudio))
            assertTrue(fs.exists(englishAudio))
            assertNull(repository.installation("fr", "A1"))
            assertEquals(bundled, chooseDialogueBundle(repository.readInstalled("fr", "A1"), bundled))
        } finally {
            http.close()
            fs.deleteRecursively(root)
        }
    }

    @Test fun levelPicturesAreRetriedRefreshedByANewVersionAndDeletedWithTheLevel() = runTest {
        val bundled = sample()
        val cover = "images/fr/a1/test.webp"
        val second = "images/fr/a1/test-2.webp"
        val lesson = bundled.lessons.first().let { it.copy(cover = cover, turns = it.turns.mapIndexed { i, t -> t.copy(image = second.takeIf { i == 3 }) }) }
        val unit = bundled.units.first { it.id == lesson.unitId }
        val payload = Json.encodeToString(LearningPackBody(
            listOf(LearningPackUnit(unit.id, unit.level, unit.titleFr, unit.titleFa, unit.order, cover = "cafe")), listOf(lesson),
        )).encodeToByteArray()
        fun catalog(version: Int) = LearningPackCatalog(1, listOf(
            LearningPackEntry("A1", version, "packs/a1.json", payload.toByteString().sha256().hex(), payload.size.toLong(), 1, 1, language = "fr"),
        ))
        val http = HttpClient(MockEngine { request ->
            respond(if (request.url.encodedPath.endsWith("manifest.json")) """{"level":"A1","clips":[]}""".encodeToByteArray() else payload)
        })
        val storage = MemoryStorage()
        val fetched = mutableListOf<String>()
        val deleted = mutableListOf<String>()
        var online = false
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "level-images-${Random.nextLong()}"
        val repository = LearningPackRepository(http, storage, root, englishCatalog = { null },
            fetchImage = { fetched += it; online || it == cover }, deleteImage = { deleted += it })
        try {
            repository.downloadLevel("fr", "A1", catalog(1))
            assertEquals(listOf(cover, second), fetched)
            assertEquals(emptyList(), deleted)
            assertEquals(LearningLevelInstallation(1, true), repository.installation("fr", "A1"))
            assertFalse(storage.exists("fr-a1-v1.json.images"))

            online = true
            repository.completeImages("fr", "A1")
            assertTrue(storage.exists("fr-a1-v1.json.images"))
            fetched.clear()
            repository.completeImages("fr", "A1")
            repository.completeImages("fr", "A2")
            assertEquals(emptyList(), fetched)

            repository.downloadLevel("fr", "A1", catalog(2))
            assertEquals(listOf(cover, second), deleted) // the old pictures go first, so a failed fetch cannot leave one behind
            assertEquals(listOf(cover, second), fetched)
            deleted.clear()

            repository.deleteLevel("fr", "A1")
            assertEquals(listOf(cover, second), deleted)
            assertEquals(emptyList(), storage.list())
        } finally {
            http.close()
            FileSystem.SYSTEM.deleteRecursively(root)
        }
    }
}
