package com.ziaee.zabankhan.ui

import com.ziaee.zabankhan.watch.WatchSides
import kotlin.test.*

class DesktopRailTest {
    private val tabs = standardRail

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
        assertTrue(railCatalog(emptyList(), "fr").any { it.route == "exams" })
        assertFalse(railCatalog(emptyList(), "en").any { it.route == "exams" })
    }

    private fun rail(chosen: List<String>?, language: String = "fr") = railCatalog(emptyList(), language).onRail(chosen).map { it.route }

    @Test fun addedEntriesAreShownAndHighlighted() {
        assertFalse("learn/daily-writing" in rail(null))
        assertNull(railRouteOf("learn/daily-writing", standardRail))
        val chosen = railToggled(null, "learn/daily-writing")
        assertTrue("learn/daily-writing" in rail(chosen))
        assertEquals("learn/daily-writing", railRouteOf("learn/daily-writing", chosen))
        assertEquals("dictation", railRouteOf("dictation?videoId={videoId}&path={path}&subs={subs}", railToggled(null, "dictation")))
    }

    @Test fun removedEntriesAreGoneAndNotHighlighted() {
        val chosen = railToggled(null, "news")
        assertFalse("news" in rail(chosen))
        assertNull(railRouteOf("news", chosen))
        assertTrue("news" in rail(railToggled(chosen, "news")))
    }

    @Test fun movingInALanguageWithoutExamsKeepsThemForFrench() {
        val chosen = railSwapped(null, "resources", "grammar")
        assertEquals(listOf("resources", "grammar"), rail(chosen, "en").filter { it in setOf("grammar", "resources") })
        assertTrue("exams" in rail(chosen))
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
