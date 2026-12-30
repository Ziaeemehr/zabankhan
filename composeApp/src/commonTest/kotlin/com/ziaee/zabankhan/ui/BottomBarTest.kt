package com.ziaee.zabankhan.ui

import kotlin.test.*

class BottomBarTest {
    private val french = barCatalog("fr")
    private fun List<RailEntry>.routes(chosen: List<String>?) = onBar(chosen).map { it.route }

    @Test fun theStandardBarIsUnchanged() =
        assertEquals(listOf("home", "library", "learn", "dictionary", "review"), french.routes(null))

    @Test fun aSectionCanBeReplacedAndMoved() {
        var chosen = french.barToggled(null, "library")
        chosen = french.barToggled(chosen, "videos")
        assertEquals(listOf("home", "learn", "dictionary", "review", "videos"), french.routes(chosen))
        assertEquals(listOf("home", "learn", "dictionary", "videos", "review"), french.routes(french.barSwapped(chosen, "videos", "review")))
    }

    @Test fun theBarKeepsThreeToFiveButtonsAndHome() {
        assertNull(french.barToggled(null, "videos"), "a sixth button")
        assertNull(french.barToggled(null, "home"))
        val three = listOf("home", "learn", "review")
        assertEquals(three, french.barToggled(three, "learn"))
        assertEquals(BAR_MAX, french.onBar(french.map { it.route }).size)
        assertTrue("home" in french.routes(french.map { it.route }.reversed()))
    }

    @Test fun sectionsAnotherLanguageLacksAreFilledUpAndKept() {
        val chosen = listOf("home", "exams", RAIL_WRITING)
        val english = barCatalog("en")
        assertEquals(listOf("home", "library", "learn"), english.routes(chosen))
        val changed = english.barToggled(chosen, "news")
        assertEquals(listOf("home", "library", "learn", "news"), english.routes(changed))
        assertTrue("exams" in changed!!)
        assertEquals(BAR_MAX, french.onBar(changed).size)
    }

    @Test fun theBarShowsOnItsSectionsAndOnMainTabs() {
        val shown = french.onBar(listOf("home", "videos", RAIL_LESSONS, "dictation"))
        assertTrue(showsBar("videos", shown))
        assertTrue(showsBar("learn/dialogues?level={level}", shown))
        assertEquals(RAIL_LESSONS, barRouteOf("learn/dialogues?level={level}", shown))
        assertTrue(showsBar("library", shown))
        assertFalse(showsBar("news", shown))
        assertFalse(showsBar("dictionary", shown))
        assertFalse(showsBar("dictation?videoId={videoId}&path={path}&subs={subs}", shown))
        assertFalse(showsBar(null, shown))
    }
}
