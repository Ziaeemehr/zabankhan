package com.ziaee.zabankhan.plan

import kotlinx.datetime.LocalDate
import kotlin.test.*

class DailyPlanTest {
    private val date = LocalDate(2026, 12, 26)

    @Test fun twentyMinutesHasThreeTasks() {
        val plan = planTargets(20, due = 154, hasLesson = true, hasVideo = true, date = date)
        assertEquals(PlanTargets(reviews = 12, lesson = true, videoMinutes = 7), plan)
        assertEquals(20, reviewTaskMinutes(plan.reviews) + LESSON_MINUTES + plan.videoMinutes)
    }

    @Test fun shortDaysAlternateLessonAndVideo() {
        val days = listOf(date, LocalDate(2026, 12, 27)).map { planTargets(10, 50, hasLesson = true, hasVideo = true, date = it) }
        assertTrue(days.all { it.taskCount == 2 })
        assertEquals(1, days.count { it.lesson })
    }

    @Test fun readingReplacesAMissingLessonAndTheDayIsNeverEmpty() {
        val plan = planTargets(20, due = 0, hasLesson = false, hasVideo = false, date = date)
        assertEquals(PlanTargets(readingMinutes = 5), plan)
    }

    @Test fun downloadedLessonsReplaceOnlyUnfinishedReading() {
        val plan = PlanTargets(reviews = 12, readingMinutes = 5, videoMinutes = 7)
        assertEquals(PlanTargets(reviews = 12, lesson = true, videoMinutes = 7), plan.withLesson(readingMs = 60_000L))
        assertEquals(plan, plan.withLesson(readingMs = 5 * 60_000L))
        val videoDay = PlanTargets(reviews = 6, videoMinutes = 7)
        assertEquals(videoDay, videoDay.withLesson(readingMs = 0))
    }

    @Test fun completionNeedsEveryTask() {
        val plan = PlanTargets(reviews = 12, lesson = true, videoMinutes = 7)
        val almost = PlanFacts(reviews = 12, lessons = 1, watchingMs = 7 * 60_000L - 1)
        assertFalse(planStatus(plan, almost).complete)
        assertEquals(2, planStatus(plan, almost).done)
        assertTrue(planStatus(plan, almost.copy(watchingMs = 7 * 60_000L)).complete)
        assertFalse(planStatus(PlanTargets(), PlanFacts(reviews = 5)).complete)
    }
}
