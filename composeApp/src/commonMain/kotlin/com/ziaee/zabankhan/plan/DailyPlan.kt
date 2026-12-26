package com.ziaee.zabankhan.plan

import com.ziaee.zabankhan.data.ActivityLogEntry
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

internal const val PLAN_BONUS_POINTS = 10L
internal const val LESSON_POINTS = 10L
internal const val LESSON_MINUTES = 8
internal val planMinuteChoices = listOf(10, 20, 30)
internal val planLevels = listOf("A1", "A2", "B1", "B2", "C1")

/** What one day asks for. Zero or false means that the day has no such task; completion is always derived from the logs. */
@Serializable
data class PlanTargets(val lesson: Boolean = false, val readingMinutes: Int = 0, val videoMinutes: Int = 0) {
    val taskCount get() = listOf(lesson, readingMinutes > 0, videoMinutes > 0).count { it }
}

/** What was really done on one day in one language. */
data class PlanFacts(val lessons: Int = 0, val readingMs: Long = 0, val watchingMs: Long = 0)

data class PlanStatus(val lesson: Boolean, val reading: Boolean, val video: Boolean, val done: Int, val total: Int) {
    val complete get() = total > 0 && done == total
}

internal fun planKey(date: String, language: String) = "$date|$language"

/** A short day has one main task, so lessons and videos take turns; longer days have both.
 * Card review is not a task: Home has its own card for it, and a quarter of the time stays free for it. */
internal fun planTargets(minutes: Int, hasLesson: Boolean, hasVideo: Boolean, date: LocalDate): PlanTargets {
    val time = minutes.coerceIn(10, 45)
    val both = time >= 15
    val videoTurn = hasVideo && (both || date.toEpochDays() % 2L != 0L)
    val studyTurn = both || !videoTurn
    return PlanTargets(
        lesson = hasLesson && studyTurn,
        readingMinutes = if (!hasLesson && studyTurn) 5 else 0,
        videoMinutes = if (videoTurn) (time - LESSON_MINUTES - time / 4).coerceAtLeast(7) else 0,
    )
}

internal fun planStatus(targets: PlanTargets, facts: PlanFacts): PlanStatus {
    val lesson = targets.lesson && facts.lessons > 0
    val reading = targets.readingMinutes > 0 && facts.readingMs >= targets.readingMinutes * 60_000L
    val video = targets.videoMinutes > 0 && facts.watchingMs >= targets.videoMinutes * 60_000L
    return PlanStatus(lesson, reading, video, listOf(lesson, reading, video).count { it }, targets.taskCount)
}

/** Lessons that arrive during the day take the place of the reading task, unless the reading is already done. */
internal fun PlanTargets.withLesson(readingMs: Long) =
    if (readingMinutes == 0 || readingMs >= readingMinutes * 60_000L) this else copy(lesson = true, readingMinutes = 0)

/** Facts per [planKey]. [lessons] holds the distinct lessons finished on each day. */
internal fun planFacts(activity: List<ActivityLogEntry>, lessons: Map<String, Set<String>>): Map<String, PlanFacts> {
    val rows = activity.associateBy { planKey(it.date, it.lang) }
    return (rows.keys + lessons.keys).associateWith { key ->
        PlanFacts(lessons[key].orEmpty().size, rows[key]?.readingMs ?: 0, rows[key]?.watchingMs ?: 0)
    }
}

/** Keys of the days whose whole plan was done. */
internal fun completedPlanKeys(targets: Map<String, PlanTargets>, facts: Map<String, PlanFacts>): Set<String> =
    targets.filter { (key, value) -> planStatus(value, facts[key] ?: PlanFacts()).complete }.keys
