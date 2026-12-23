package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.ui.reader.paragraphs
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
    @Test fun lessonQueueKeepsOnlyLearningLanguageFieldsWithOrWithoutRecordings() {
        val body = """
            # Au café

            ## Objectif
            *Commander un café.*

            ## Dialogue
            **مینا** — Un café, s'il vous plaît.

            ## Vocabulaire et expressions
            - **un café**

            ## Grammaire
            Use this expression to order politely.

            - Je voudrais un café.
            - Bonjour سلام
            - Bonjour ${'\u0750'}
            - Bonjour ${'\uFB50'}
            - Bonjour ${'\uFE70'}
            - Another grammar explanation.

            ## À retenir
            **مینا** — Un café, s'il vous plaît.
        """.trimIndent()
        val parts = paragraphs(body, "learning:dialogue:cafe")
        val turnIndex = parts.indexOfFirst { it.text.startsWith("**مینا**") }
        val examples = listOf("Je voudrais un café.", "Bonjour سلام", "Bonjour \u0750", "Bonjour \uFB50", "Bonjour \uFE70")

        for (recordings in listOf(emptyMap(), mapOf(turnIndex to "turn.mp3"))) {
            val queue = lessonPlaybackQueue(parts, examples, recordings)
            assertEquals(parts.map { it.offset }, queue.map { it.offset })
            assertEquals(listOf("Commander un café.", "Un café, s'il vous plaît.", "un café", "Je voudrais un café."),
                queue.map { it.text }.filter { it.isNotBlank() })
            assertEquals(recordings[turnIndex], queue[turnIndex].audioPath)
            assertEquals(body.indexOf("Un café, s'il vous plaît."), queue[turnIndex].sourceOffset(0))
        }
        assertEquals(listOf("Commander un café.", "Un café, s'il vous plaît.", "un café"),
            lessonPlaybackQueue(parts, emptyList()).map { it.text }.filter { it.isNotBlank() })
    }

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
                if (status != HttpStatusCode.ServiceUnavailable) {
                    downloadLevelAudio(http, root, language, "A1", emptyList(), "https://ziaeemehr.github.io/zabankhan-learn/audio") {}
                } else {
                    assertFailsWith<IllegalStateException> {
                        downloadLevelAudio(http, root, language, "A1", emptyList(), "https://ziaeemehr.github.io/zabankhan-learn/audio") {}
                    }
                }
                assertEquals(expected, requests)
            } finally {
                http.close()
            }
        }
    }

    @Test fun missingManifestIsAFaultForFrenchOnly() = runTest {
        val http = HttpClient(MockEngine { respond("", HttpStatusCode.NotFound) })
        try {
            suspend fun download(language: String) = downloadLevelAudio(http, FileSystem.SYSTEM_TEMPORARY_DIRECTORY, language, "B1",
                emptyList(), "https://example.org/audio") {}
            download("en")
            assertFailsWith<IllegalStateException> { download("fr") }
        } finally { http.close() }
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
