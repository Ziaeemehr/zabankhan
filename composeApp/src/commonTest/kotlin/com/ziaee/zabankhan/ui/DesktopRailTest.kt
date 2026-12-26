package com.ziaee.zabankhan.ui

import com.ziaee.zabankhan.watch.watchSideFraction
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
        assertEquals(.5f, watchSideFraction(.5f, bothSides = false))
        assertEquals(.3f, watchSideFraction(.5f, bothSides = true))
        assertEquals(.22f, watchSideFraction(.05f, bothSides = false))
    }
}
