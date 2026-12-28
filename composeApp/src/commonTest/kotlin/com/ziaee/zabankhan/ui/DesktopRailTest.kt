package com.ziaee.zabankhan.ui

import com.ziaee.zabankhan.watch.WatchSides
import kotlin.test.*

class DesktopRailTest {
    private val tabs = listOf("home", "library", "learn", "dictionary", "review")

    @Test fun screensHighlightTheirSection() {
        assertEquals("library", railRouteOf("library", tabs))
        assertEquals("grammar", railRouteOf("grammar/note/{noteId}", tabs))
        assertEquals("shadow", railRouteOf("shadow-videos", tabs))
        assertEquals("statistics", railRouteOf("study-log", tabs))
        assertEquals("resources", railRouteOf("resources/topic/{level}/{id}", tabs))
        assertEquals("resources", railRouteOf("datasets", tabs))
        // Opened from several places: the section used last stays highlighted.
        assertNull(railRouteOf("reader/{id}", tabs))
        assertNull(railRouteOf(RAIL_ADD_STUDY_TIME, tabs))
    }

    @Test fun examsAreListedOnlyForLanguagesThatHaveThem() {
        assertTrue(railTools("fr").any { it.route == "exams" })
        assertFalse(railTools("en").any { it.route == "exams" })
    }

    @Test fun panelsOnBothSidesLeaveRoomForTheVideo() {
        assertEquals(WatchSides(.5f, .15f), WatchSides(.5f, .05f).fitted(bothSides = false))
        assertEquals(WatchSides(.3f, .3f), WatchSides(.5f, .5f).fitted(bothSides = true))
    }

    @Test fun resizingOnePanelKeepsTheOther() {
        val narrower = WatchSides(.34f, .34f).resized(transcriptPanel = true, step = -.1f, bothSides = true)
        assertEquals(.2f, narrower.transcript, .001f)
        assertEquals(.3f, narrower.dictionary, .001f)
        assertEquals(narrower, narrower.fitted(bothSides = true))
        val widest = narrower.resized(transcriptPanel = false, step = 1f, bothSides = true)
        assertEquals(.2f, widest.transcript, .001f)
        assertEquals(.4f, widest.dictionary, .001f)
    }
}
