package com.ziaee.zabankhan.progress

import com.ziaee.zabankhan.data.*
import com.ziaee.zabankhan.plan.*
import com.ziaee.zabankhan.statistics.activityStreak
import kotlinx.datetime.*
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/** A loaded snapshot. Counts without historical completion dates affect totals only. */
data class ProgressInputs(
    val language: String,
    val today: LocalDate,
    val zone: TimeZone,
    val activity: List<ActivityLogEntry> = emptyList(),
    val reviews: List<ReviewLogEntry> = emptyList(),
    val shadowAttempts: List<ShadowAttempt> = emptyList(),
    val learnedWords: Map<String, Long> = emptyMap(),
    val finishedTexts: Map<String, Long> = emptyMap(),
    val exams: List<ProgressExam> = emptyList(),
    val weeklyGoal: Int = DEFAULT_WEEKLY_GOAL,
    /** Per "date|language" key, see planKey. */
    val planDays: Map<String, PlanTargets> = emptyMap(),
    val finishedLessons: Map<String, Set<String>> = emptyMap(),
)

/** Minutes per day that earn points; study beyond this still counts in the time statistics. */
private const val DAILY_POINT_MINUTES = 60
/** Cards per day that earn weekly points. */
private const val DAILY_POINT_REVIEWS = 100
private const val DAILY_POINT_LESSONS = 5

enum class PointKind { REVIEW, READING, WATCHING, LISTENING, LESSON, PLAN, EXAM, STREAK }

/** One line of the weekly score: [amount] cards, minutes, lessons, exams or days that earned [points]. */
@Serializable
data class PointSource(val kind: PointKind, val amount: Long, val points: Long)
data class ProgressExam(val language: String, val timestampMs: Long)
const val DEFAULT_WEEKLY_GOAL = 300
const val MIN_WEEKLY_GOAL = 1
const val MAX_WEEKLY_GOAL = 10000

@Serializable
data class ProgressBadge(val id: String, val language: String, val unlocked: Boolean, val current: Long, val target: Long) {
    val seenKey: String get() = "$language:$id"
}

@Serializable
data class ProgressSummary(
    val totalPoints: Long,
    val level: Int,
    val pointsInLevel: Long,
    /** Points still needed, rather than the full size of the level. */
    val pointsToNextLevel: Long,
    val levelFraction: Float,
    val weeklyPoints: Long,
    val weeklyGoal: Int,
    val weekStart: String,
    val badges: List<ProgressBadge>,
    val weekSources: List<PointSource> = emptyList(),
)

/** Level zero starts at zero. Binary search avoids a floating-point boundary error. */
private fun levelFor(points: Long): Int {
    // Largest n whose threshold fits in Long; real local histories are far smaller.
    var low = 0
    var high = 429_496_729
    while (low < high) {
        val mid = low + (high - low + 1) / 2
        if (threshold(mid) <= points) low = mid else high = mid - 1
    }
    return low
}
private fun threshold(level: Int): Long = 50L * level * (level.toLong() + 1)

/** No clock, persistence, network, or platform dependencies. */
fun computeProgress(inputs: ProgressInputs): ProgressSummary = with(inputs) {
    val monday = today.minus(today.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)
    val sunday = monday.plus(6, DateTimeUnit.DAY)
    fun date(ms: Long) = Instant.fromEpochMilliseconds(ms).toLocalDateTime(zone).date
    fun inWeek(ms: Long) = date(ms) in monday..sunday
    val readingMinutes = activity.sumOf { it.readingMs.coerceAtLeast(0) } / 60_000
    val streak = activityStreak(activity, today, reviews, shadowAttempts, zone)
    fun cappedMinutes(rows: List<ActivityLogEntry>, time: (ActivityLogEntry) -> Long) =
        rows.groupBy { it.date }.values.sumOf { day -> day.sumOf { time(it).coerceAtLeast(0) }.coerceAtMost(DAILY_POINT_MINUTES * 60_000L) } / 60_000
    val lessonsByDate = finishedLessons.entries.groupBy({ it.key.substringBefore('|') }, { it.value.size })
        .mapValues { it.value.sum().coerceAtMost(DAILY_POINT_LESSONS) }
    // One bonus a day, also for a learner of several languages.
    val planDates = completedPlanKeys(planDays, planFacts(activity, reviews, finishedLessons, zone)).map { it.substringBefore('|') }.toSet()
    val total = readingMinutes + cappedMinutes(activity) { it.watchingMs } + cappedMinutes(activity) { it.listeningMs } +
        lessonsByDate.values.sum() * LESSON_POINTS + planDates.size * PLAN_BONUS_POINTS + reviews.size.toLong() * 2 + reviews.count { it.knew } +
        learnedWords.values.sum() * 5 + finishedTexts.values.sum() * 20 + exams.size.toLong() * 10 + streak.coerceAtMost(10) * 10L
    val activeToday = activity.any { it.date == today.toString() && it.readingMs + it.listeningMs + it.watchingMs > 0 } ||
        reviews.any { date(it.timestampMs) == today } || shadowAttempts.any { date(it.timestampMs) == today }
    val streakEnd = if (activeToday) today else today.minus(1, DateTimeUnit.DAY)
    // Use calendar days, not elapsed 24-hour periods (DST), and preserve Home's today grace.
    val streakDaysInWeek = if (streak == 0) 0 else (0 until minOf(streak, 7)).count {
        streakEnd.minus(it, DateTimeUnit.DAY) in monday..sunday
    }
    val weekDates = monday.toString()..sunday.toString()
    val weekReviews = reviews.filter { inWeek(it.timestampMs) }.groupBy { date(it.timestampMs) }.values
        .flatMap { day -> day.sortedBy { it.timestampMs }.take(DAILY_POINT_REVIEWS) }
    val weekActivity = activity.filter { it.date in weekDates }
    val weekSources = buildList {
        fun source(kind: PointKind, amount: Long, points: Long = amount) { if (points > 0) add(PointSource(kind, amount, points)) }
        source(PointKind.REVIEW, weekReviews.size.toLong(), weekReviews.size.toLong() * 2 + weekReviews.count { it.knew })
        source(PointKind.READING, cappedMinutes(weekActivity) { it.readingMs })
        source(PointKind.WATCHING, cappedMinutes(weekActivity) { it.watchingMs })
        source(PointKind.LISTENING, cappedMinutes(weekActivity) { it.listeningMs })
        lessonsByDate.filterKeys { it in weekDates }.values.sum().toLong().let { source(PointKind.LESSON, it, it * LESSON_POINTS) }
        planDates.count { it in weekDates }.toLong().let { source(PointKind.PLAN, it, it * PLAN_BONUS_POINTS) }
        exams.count { inWeek(it.timestampMs) }.toLong().let { source(PointKind.EXAM, it, it * 10) }
        source(PointKind.STREAK, streakDaysInWeek.toLong(), streakDaysInWeek * 10L)
    }.sortedByDescending { it.points }
    val week = weekSources.sumOf { it.points }
    val langActivity = activity.filter { it.lang == language }
    val langReviews = reviews.filter { it.lang == language }
    val langStreak = activityStreak(langActivity, today, langReviews, shadowAttempts.filter { it.lang == language }, zone).toLong()
    val learned = learnedWords[language] ?: 0L
    val finished = finishedTexts[language] ?: 0L
    fun badge(id: String, current: Long, target: Long) = ProgressBadge(id, language, current >= target, current, target)
    val badges = listOf(
        badge("first_text", finished, 1), badge("streak_7", langStreak, 7), badge("streak_30", langStreak, 30),
        badge("learned_100", learned, 100), badge("learned_500", learned, 500), badge("learned_1000", learned, 1000),
        badge("reviews_1000", langReviews.size.toLong(), 1000), badge("texts_10", finished, 10),
        badge("reading_600", langActivity.sumOf { it.readingMs.coerceAtLeast(0) } / 60_000, 600),
    )
    val level = levelFor(total)
    val base = threshold(level)
    val next = threshold(level + 1)
    ProgressSummary(total, level, total - base, next - total,
        ((total - base).toDouble() / (next - base)).toFloat().coerceIn(0f, 1f), week,
        weeklyGoal.coerceIn(MIN_WEEKLY_GOAL, MAX_WEEKLY_GOAL), monday.toString(), badges, weekSources)
}

@Serializable
data class ProgressSeen(val level: Int = 0, val badges: Set<String> = emptySet())

data class ProgressCelebration(val seen: ProgressSeen, val levelIncreased: Boolean, val newBadgeCount: Int) {
    val hasNews: Boolean get() = levelIncreased || newBadgeCount > 0
}

/** Monotonic memory survives streak decay, language switching, deletion, and later recovery. */
fun progressCelebration(summary: ProgressSummary, previous: ProgressSeen): ProgressCelebration {
    val unlocked = summary.badges.filter { it.unlocked }.map { it.seenKey }.toSet()
    return ProgressCelebration(ProgressSeen(maxOf(summary.level, previous.level), previous.badges + unlocked),
        summary.level > previous.level, (unlocked - previous.badges).size)
}
