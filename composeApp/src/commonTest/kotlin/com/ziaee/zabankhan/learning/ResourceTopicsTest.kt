package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.grammar.GrammarNote
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ResourceTopicsTest {
    private val shopping = TopicEntry("fr.shopping", "fr", "shopping", mapOf("fa" to "خرید", "en" to "Shopping"), tags = listOf("courses"))
    private fun keep(id: String, url: String, level: String = "A2", tag: String = "courses") =
        KeepCandidate(id, KeepKind.VIDEO, id, "چرا", listOf(level), url, whyEn = "why", tags = listOf(tag))
    private fun note(id: String, level: String) = GrammarNote(
        id = id, level = level, titleLearning = "Futur", titleFa = "آینده", titleEnglish = "Future", group = "tenses",
        aliasesLearning = emptyList(), aliasesFa = emptyList(), related = emptyList(), blocks = emptyList(),
    )
    private val curated = listOf(
        keep("one", "https://youtu.be/aaaaaaaaaaa"), keep("two", "https://youtu.be/bbbbbbbbbbb"),
        keep("other-level", "https://youtu.be/ccccccccccc", level = "B1"), keep("other-tag", "https://youtu.be/ddddddddddd", tag = "voyage"),
    )
    private val videos = mapOf("futur" to listOf(NoteVideo("eeeeeeeeeee", "Le futur", "Easy French"), NoteVideo("fffffffffff", "Encore", "X")))

    private fun build(locale: String) = buildTopics(
        listOf(shopping), curated, emptyList(), listOf(note("futur", "A2"), note("no-video", "A2"), note("late", "B1")), videos, "fr", "A2", locale)

    @Test fun topicsHoldOnlyItemsOfTheirLevelAndTag() {
        val (situation, grammar) = build("fa")
        assertEquals("خرید", situation.title)
        assertEquals(listOf("yt:aaaaaaaaaaa", "yt:bbbbbbbbbbb"), situation.items.map { it.key })
        assertEquals("چرا", situation.items.first().why)
        assertEquals(grammarTopicId("futur"), grammar.id)
        assertEquals(listOf(TopicItemKind.NOTE, TopicItemKind.VIDEO, TopicItemKind.VIDEO), grammar.items.map { it.kind })
        assertEquals(2, build("fa").size)
        assertEquals("Shopping", build("de").first().title)
        assertEquals("why", build("en").first().items.first().why)
    }

    @Test fun aTopicOfOneItemIsNotListed() {
        assertTrue(buildTopics(listOf(shopping), curated.take(1), emptyList(), emptyList(), emptyMap(), "fr", "A2", "fa").isEmpty())
    }

    @Test fun finishedItemsAreFoundByKey() {
        val item = build("fa").first().items.first()
        assertTrue(item.isDone(setOf("yt:aaaaaaaaaaa"), emptyMap()))
        assertFalse(item.isDone(setOf("yt:bbbbbbbbbbb"), emptyMap()))
    }

    @Test fun lessonsGetOneVideoOfEachNoteFirst() {
        val more = videos + ("passe" to listOf(NoteVideo("ggggggggggg", "Passé", "Y")))
        assertEquals(listOf("yt:eeeeeeeeeee", "yt:ggggggggggg"), videosForNotes(listOf("futur", "passe", "none"), more, 2).map { it.key })
    }

    @Test fun suggestionsMixKindsBeforeRepeatingOne() {
        fun row(id: String, kind: DirectoryKind, level: String) = DirectoryRow(id, kind, id, level, channelId = id)
        val rows = listOf(row("c1", DirectoryKind.VIDEO, "A1–A2"), row("c2", DirectoryKind.VIDEO, "A2"), row("c3", DirectoryKind.VIDEO, "C1"),
            row("news", DirectoryKind.READING, "A2–B1"))
        assertEquals(listOf("c1", "c2", "news"), followSuggestions(rows, "A2").map { it.id })
    }
}
