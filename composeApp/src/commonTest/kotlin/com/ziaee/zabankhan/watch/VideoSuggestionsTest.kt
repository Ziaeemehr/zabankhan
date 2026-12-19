package com.ziaee.zabankhan.watch

import kotlin.test.Test
import kotlin.test.assertEquals

class VideoSuggestionsTest {
    private val news = VideoChannel("n", "News", "B1–B2", category = "news")
    private val films = VideoChannel("f", "Films", "B2", category = "films")
    private val lessons = VideoChannel("e", "Lessons", "A2", category = "education")

    @Test fun hourPicksCategory() {
        assertEquals("news", categoryForHour(8)); assertEquals("education", categoryForHour(13))
        assertEquals("documentaries", categoryForHour(19)); assertEquals("films", categoryForHour(23)); assertEquals("films", categoryForHour(2))
    }

    @Test fun morningSuggestsNewsFirst() = assertEquals("n", suggestChannels(listOf(films, lessons, news), emptyList(), 8).first().channelId)

    @Test fun watchedChannelOutranksHour() {
        val recent = listOf(RecentVideo("v", "t", "Lessons", 0))
        assertEquals("e", suggestChannels(listOf(news, lessons), recent, 8).first().channelId)
    }
}
