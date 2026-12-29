package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.content.ZipArchive
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.test.runTest
import okio.ByteString.Companion.toByteString
import okio.FileSystem
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull

class DictationVoicesTest {
    @Test fun aPackIsUsedOnlyWhenItIsWholeAndOfThisVersion() = runTest {
        val fs = FileSystem.SYSTEM
        val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "dictation-${Random.nextLong()}"
        val zip = ZipArchive.writeStored(linkedMapOf("fr.a1.greet.1.mp3" to "one".encodeToByteArray(), "../evil.mp3" to byteArrayOf(1)))
        val pack = DictationVoicePack(zip.toByteString().sha256().hex(), zip.size.toLong())
        var sent = zip.copyOf(zip.size - 1)
        val voices = DictationVoices(HttpClient(MockEngine { request ->
            assertEquals("/fr-${pack.version}.zip", request.url.encodedPath)
            respond(sent)
        }), this, root, fs, "https://example.org/")
        try {
            assertFails { voices.install("fr", pack) }
            assertNull(voices.clip("fr", pack, "fr.a1.greet.1"))
            sent = zip
            voices.install("fr", pack)
            assertEquals("one", fs.read(fs.canonicalize(root / "fr" / pack.version / "fr.a1.greet.1.mp3")) { readUtf8() })
            assertEquals(listOf("fr.a1.greet.1.mp3"), fs.list(root / "fr" / pack.version).map { it.name })
            assertNull(voices.clip("fr", pack.copy(sha256 = "0".repeat(64)), "fr.a1.greet.1"), "an older pack may say other sentences")
        } finally {
            fs.deleteRecursively(root)
        }
    }
}
