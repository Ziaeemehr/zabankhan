package com.ziaee.zabankhan.learning

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodedPath
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import okio.ByteString.Companion.toByteString
import okio.FileSystem

class LessonAudioTest {
    private val payload = byteArrayOf(1, 2, 3)

    private fun clip(lesson: String, turn: String, file: String = "fr.a1.u1/$lesson.$turn.mp3"): String =
        """{"lesson":"$lesson","turn":"$turn","unit":"fr.a1.u1","file":"$file","bytes":${payload.size},"sha256":"${payload.toByteString().sha256().hex()}","durationMs":2100}"""

    private fun manifest(vararg clips: String): String =
        """{"level":"A1","clips":[${clips.joinToString()}]}"""

    @Test fun levelManifestGroupsClipsByLessonAndAcceptsUnitDirectory() {
        val clips = parseLevelAudioManifest(
            manifest(clip("routine", "t2"), clip("other", "t1", "other.t1.mp3"), clip("routine", "t1")),
            "A1",
        )
        assertEquals(listOf("fr.a1.u1/routine.t2.mp3", "fr.a1.u1/routine.t1.mp3"), clips.getValue("routine").map { it.file })
        assertEquals("other.t1.mp3", clips.getValue("other").single().file)
    }

    @Test fun shaMismatchIsRejected() {
        val clip = parseLevelAudioManifest(manifest(clip("routine", "t1")), "A1").getValue("routine").single()
        verifyLessonAudioClip(payload, clip)
        assertFailsWith<IllegalArgumentException> { verifyLessonAudioClip(byteArrayOf(1, 2, 4), clip) }
    }

    @Test fun manifestFallbackRunsOnlyForFrenchNotFound() = runTest {
        val cases = listOf(
            Triple("fr", HttpStatusCode.NotFound, listOf("/audio/fr/a1/manifest.json", "/audio/a1/manifest.json")),
            Triple("fr", HttpStatusCode.ServiceUnavailable, listOf("/audio/fr/a1/manifest.json")),
            Triple("en", HttpStatusCode.NotFound, listOf("/audio/en/a1/manifest.json")),
            Triple("en", HttpStatusCode.OK, listOf("/audio/en/a1/manifest.json")),
        )
        for ((language, status, expected) in cases) {
            val requests = mutableListOf<String>()
            val http = HttpClient(MockEngine { request ->
                val path = request.url.encodedPath.removePrefix("/zabankhan-learn")
                requests += path
                val responseStatus = if (path == "/audio/a1/manifest.json") HttpStatusCode.OK else status
                respond(manifest(), responseStatus)
            }) { expectSuccess = true }
            try {
                val root = FileSystem.SYSTEM_TEMPORARY_DIRECTORY
                if (expected.size == 2 || status == HttpStatusCode.OK) {
                    downloadLevelAudio(http, root, language, "A1", emptyList()) {}
                } else {
                    assertFailsWith<IllegalStateException> {
                        downloadLevelAudio(http, root, language, "A1", emptyList()) {}
                    }
                }
                assertEquals(expected, requests)
            } finally {
                http.close()
            }
        }
    }

    @Test fun unsafeClipFilenameIsRejected() {
        for (file in listOf("../outside.mp3", "unit/%2e%2e%2foutside.mp3", "one/two/three.mp3", "/outside.mp3")) {
            assertFailsWith<IllegalArgumentException>(file) {
                parseLevelAudioManifest(manifest(clip("routine", "t1", file)), "A1")
            }
        }
    }

    @Test fun traversalInLocalAudioPathIsRejected() {
        assertFailsWith<IllegalArgumentException> {
            parseLevelAudioManifest(manifest(clip("routine", "../outside", "unit/valid.mp3")), "A1")
        }
        assertFailsWith<IllegalArgumentException> {
            parseLevelAudioManifest(manifest(clip("../outside", "t1", "unit/valid.mp3")), "A1")
        }
    }
}
