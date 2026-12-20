package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.lang.Languages
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class LessonStepsTest {
    private suspend fun bundle() = loadDialogueBundle({ readDialoguePreviewFixture(it) })

    private suspend fun pilot() = bundle().lessons.first { it.id == "fr.a1.meeting" }

    @Test
    fun dialogueExercisesDictationAndRepeatPrecedeComprehensionAndSummary() = runTest {
        val lesson = pilot()
        val steps = lessonSteps(lesson, "fa")

        assertEquals(LessonStep.Dialogue(0, 2), steps[0])
        assertIs<LessonExercise.MeaningChoice>(assertIs<LessonStep.Exercise>(steps[1]).spec)
        assertEquals(LessonStep.Dialogue(2, 4), steps[2])
        assertIs<LessonExercise.FillBlank>(assertIs<LessonStep.Exercise>(steps[3]).spec)
        val dictation = assertIs<LessonExercise.Dictation>(assertIs<LessonStep.Exercise>(steps[4]).spec)
        assertEquals(lesson.turns[2].id, dictation.turnId)
        assertEquals(lesson.turns[2].french, dictation.sentence)
        assertEquals(LessonStep.Dialogue(4, 6), steps[5])
        assertIs<LessonExercise.BuildSentence>(assertIs<LessonStep.Exercise>(steps[6]).spec)
        assertEquals(LessonStep.RepeatSentence(lesson.turns.last()), steps[7])
        assertEquals(lesson.questions.indices.map { LessonStep.Comprehension(it) }, steps.drop(8).dropLast(1))
        assertEquals(LessonStep.Summary, steps.last())
        assertEquals(1, steps.count { it == LessonStep.Summary })
    }

    @Test
    fun dictationAndRepeatArePilotOnlyAndDraftsResumeAtBothSteps() = runTest {
        val lesson = pilot()
        val steps = lessonSteps(lesson, "fa")
        val baseline = lessonSteps(lesson.copy(id = "test.nonpilot"), "fa")
        assertTrue(baseline.none {
            it is LessonStep.RepeatSentence || it is LessonStep.Exercise && it.spec is LessonExercise.Dictation
        })
        val draft = LessonQuestionDraft(step = 4, answers = mapOf("r1" to "1", "r3" to "0", ACTIVE_ANSWER to "Non"))
        assertEquals(draft, restoreInteractiveDraft(steps, draft))
        val repeatDraft = LessonQuestionDraft(step = 7, answers = mapOf("r1" to "1", "r3" to "0", "r4" to "1", "r6" to "1"))
        assertEquals(repeatDraft, restoreInteractiveDraft(steps, repeatDraft))
    }

    @Test
    fun dictationNormalizesCaseSpacingPunctuationAccentsAndLigatures() {
        val sentence = "Non, j’habite à Lyon."
        assertTrue(matchesDictation(" NON   J'habite à Lyon ", sentence, Languages.FRENCH))
        assertTrue(matchesDictation("Non jʼhabite a\u0300 Lyon !", sentence, Languages.FRENCH))
        assertTrue(matchesDictation("Non j'habite a Lyon", sentence, Languages.FRENCH))
        assertTrue(matchesDictation("Eleve, coeur, curriculum vitae", "Élève, cœur, curriculum vitæ.", Languages.FRENCH))
        assertFalse(matchesDictation("Non j'habite à Paris", sentence, Languages.FRENCH))
        assertFalse(matchesDictation("Non habite à Lyon", sentence, Languages.FRENCH))
    }

    @Test
    fun dictationDiffKeepsLaterWordsAlignedAndMarksChanges() {
        val sentence = "Non, j’habite à Lyon."
        val spelling = dictationDiff("NON, j'habite a Lyon!", sentence, Languages.FRENCH)
        assertTrue(spelling.all { it.matches })
        assertEquals(DictationWord("a", "à", matches = true), spelling[2])

        val missing = dictationDiff("Non, j’habite Lyon", sentence, Languages.FRENCH)
        assertEquals(listOf(DictationWord(null, "à")), missing.filterNot { it.matches })

        val extra = dictationDiff("Non, j’habite ici à Lyon", sentence, Languages.FRENCH)
        assertEquals(listOf(DictationWord("ici", null)), extra.filterNot { it.matches })

        val wrong = dictationDiff("Non, j’habite à Paris", sentence, Languages.FRENCH)
        assertEquals(listOf(DictationWord("Paris", "Lyon")), wrong.filterNot { it.matches })
    }

    @Test
    fun choicesAndTilesAreDeterministicAndContainTheAnswer() = runTest {
        val lesson = pilot()
        val steps = lessonSteps(lesson, "fa")
        assertEquals(steps, lessonSteps(lesson, "fa"))

        val meaning = assertIs<LessonExercise.MeaningChoice>(assertIs<LessonStep.Exercise>(steps[1]).spec)
        val meaningTurn = lesson.turns.first { it.id == meaning.turnId }
        assertEquals(3, meaning.options.distinct().size)
        assertEquals(meaningTurn.persian, meaning.options[meaning.correct])
        assertTrue((1..12).any { suffix ->
            val other = lessonSteps(lesson.copy(id = "${lesson.id}.$suffix"), "fa")[1] as LessonStep.Exercise
            (other.spec as LessonExercise.MeaningChoice).options != meaning.options
        })

        val fill = assertIs<LessonExercise.FillBlank>(assertIs<LessonStep.Exercise>(steps[3]).spec)
        assertEquals(3, fill.options.distinct().size)
        assertEquals(fill.word, fill.options[fill.correct])
        assertEquals(lesson.turns.first { it.id == fill.turnId }.french, fill.template.replace("_____", fill.word))
        assertEquals(listOf(fill.word), fill.reviewWords)
        assertTrue(fill.why.contains("habiter"))

        val build = assertIs<LessonExercise.BuildSentence>(assertIs<LessonStep.Exercise>(steps[6]).spec)
        assertNotEquals(build.sentence, build.tokens.joinToString(" "))
        assertEquals(build.sentence.split(' ').sorted(), build.tokens.sorted())
    }

    @Test
    fun usesLocalizedTranslationsAndPrefersMatchingReorderTiles() = runTest {
        val lesson = pilot()
        val first = lesson.turns.first().copy(persianI18n = mapOf("en" to "Hello, I’m Lina."))
        val sentence = lesson.turns[4].french
        val tokens = sentence.split(' ').reversed()
        val reorder = ReorderExercise("reorder", sentence, tokens, mapOf("fa" to lesson.usageNoteFa))
        val revised = lesson.copy(
            turns = listOf(first) + lesson.turns.drop(1),
            questions = lesson.questions + DialogueQuestion(reorder.id, reorder = reorder),
        )
        val steps = lessonSteps(revised, "en")
        val meaning = assertIs<LessonExercise.MeaningChoice>(assertIs<LessonStep.Exercise>(steps[1]).spec)
        assertEquals(first.persianI18n.getValue("en"), meaning.options[meaning.correct])
        val build = assertIs<LessonExercise.BuildSentence>(assertIs<LessonStep.Exercise>(steps[6]).spec)
        assertEquals(tokens, build.tokens)
    }

    @Test
    fun elidedGapKeepsThePrefixAndRespectsWordBoundaries() = runTest {
        val lesson = pilot()
        val revised = lesson.copy(vocabulary = lesson.vocabulary + listOf(
            VocabularyPair("habi", lesson.usageNoteFa),
            VocabularyPair("J'habite", lesson.usageNoteFa),
        ))
        val step = assertIs<LessonStep.Exercise>(lessonSteps(revised, "fa")[3])
        val blank = assertIs<LessonExercise.FillBlank>(step.spec)
        assertEquals("habite", blank.word)
        assertEquals("Non, j’_____ à Lyon. Et toi ?", blank.template)
        assertTrue(blank.options.all { option -> option.all { it.isLetter() && !it.isUpperCase() } })
    }

    @Test
    fun skipsMeaningChoiceWithFewerThanThreeDistinctMeanings() = runTest {
        val lesson = pilot()
        for (distinct in 1..2) {
            val revised = lesson.copy(turns = lesson.turns.mapIndexed { index, turn ->
                turn.copy(persian = "معنی ${index % distinct}", persianI18n = emptyMap())
            })
            val steps = lessonSteps(revised, "fa")
            assertEquals(LessonStep.Dialogue(2, 4), steps[1])
            assertTrue(steps.none { it is LessonStep.Exercise && it.spec is LessonExercise.MeaningChoice })
        }
    }

    @Test
    fun fallsBackToMeaningChoiceWhenTheBlankHasOnlyOneDistractor() = runTest {
        val lesson = pilot()
        val revised = lesson.copy(
            vocabulary = listOf("habite", "parler", "New York", "ville2").map { VocabularyPair(it, "معنی") },
        )
        val step = assertIs<LessonStep.Exercise>(lessonSteps(revised, "fa")[3])
        assertIs<LessonExercise.MeaningChoice>(step.spec)
    }

    @Test
    fun skipsRepeatedBlankAndMatchesCapitalizationInTheNextTurn() = runTest {
        val lesson = pilot()
        val revised = lesson.copy(
            questions = lesson.questions.take(2),
            turns = lesson.turns.mapIndexed { index, turn ->
                when (index) {
                    2 -> turn.copy(french = "Paris, Paris !")
                    3 -> turn.copy(french = "Paris est loin.")
                    else -> turn
                }
            },
            vocabulary = listOf("Paris", "bordeaux", "lyon", "New York", "ville2").map { VocabularyPair(it, "شهر") },
        )
        val step = assertIs<LessonStep.Exercise>(lessonSteps(revised, "fa")[3])
        val blank = assertIs<LessonExercise.FillBlank>(step.spec)
        assertEquals(revised.turns[3].id, blank.turnId)
        assertEquals(setOf("Paris", "Bordeaux", "Lyon"), blank.options.toSet())
    }

    @Test
    fun buildsStepsForOtherLessonsAndFallsBackWithoutMatchingVocabulary() = runTest {
        val other = bundle().lessons.first { it.id !in interactivePilotLessonIds }
        assertEquals(LessonStep.Summary, lessonSteps(other, "fa").last())

        val lesson = pilot()
        val noMatch = lesson.copy(vocabulary = lesson.vocabulary.mapIndexed { index, pair ->
            pair.copy(french = "zzzzz$index")
        })
        val exercise = assertIs<LessonStep.Exercise>(lessonSteps(noMatch, "fa")[3])
        assertIs<LessonExercise.MeaningChoice>(exercise.spec)
    }

    @Test
    fun scoresOnlyGradeableStepsAndCountsComprehensionSeparately() = runTest {
        val steps = lessonSteps(pilot(), "fa")
        val draft = LessonQuestionDraft(answers = mapOf(
            "r0" to "1", "r1" to "1", "r3" to "0", "r4" to "1", "r6" to "1", "r8" to "1", "r9" to "no", "q1" to "yes",
        ))
        val results = stepResults(draft)
        assertEquals(mapOf(0 to true, 1 to true, 3 to false, 4 to true, 6 to true, 8 to true), results)
        val score = score(steps, results)
        assertEquals(4, score.correct)
        assertEquals(8, score.total)
        assertEquals(40, score.points)
        assertEquals(1, score.comprehensionCorrect)
        assertEquals(1, streakBefore(steps, results, 3))
        assertEquals(0, streakBefore(steps, results, 4))
        assertEquals(2, streakBefore(steps, results, 8))
        assertEquals(0, streakBefore(steps, results, 10))
        val fill = (steps[3] as LessonStep.Exercise).spec as LessonExercise.FillBlank
        assertEquals(listOf(fill.word), wrongWords(steps, results))
        assertEquals(0.5f, lessonProgressFraction(stepIndex = 6, stepCount = steps.size))
    }

    @Test
    fun repeatGoodAddsACorrectResultAndSkipLeavesScoreAndStreakAlone() {
        val steps = listOf(
            LessonStep.Comprehension(0),
            LessonStep.RepeatSentence(DialogueTurn("greeting", "Lina", "Enchantée !", "خوشوقتم!")),
            LessonStep.Summary,
        )
        val repeat = 1
        val results = mapOf(repeat - 1 to true)
        val good = results + (repeat to true)
        val skipped = score(steps, results)
        val accepted = score(steps, good)
        assertEquals(skipped.copy(correct = skipped.correct + 1, total = skipped.total + 1), accepted)
        assertEquals(skipped.points + 10, accepted.points)
        assertEquals(1, streakBefore(steps, results, repeat + 1))
        assertEquals(2, streakBefore(steps, good, repeat + 1))
    }

    @Test
    fun restoresRepeatFeedbackAndDraftsThatAdvancedWithGoodOrSkip() = runTest {
        val steps = lessonSteps(pilot(), "fa")
        val before = mapOf("r1" to "1", "r3" to "0", "r4" to "1", "r6" to "1")
        val accepted = LessonQuestionDraft(step = 7, answers = before + ("r7" to "1"), checked = true)
        val advanced = accepted.copy(step = 8, checked = false)
        val skipped = advanced.copy(answers = before)
        for (draft in listOf(accepted, advanced, skipped)) {
            assertEquals(draft, restoreInteractiveDraft(steps, draft))
        }
        assertEquals(LessonQuestionDraft(), restoreInteractiveDraft(steps, accepted.copy(answers = before)))
        assertEquals(
            LessonQuestionDraft(),
            restoreInteractiveDraft(steps, advanced.copy(answers = before + ("r7" to "0"))),
        )
    }

    @Test
    fun clampsNegativeStepsAndRestartsDraftsAtOrPastSummary() {
        assertEquals(0, resolveStartStep(11, null))
        assertEquals(0, resolveStartStep(11, LessonQuestionDraft(step = -3)))
        assertEquals(7, resolveStartStep(11, LessonQuestionDraft(step = 7)))
        assertEquals(9, resolveStartStep(11, LessonQuestionDraft(step = 9)))
        assertEquals(0, resolveStartStep(11, LessonQuestionDraft(step = 10)))
        assertEquals(0, resolveStartStep(11, LessonQuestionDraft(step = 100)))
        assertEquals(0, resolveStartStep(0, LessonQuestionDraft(step = 2)))
    }

    @Test
    fun oldDraftDefaultsToFirstStep() {
        val draft = Json.decodeFromString<LessonQuestionDraft>(
            """{"questionId":"q1","answers":{"q1":"a"},"checked":true}""",
        )
        assertEquals(LessonQuestionDraft("q1", mapOf("q1" to "a"), checked = true, step = 0), draft)
        assertTrue(stepResults(draft).isEmpty())
    }

    @Test
    fun rejectsOutOfRangeStepsAndInvalidResultKeysInSavedDrafts() {
        val steps = listOf(LessonStep.Dialogue(0, 1), LessonStep.Comprehension(0), LessonStep.Comprehension(1), LessonStep.Summary)
        val valid = LessonQuestionDraft(step = 2, answers = mapOf("r1" to "1"))
        assertEquals(valid, restoreInteractiveDraft(steps, valid))
        for (invalid in listOf(
            valid.copy(step = -1),
            valid.copy(step = 3),
            valid.copy(step = 99),
            valid.copy(answers = mapOf("rgarbage" to "1")),
            valid.copy(answers = valid.answers + ("r01" to "1")),
            valid.copy(answers = valid.answers + ("r0" to "0")),
            valid.copy(answers = valid.answers + ("r99" to "1")),
        )) {
            assertEquals(LessonQuestionDraft(), restoreInteractiveDraft(steps, invalid))
        }
    }

    @Test
    fun finishesOnlyAtSummaryAndOnlyUntilRecorded() {
        assertTrue(!shouldFinish(recorded = false, atSummary = false))
        var recorded = false
        var finishes = 0
        repeat(2) {
            if (shouldFinish(recorded, atSummary = true)) {
                finishes++
                recorded = true
            }
        }
        assertEquals(1, finishes)
    }
}
