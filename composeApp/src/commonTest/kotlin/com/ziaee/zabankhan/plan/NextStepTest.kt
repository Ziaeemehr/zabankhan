package com.ziaee.zabankhan.plan

import com.ziaee.zabankhan.data.TextDocument
import com.ziaee.zabankhan.ui.READ_MARK_FINISHED
import kotlin.test.*

class NextStepTest {
    private val lesson = PlanLesson("l1", "Ma famille")
    private val video = PlanVideo("v1", "Au marché", "Chaîne")
    private val targets = PlanTargets(lesson = true, videoMinutes = 7)
    private val picks = PlanPicks("2026-12-29", "A1", listOf(lesson), videos = listOf(video))

    private fun step(
        level: String? = "A1", planShown: Boolean = true, alphabetOpen: Boolean = false, lessonFinished: Boolean = false,
        targets: PlanTargets? = this.targets, facts: PlanFacts = PlanFacts(), picks: PlanPicks? = this.picks,
        due: Int = 0, text: Boolean = false, video: Boolean = false,
    ) = nextStep(level, planShown, alphabetOpen, lessonFinished, targets, targets?.let { planStatus(it, facts) }, picks, due, text, video)

    @Test fun levelComesFirst() = assertEquals(NextStep.ChooseLevel, step(level = null, alphabetOpen = true, due = 3))

    @Test fun beginnerStartsWithTheAlphabet() {
        assertEquals(NextStep.Alphabet, step(alphabetOpen = true, targets = null))
        assertEquals(NextStep.Lesson(lesson), step(alphabetOpen = true, lessonFinished = true))
        assertEquals(NextStep.Lesson(lesson), step(level = "B1", alphabetOpen = true))
        assertEquals(NextStep.Lesson(lesson), step(alphabetOpen = false))
    }

    @Test fun aLessonCountsWhenPractisedOrReadToTheEnd() {
        val lesson = TextDocument(lang = "it", title = "Ciao", body = "Ciao!", externalKey = "learning:dialogue:1", readMark = READ_MARK_FINISHED)
        assertTrue(anyLessonFinished("it", mapOf("2026-12-29|it" to setOf("A1:1")), emptyList()))
        assertTrue(anyLessonFinished("it", emptyMap(), listOf(lesson)))
        assertFalse(anyLessonFinished("it", mapOf("2026-12-29|fr" to setOf("A1:1")), listOf(lesson.copy(externalKey = null))))
        assertFalse(anyLessonFinished("it", emptyMap(), listOf(lesson.copy(readMark = 0))))
    }

    @Test fun planTasksFollowInOrder() {
        assertEquals(NextStep.Video(video), step(facts = PlanFacts(lessons = 1), due = 3))
        assertEquals(NextStep.Video(null), step(picks = null))
        assertEquals(NextStep.Reading(5), step(targets = PlanTargets(readingMinutes = 5)))
        assertNull(step(targets = null))
    }

    @Test fun reviewThenResumeThenLibraryAfterThePlan() {
        val done = PlanFacts(lessons = 1, watchingMs = 7 * 60_000L)
        assertEquals(NextStep.Review(3), step(facts = done, due = 3, text = true))
        assertEquals(NextStep.ContinueText, step(facts = done, text = true, video = true))
        assertEquals(NextStep.ContinueVideo, step(facts = done, video = true))
        assertEquals(NextStep.Library, step(facts = done))
    }

    @Test fun hiddenPlanAsksForNoLevelButKeepsTheAlphabet() {
        assertEquals(NextStep.Alphabet, step(level = null, planShown = false, alphabetOpen = true, targets = null))
        assertEquals(NextStep.Library, step(level = null, planShown = false, targets = null))
        assertEquals(NextStep.Review(2), step(planShown = false, due = 2))
    }
}
