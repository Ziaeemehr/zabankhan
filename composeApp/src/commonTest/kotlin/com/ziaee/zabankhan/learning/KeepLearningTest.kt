package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.watch.VideoChannel
import kotlin.test.Test
import kotlin.test.assertEquals

class KeepLearningTest {
    private suspend fun lesson(level: String = "A1", tags: List<String> = emptyList()): DialoguePreviewLesson {
        val index = DialoguePreviewIndex.fromJson(readDialoguePreviewFixture("index.json"))
        val base = DialogueUnitFile.fromJson(readDialoguePreviewFixture(index.units.first().file)).lessons.first()
        return base.copy(level = level, resourceTags = tags, grammarNoteIds = emptyList(), grammarNoteId = null, grammarTips = emptyList())
    }

    private fun c(id: String, kind: KeepKind, levels: List<String>, text: String = id, group: String = id, url: String = "https://x/$id") =
        KeepCandidate(id, kind, id, null, levels, url, group, text)

    @Test
    fun dropsLevelsMoreThanOneAway() = kotlinx.coroutines.test.runTest {
        val out = keepLearning(lesson("A1"), listOf(c("a", KeepKind.WEBSITE, listOf("A1")), c("b", KeepKind.WEBSITE, listOf("A2")), c("far", KeepKind.WEBSITE, listOf("B1"))))
        assertEquals(listOf("a", "b"), out.map { it.id })
    }

    @Test
    fun capsTwoPerKindAndOnePerGroup() = kotlinx.coroutines.test.runTest {
        val list = (1..4).map { c("v$it", KeepKind.VIDEO, listOf("A1")) } + (1..3).map { c("t$it", KeepKind.TELEGRAM, listOf("A1"), group = "same") }
        val out = keepLearning(lesson(), list)
        assertEquals(2, out.count { it.kind == KeepKind.VIDEO })
        assertEquals(1, out.count { it.kind == KeepKind.TELEGRAM })
    }

    @Test
    fun tagMatchBeatsPlainAndExactLevelBeatsNear() = kotlinx.coroutines.test.runTest {
        val l = lesson("A1", listOf("restaurant"))
        val out = keepLearning(l, listOf(
            c("plain", KeepKind.WEBSITE, listOf("A1")),
            c("topic", KeepKind.READING, listOf("A1"), text = "Au Restaurant"),
            c("near", KeepKind.VIDEO, listOf("A2"), text = "restaurant"),
        ))
        assertEquals(listOf("topic", "plain", "near"), out.map { it.id })
    }

    @Test
    fun emptyAndDuplicateUrls() = kotlinx.coroutines.test.runTest {
        assertEquals(emptyList(), keepLearning(lesson(), emptyList()))
        val out = keepLearning(lesson(), listOf(c("a", KeepKind.WEBSITE, listOf("A1"), url = "https://x/same"), c("b", KeepKind.VIDEO, listOf("A1"), url = "https://x/same")))
        assertEquals(1, out.size)
    }

    @Test
    fun videoChannelRangeBecomesLevels() {
        val candidate = VideoChannel("UCabc", "T", "A1–B1").toKeepCandidate()
        assertEquals(listOf("A1", "A2", "B1"), candidate.levels)
        assertEquals("https://www.youtube.com/channel/UCabc", candidate.url)
    }
}
