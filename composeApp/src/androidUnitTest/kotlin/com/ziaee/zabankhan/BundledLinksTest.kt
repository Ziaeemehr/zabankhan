package com.ziaee.zabankhan

import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.learning.DialogueUnitFile
import com.ziaee.zabankhan.learning.LocalLearningResources
import com.ziaee.zabankhan.learning.bundledAudioLessons
import com.ziaee.zabankhan.learning.parseDictationCourse
import com.ziaee.zabankhan.learning.parseKeepItems
import com.ziaee.zabankhan.learning.parseNoteVideos
import com.ziaee.zabankhan.learning.parseTopics
import com.ziaee.zabankhan.watch.YoutubeUrl
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The bundled link files are written by hand or by scripts; one unknown value would empty the resources page. */
class BundledLinksTest {
    private fun read(path: String) = File("src/commonMain/composeResources/files/$path").readText()

    @Test fun everyBundledLessonBringsItsVoices() {
        val lessons = DialogueUnitFile.fromJson(read("learning/a1/fr.a1.u1.json")).lessons
        assertEquals(bundledAudioLessons, lessons.map { it.id }.toSet())
        val clips = File("src/commonMain/composeResources/files/learning/audio").list().orEmpty().filter { it.endsWith(".mp3") }.toSet()
        assertEquals(lessons.flatMap { lesson -> lesson.turns.map { "${lesson.id}.${it.id}.mp3" } }.toSet(), clips)
    }

    @Test fun bundledLinksParse() {
        val links = LocalLearningResources.fromJson(read("learning/suggested-links.json"))
        assertTrue(links.entries("fr").isNotEmpty() && links.entries("en").isNotEmpty())
    }

    @Test fun everyTopicTagIsUsedByAnItem() {
        for (language in listOf("fr", "en")) {
            val used = parseKeepItems(read("learning/keep-items.json"), language).flatMap { it.tags }.toSet()
            val topics = parseTopics(read("learning/topics.json"), language)
            assertTrue(topics.isNotEmpty())
            assertEquals(topics.size, topics.map { it.id }.toSet().size)
            assertEquals(emptyList(), topics.flatMap { it.tags }.filterNot { it in used }, language)
        }
    }

    @Test fun everyLanguageHasGrammarVideosOfKnownNotes() {
        for (language in Languages.learnable.map { it.code }) {
            val videos = parseNoteVideos(read("$language/grammar/videos.json"))
            assertTrue(videos.isNotEmpty(), language)
            videos.values.flatten().forEach { assertEquals(it.id, YoutubeUrl.videoId(it.id)) }
            val known = File("src/commonMain/composeResources/files/$language/grammar").listFiles().orEmpty().filter { it.name != "videos.json" }
                .joinToString("") { if (it.isFile) it.readText() else "" }
            assertEquals(emptyList(), videos.keys.filterNot { "\"$it\"" in known }, language)
        }
    }

    @Test fun everyLanguageHasPreparedDictations() {
        for (language in Languages.learnable.map { it.code }) {
            val course = parseDictationCourse(read("$language/dictation.json"))
            assertTrue(course.voices != null && course.voices.sha256.length == 64, "$language: run tools/video_dictation/voices.py")
            val lessons = course.lessons
            val expected = if (language == "fr") mapOf("A1" to 13, "A2" to 13, "B1" to 13, "B2" to 13) else mapOf("A1" to 10, "A2" to 10, "B1" to 10)
            assertEquals(expected, lessons.groupingBy { it.level }.eachCount(), language)
            assertEquals(lessons.size, lessons.map { it.id }.toSet().size, language)
            for (lesson in lessons) {
                assertEquals(5, lesson.sentences.size, lesson.id)
                for (sentence in lesson.sentences) {
                    assertEquals(sentence.videoId, YoutubeUrl.videoId(sentence.videoId))
                    assertTrue(sentence.startMs < sentence.endMs && !sentence.meanings["fa"].isNullOrBlank(), sentence.text)
                }
            }
        }
    }
}
