package com.ziaee.zabankhan.learning

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import okio.ByteString.Companion.toByteString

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

    @Test fun noInstalledPackFallsBackToBundled() = runTest {
        val bundled = sample()
        assertEquals(bundled, chooseDialogueBundle(null, bundled))
    }
}
