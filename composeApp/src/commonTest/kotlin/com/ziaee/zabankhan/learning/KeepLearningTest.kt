package com.ziaee.zabankhan.learning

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
    fun usesCuratedItemsOnlyForTheirOwnLesson() = kotlinx.coroutines.test.runTest {
        val current = lesson()
        val generic = c("generic", KeepKind.VIDEO, listOf("A1"))
        val selected = c("selected", KeepKind.READING, listOf("A1")).copy(lessonIds = listOf(current.id))
        assertEquals(listOf("selected"), keepLearning(current, listOf(generic, selected)).map { it.id })
        assertEquals(listOf("generic"), keepLearning(current.copy(id = "another"), listOf(generic, selected)).map { it.id })
    }

    @Test
    fun emptyAndDuplicateUrls() = kotlinx.coroutines.test.runTest {
        assertEquals(emptyList(), keepLearning(lesson(), emptyList()))
        val out = keepLearning(lesson(), listOf(c("a", KeepKind.WEBSITE, listOf("A1"), url = "https://x/same"), c("b", KeepKind.VIDEO, listOf("A1"), url = "https://x/same")))
        assertEquals(1, out.size)
    }

    @Test
    fun rejectsRootsAcceptsPosts() {
        assertEquals(false, isSpecificKeepUrl("https://t.me/sorbonne_fr"))
        assertEquals(false, isSpecificKeepUrl("https://www.youtube.com/@x"))
        assertEquals(false, isSpecificKeepUrl("https://www.youtube.com/channel/UC123"))
        assertEquals(true, isSpecificKeepUrl("https://t.me/sorbonne_fr/40596"))
        assertEquals(true, isSpecificKeepUrl("https://www.youtube.com/watch?v=abcdefghijk"))
    }

    @Test
    fun telegramPdfHintOnlyForChannelPdfPosts() {
        val post = ResourceItem(
            "post", "Magazine", "Series", "magazines", null, listOf("A1"),
            ResourceSource.CHANNEL, "https://t.me/sorbonne_fr/40596", fileType = "pdf",
        )
        assertEquals(true, post.toKeepCandidate()?.showTelegramPdfHint)
        assertEquals(false, post.copy(fileType = "mp3").toKeepCandidate()?.showTelegramPdfHint)
        // Curated magazines point at shop pages, so they are never suggested.
        assertEquals(null, post.copy(source = ResourceSource.CURATED, url = "https://shop.example/mag").toKeepCandidate())
        assertEquals(false, post.copy(source = ResourceSource.CURATED, category = "sites").toKeepCandidate()?.showTelegramPdfHint)
        assertEquals(false, post.copy(url = "https://example.com/magazine.pdf").toKeepCandidate()?.showTelegramPdfHint)
    }

    @Test
    fun parsesKeepItems() {
        val json = """{"schemaVersion":1,"entries":[
            {"id":"a","language":"fr","kind":"video","title":"Au restaurant","levels":["A1"],"tags":["restaurant"],"url":"https://www.youtube.com/watch?v=abcdefghijk"},
            {"id":"b","language":"fr","kind":"video","title":"Bad","url":"http://x/y"},
            {"id":"c","language":"fr","kind":"video","title":"Chan","url":"https://www.youtube.com/@chan"}]}"""
        val out = parseKeepItems(json, "fr")
        assertEquals(listOf("a"), out.map { it.id })
        assertEquals(true, "restaurant" in out[0].text)
    }
}
