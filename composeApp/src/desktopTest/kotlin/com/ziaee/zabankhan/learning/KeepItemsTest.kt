package com.ziaee.zabankhan.learning

import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/** The end of every German, Spanish, Italian and Russian lesson offers links, and some of them are about its topic. */
class KeepItemsTest {
    /** The topics that the curricula teach at each level. */
    private val topics = mapOf(
        "A1" to listOf("introductions", "food", "shopping", "directions", "time", "daily-routine", "family", "housing", "weather", "hobbies", "transport"),
        "A2" to listOf("travel", "transport", "health", "work", "housing", "services", "food", "time"),
        "B1" to listOf("work", "school", "environment", "news", "culture", "family"),
    )

    @Test fun everyTopicAndLevelHasLinks() = runTest {
        val json = File("src/commonMain/composeResources/files/learning/keep-items.json").readText()
        val index = DialoguePreviewIndex.fromJson(readDialoguePreviewFixture("index.json"))
        val lesson = DialogueUnitFile.fromJson(readDialoguePreviewFixture(index.units.first().file)).lessons.first()
        val gaps = buildList {
            for (language in listOf("de", "es", "it", "ru")) {
                val items = parseKeepItems(json, language)
                for ((level, taught) in topics) for (topic in taught) {
                    val shown = keepLearning(lesson.copy(level = level, resourceTags = listOf(topic)), items)
                    val related = shown.count { topic.replace('-', ' ') in it.tags }
                    if (shown.size < 3 || related == 0) add("$language $level $topic: ${shown.size} links, $related related")
                }
            }
        }
        assertEquals(emptyList(), gaps)
    }
}
