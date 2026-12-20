package com.ziaee.zabankhan.learning

internal const val MAX_WEAK_TOPICS = 2
internal const val PRACTICE_SET_SIZE = 5

/** A grammar topic the learner got wrong at least once in this lesson. */
internal data class WeakTopic(val noteId: String, val wrong: Int)

/** Up to [MAX_WEAK_TOPICS] topics with a wrong grammar answer, most wrong first. [questions] is the order [LessonStep.Comprehension] indexes. */
internal fun weakTopics(steps: List<LessonStep>, results: Map<Int, Boolean>, questions: List<DialogueQuestion>): List<WeakTopic> =
    steps.withIndex()
        .mapNotNull { (i, step) ->
            val noteId = (step as? LessonStep.Comprehension)?.let { questions.getOrNull(it.index)?.noteId }
            noteId.takeIf { results[i] == false }
        }
        .groupingBy { it }.eachCount()
        .map { WeakTopic(it.key, it.value) }
        .sortedByDescending { it.wrong }
        .take(MAX_WEAK_TOPICS)

/**
 * Up to [PRACTICE_SET_SIZE] questions for [noteId]: other lessons first, then this lesson's own.
 * shortcut: question ids repeat across lessons (q5 ...), so a repeated id is dropped; give questions unique ids to use them all.
 */
internal fun practiceSet(noteId: String, others: List<DialogueQuestion>, own: List<DialogueQuestion>): List<DialogueQuestion> =
    (others + own).filter { it.noteId == noteId }.distinctBy { it.id }.take(PRACTICE_SET_SIZE)
