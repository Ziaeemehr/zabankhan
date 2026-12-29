package com.ziaee.zabankhan.plan

import com.ziaee.zabankhan.data.TextDocument
import com.ziaee.zabankhan.learning.dialogueReadingPercent
import com.ziaee.zabankhan.learning.learningLevels

/** The one thing the guide view of Home puts first. */
internal sealed interface NextStep {
    data object ChooseLevel : NextStep
    data object Alphabet : NextStep
    data class Lesson(val lesson: PlanLesson) : NextStep
    data class Reading(val minutes: Int) : NextStep
    data class Video(val video: PlanVideo?) : NextStep
    data class Review(val cards: Int) : NextStep
    data object ContinueText : NextStep
    data object ContinueVideo : NextStep
    data object Library : NextStep
}

/** A learner without a level may be a beginner too. */
internal fun startsWithAlphabet(level: String?, alphabetOpen: Boolean, lessonFinished: Boolean) =
    alphabetOpen && !lessonFinished && (level == null || level == learningLevels.first())

/** Practice of a lesson is recorded in [practised], per [planKey]; a lesson that was only read shows in its document. */
internal fun anyLessonFinished(language: String, practised: Map<String, Set<String>>, documents: List<TextDocument>) =
    practised.any { (key, lessons) -> key.endsWith(planKey("", language)) && lessons.isNotEmpty() } ||
        documents.any { it.externalKey?.startsWith("learning:dialogue:") == true && dialogueReadingPercent(it) >= 100 }

/** Null while today's plan is still being made. [alphabetOpen] means that the language has one, not finished and not skipped. */
internal fun nextStep(
    level: String?, planShown: Boolean, alphabetOpen: Boolean, lessonFinished: Boolean,
    targets: PlanTargets?, status: PlanStatus?, picks: PlanPicks?,
    dueCards: Int, hasText: Boolean, hasVideo: Boolean,
): NextStep? {
    if (planShown && level == null) return NextStep.ChooseLevel
    if (startsWithAlphabet(level, alphabetOpen, lessonFinished)) return NextStep.Alphabet
    if (planShown) {
        if (targets == null || status == null) return null
        val lesson = picks?.lesson
        if (targets.lesson && !status.lesson && lesson != null) return NextStep.Lesson(lesson)
        if (targets.readingMinutes > 0 && !status.reading) return NextStep.Reading(targets.readingMinutes)
        if (targets.videoMinutes > 0 && !status.video) return NextStep.Video(picks?.video)
    }
    return when {
        dueCards > 0 -> NextStep.Review(dueCards)
        hasText -> NextStep.ContinueText
        hasVideo -> NextStep.ContinueVideo
        else -> NextStep.Library
    }
}
