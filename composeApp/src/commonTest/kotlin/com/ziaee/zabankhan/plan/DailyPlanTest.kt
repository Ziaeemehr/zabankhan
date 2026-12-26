package com.ziaee.zabankhan.plan

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import okio.FileSystem
import kotlin.random.Random
import kotlin.test.*

class DailyPlanTest {
    private val date = LocalDate(2026, 12, 26)

    @Test fun twentyMinutesHasLessonAndVideo() {
        val plan = planTargets(20, hasLesson = true, hasVideo = true, date = date)
        assertEquals(PlanTargets(lesson = true, videoMinutes = 7), plan)
    }

    @Test fun shortDaysAlternateLessonAndVideo() {
        val days = listOf(date, LocalDate(2026, 12, 27)).map { planTargets(10, hasLesson = true, hasVideo = true, date = it) }
        assertTrue(days.all { it.taskCount == 1 })
        assertEquals(1, days.count { it.lesson })
    }

    @Test fun readingReplacesAMissingLessonAndTheDayIsNeverEmpty() {
        val plan = planTargets(20, hasLesson = false, hasVideo = false, date = date)
        assertEquals(PlanTargets(readingMinutes = 5), plan)
    }

    @Test fun downloadedLessonsReplaceOnlyUnfinishedReading() {
        val plan = PlanTargets(readingMinutes = 5, videoMinutes = 7)
        assertEquals(PlanTargets(lesson = true, videoMinutes = 7), plan.withLesson(readingMs = 60_000L))
        assertEquals(plan, plan.withLesson(readingMs = 5 * 60_000L))
        val videoDay = PlanTargets(videoMinutes = 7)
        assertEquals(videoDay, videoDay.withLesson(readingMs = 0))
    }

    @Test fun completionNeedsEveryTask() {
        val plan = PlanTargets(lesson = true, videoMinutes = 7)
        val almost = PlanFacts(lessons = 1, watchingMs = 7 * 60_000L - 1)
        assertFalse(planStatus(plan, almost).complete)
        assertEquals(1, planStatus(plan, almost).done)
        assertTrue(planStatus(plan, almost.copy(watchingMs = 7 * 60_000L)).complete)
        assertFalse(planStatus(PlanTargets(), PlanFacts(lessons = 5)).complete)
    }

    @Test fun daysStoredWithAReviewTaskStayReadableAndMakingAPlanShowsItAgain() = runTest {
        val path = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "daily-plan-${Random.nextLong()}.preferences_pb"
        val store = PreferenceDataStoreFactory.createWithPath(scope = backgroundScope) { path }
        val prefs = DailyPlanPrefs(store)
        store.edit { it[stringPreferencesKey("daily_plan_days")] = """{"2026-12-26|fr":{"reviews":6,"videoMinutes":7}}""" }
        assertEquals(mapOf("2026-12-26|fr" to PlanTargets(videoMinutes = 7)), prefs.state.first().days)
        prefs.setHidden(true)
        prefs.setMinimized(true)
        assertTrue(prefs.state.first().let { it.hidden && it.minimized })
        prefs.setLevel("de", "A1", "2026-12-26")
        assertFalse(prefs.state.first().let { it.hidden || it.minimized })
    }
}
