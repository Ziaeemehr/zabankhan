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
    private class MemoryStorage : LearningPackStorage {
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
        val entry = LearningPackEntry("A1", 1, "packs/a1-v1.json", "0".repeat(64), payload.size.toLong(), bundle.units.size, bundle.lessons.size)
        assertFailsWith<IllegalArgumentException> { verifiedLearningPack(payload, entry) }
        assertEquals(bundle.lessons.size, decodeInstalledLearningPack("A1", storage)?.lessons?.size)
    }

    // Published packs keep each unit's source `file` path; strict decoding must still accept them.
    @Test fun packWithUnitFileKeyVerifies() = runTest {
        val bundle = sample()
        val payload = Json.encodeToString(LearningPackBody(
            bundle.units.map { LearningPackUnit(it.id, it.level, it.titleFr, it.titleFa, it.order, it.cover, file = "a1/${it.id}.json") }, bundle.lessons,
        )).encodeToByteArray()
        val entry = LearningPackEntry("A1", 2, "packs/a1-v2.json", payload.toByteString().sha256().hex(), payload.size.toLong(), bundle.units.size, bundle.lessons.size)
        assertEquals(bundle.lessons.size, verifiedLearningPack(payload, entry).lessons.size)
    }

    @Test fun installedPackIsPreferredOverBundled() = runTest {
        val bundled = sample()
        val installed = bundled.copy(lessons = bundled.lessons.map { it.copy(titleFr = "installed") })
        val storage = MemoryStorage()
        storage.write("a1-v1.json", Json.encodeToString(LearningPackBody(
            installed.units.map { LearningPackUnit(it.id, it.level, it.titleFr, it.titleFa, it.order, it.cover) }, installed.lessons,
        )).encodeToByteArray())
        assertEquals("installed", chooseDialogueBundle(decodeInstalledLearningPack("A1", storage), bundled).lessons.first().titleFr)
    }

    @Test fun catalogParsesEntriesWithAndWithoutAudioBytes() {
        val catalog = strictJson.decodeFromString<LearningPackCatalog>(
            """{"schemaVersion":1,"packs":[
                {"level":"A1","version":1,"file":"a1.json","sha256":"${"a".repeat(64)}","bytes":100,"units":1,"lessons":1},
                {"level":"A2","version":1,"file":"a2.json","sha256":"${"b".repeat(64)}","bytes":200,"units":1,"lessons":1,"audioBytes":3000000000}
            ]}""",
        )
        assertEquals(listOf(0L, 3_000_000_000L), catalog.packs.map { it.audioBytes })
    }

    @Test fun downloadLevelUsesNewestPackAndCanRetryAudioThenDelete() = runTest {
        val bundled = sample()
        val lesson = bundled.lessons.first().copy(titleFr = "installed")
        val unit = bundled.units.first { it.id == lesson.unitId }
        val payload = Json.encodeToString(LearningPackBody(
            listOf(LearningPackUnit(unit.id, unit.level, unit.titleFr, unit.titleFa, unit.order)),
            listOf(lesson),
        )).encodeToByteArray()
        val latest = LearningPackEntry("A1", 3, "packs/a1-v3.json", payload.toByteString().sha256().hex(), payload.size.toLong(), 1, 1)
        val older = latest.copy(version = 1, file = "packs/a1-v1.json")
        val unrelated = latest.copy(level = "A2", version = 10, file = "packs/a2-v10.json")
        val catalog = LearningPackCatalog(1, listOf(latest, unrelated, older))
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
                "audio/a1/manifest.json" -> respond(manifest)
                "audio/a1/$file" -> if (clipReady) respond(audio) else respond("", HttpStatusCode.ServiceUnavailable)
                else -> error("Unexpected request: $path")
            }
        })
        val fs = FileSystem.SYSTEM
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "level-audio-${Random.nextLong()}"
        val storage = MemoryStorage()
        storage.write("a1-v1.json", payload)
        storage.write("a2-v10.json", payload)
        val repository = LearningPackRepository(http, storage, root)
        try {
            assertEquals(catalog, repository.fetchCatalog())
            assertEquals(listOf("catalog.json"), requests)
            assertNull(repository.installation("B1"))
            assertFalse(fs.exists(root))

            assertFailsWith<IllegalStateException> { repository.downloadLevel("A1") }
            assertEquals(LearningLevelInstallation(3, false), repository.installation("A1"))
            assertEquals("installed", repository.readInstalled("A1")?.lessons?.single()?.titleFr)

            clipReady = true
            val progress = mutableListOf<Float>()
            repository.downloadLevel("A1", catalog) { progress += it }
            assertEquals(LearningLevelInstallation(3, true), repository.installation("A1"))
            assertEquals(listOf(0f, 1f), progress)
            assertTrue(fs.exists(root / lesson.id / "${turn.id}.mp3"))
            assertEquals(
                listOf("catalog.json", "catalog.json", latest.file, "audio/a1/manifest.json", "audio/a1/$file",
                    "audio/a1/manifest.json", "audio/a1/$file"),
                requests,
            )

            repository.deleteLevel("A1")
            assertEquals(listOf("a2-v10.json"), storage.list())
            assertFalse(fs.exists(root / lesson.id))
            assertNull(repository.installation("A1"))
            assertEquals(bundled, chooseDialogueBundle(repository.readInstalled("A1"), bundled))
        } finally {
            http.close()
            fs.deleteRecursively(root)
        }
    }
}
