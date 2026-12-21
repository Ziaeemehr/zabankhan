package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.lang.Languages
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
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
        assertEquals(null, lesson.practiceMode)
        assertTrue(lesson.exerciseSpecs.isEmpty())
        val steps = lessonSteps(lesson, "fa")

        assertEquals(LessonStep.Dialogue(0, 2), steps[0])
        assertIs<LessonExercise.MeaningChoice>(assertIs<LessonStep.Exercise>(steps[1]).spec)
        assertEquals(LessonStep.Dialogue(2, 4), steps[2])
        assertIs<LessonExercise.FillBlank>(assertIs<LessonStep.Exercise>(steps[3]).spec)
        assertEquals(LessonStep.Dialogue(4, 6), steps[4])
        val dictation = assertIs<LessonExercise.Dictation>(assertIs<LessonStep.Exercise>(steps[5]).spec)
        assertEquals(lesson.turns[4].id, dictation.turnId)
        assertEquals(lesson.turns[4].french, dictation.sentence)
        val shortest = lesson.turns.filter { it.french.split(' ').size in 2..8 }.minBy { it.french.split(' ').size }
        assertEquals(LessonStep.RepeatSentence(shortest), steps[6])
        assertEquals(lesson.questions.indices.map { LessonStep.Comprehension(it) }, steps.drop(7).dropLast(1))
        assertEquals(LessonStep.Summary, steps.last())
        assertEquals(1, steps.count { it == LessonStep.Summary })
    }

    @Test
    fun authoredClosedChoiceSpecsAreReadFromJsonAndReplaceGeneratedExercises() = runTest {
        val original = pilot()
        val authored = original.copy(
            practiceMode = "guided",
            exerciseSpecs = listOf(LessonExerciseSpec(
                id = "meaning.authored", type = "multiple_choice", skill = "listening",
                sourceTurnIds = listOf(original.turns[1].id), prompt = "What did Lina say?",
                options = listOf("I live in Lyon", "I live in Paris"), acceptedAnswers = listOf("I live in Lyon"),
                feedback = "Lina said she lives in Lyon.", reviewOf = listOf("habite"),
            )),
        )
        val decoded = Json.decodeFromString<DialoguePreviewLesson>(Json.encodeToString(authored))
        val steps = lessonSteps(decoded, "fa")
        val exercise = assertIs<LessonExercise.MeaningChoice>(steps.filterIsInstance<LessonStep.Exercise>().single().spec)
        assertEquals("What did Lina say?", exercise.french)
        assertEquals(listOf("I live in Lyon", "I live in Paris"), exercise.options)
        assertEquals(0, exercise.correct)
        assertEquals(listOf("Lina said she lives in Lyon."), exercise.why)
        assertEquals(listOf("habite"), exercise.reviewWords)
        assertEquals(decoded.turns[1].id, exercise.turnId)
    }

    @Test
    fun a1LessonsAreInteractiveAndDraftsResumeAtBothSteps() = runTest {
        val lesson = pilot()
        assertTrue(lesson.isInteractive())
        assertTrue(lesson.copy(level = "A2").isInteractive())
        assertFalse(lesson.copy(level = "B1").isInteractive())
        assertFalse(lesson.copy(level = "B2").isInteractive())
        val steps = lessonSteps(lesson, "fa")
        val draft = LessonQuestionDraft(step = 3, answers = mapOf("r1" to "1", ACTIVE_ANSWER to "Non"))
        assertEquals(draft, restoreInteractiveDraft(steps, draft))
        val repeatDraft = LessonQuestionDraft(step = 6, answers = mapOf("r1" to "1", "r3" to "0", "r5" to "1"))
        assertEquals(repeatDraft, restoreInteractiveDraft(steps, repeatDraft))
        // A draft saved under an older step order no longer matches and restarts.
        val stale = LessonQuestionDraft(step = 4, answers = mapOf("r1" to "1", "r3" to "0", ACTIVE_ANSWER to "Non"))
        assertEquals(LessonQuestionDraft(), restoreInteractiveDraft(steps, stale))
    }

    private fun turn(id: Int, text: String) = DialogueTurn("t$id", "A", text, "معنی $id")

    private fun synthetic(language: String, turns: List<String>, vocabulary: List<String>) = DialoguePreviewLesson(
        id = "$language.a1.synthetic", targetLanguage = language, titleFr = "T", objectiveFr = "O",
        turns = turns.mapIndexed(::turn), vocabulary = vocabulary.map { VocabularyPair(it, "معنی") },
        usageNoteFa = "یادداشت",
        questions = listOf(0, 1).map { i ->
            ReorderExercise("q$i", turns[i], turns[i].split(' ').reversed(), mapOf("fa" to "توضیح")).let {
                DialogueQuestion(it.id, reorder = it)
            }
        },
        generation = "llm", status = "draft", unitId = "u", order = 1,
    )

    private fun kinds(steps: List<LessonStep>) = steps.map {
        when (it) {
            is LessonStep.Dialogue -> 'D'
            is LessonStep.Exercise -> when (it.spec) {
                is LessonExercise.MeaningChoice -> 'M'
                is LessonExercise.FillBlank -> 'F'
                is LessonExercise.Dictation -> 'T'
                is LessonExercise.BuildSentence -> 'B'
            }
            is LessonStep.RepeatSentence -> 'R'
            is LessonStep.Comprehension -> 'Q'
            LessonStep.Summary -> 'S'
        }
    }.joinToString("")

    @Test
    fun rotatesExerciseTypesAndPlacesOneRepeatForFrenchAndEnglish() {
        val french = synthetic(
            "fr",
            listOf("Bonjour, je m’appelle Lina.", "Enchantée, moi c’est Paul.", "J’habite à Lyon maintenant.", "Moi, j’habite à Nice.",
                "Nous travaillons ensemble ici.", "Vous travaillez beaucoup aussi.", "Merci beaucoup pour tout.", "À demain mon ami."),
            listOf("appelle", "habite", "travaillons", "Lyon"),
        )
        val english = synthetic(
            "en",
            listOf("Hello, my name is Lina.", "Nice to meet you, I am Paul.", "I live in London now.", "I live near the station.",
                "We work together here.", "You work very hard today.", "Thank you.", "See you tomorrow."),
            listOf("live", "work", "London", "station"),
        )
        for (lesson in listOf(french, english)) {
            val steps = lessonSteps(lesson, "fa")
            assertEquals("DMDFDTDBRQQS", kinds(steps), lesson.id)
            assertEquals(1, steps.count { it is LessonStep.RepeatSentence })
            val repeat = steps.filterIsInstance<LessonStep.RepeatSentence>().single().turn
            assertEquals(lesson.turns.filter { it.french.split(' ').size in 2..8 }.minBy { it.french.split(' ').size }, repeat)
            assertEquals(steps, lessonSteps(lesson, "fa"))
        }
    }

    @Test
    fun skipsFillBlankWhenNoVocabularyMatchesAndDoesNotRepeatTypes() {
        val lesson = synthetic(
            "en",
            listOf("Hello, my name is Lina.", "Nice to meet you, I am Paul.", "I live in London now.", "I live near the station.",
                "We work together here.", "You work very hard today.", "Thank you.", "See you tomorrow."),
            listOf("zzzzz", "yyyyy", "xxxxx", "wwwww"),
        )
        val skipped = mutableListOf<String>()
        val steps = lessonSteps(lesson, "fa") { skipped += it }
        assertEquals("DMDTDBDBRQQS", kinds(steps))
        assertTrue(steps.none { it is LessonStep.Exercise && it.spec is LessonExercise.FillBlank })
        assertEquals(listOf("chunk1:fill", "chunk3:fill"), skipped)
        assertEquals(1, steps.count { it is LessonStep.RepeatSentence })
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

        val long = lessonSteps(lesson.copy(turns = lesson.turns + lesson.turns.take(2).map { it.copy(id = "x${it.id}") }), "fa")
        val build = long.filterIsInstance<LessonStep.Exercise>().map { it.spec }.filterIsInstance<LessonExercise.BuildSentence>().single()
        assertNotEquals(build.sentence, build.tokens.joinToString(" "))
        assertEquals(build.sentence.split(' ').sorted(), build.tokens.sorted())
    }

    @Test
    fun usesLocalizedTranslationsAndPrefersMatchingReorderTiles() = runTest {
        val lesson = pilot()
        val first = lesson.turns.first().copy(persianI18n = mapOf("en" to "Hello, I’m Lina."))
        val extra = lesson.turns.subList(2, 4).mapIndexed { i, t -> t.copy(id = "extra$i") }
        val sentence = extra[0].french
        val tokens = sentence.split(' ').reversed()
        val reorder = ReorderExercise("reorder", sentence, tokens, mapOf("fa" to lesson.usageNoteFa))
        val revised = lesson.copy(
            turns = listOf(first) + lesson.turns.drop(1) + extra,
            questions = lesson.questions + DialogueQuestion(reorder.id, reorder = reorder),
        )
        val steps = lessonSteps(revised, "en")
        val meaning = assertIs<LessonExercise.MeaningChoice>(assertIs<LessonStep.Exercise>(steps[1]).spec)
        assertEquals(first.persianI18n.getValue("en"), meaning.options[meaning.correct])
        val build = steps.filterIsInstance<LessonStep.Exercise>().map { it.spec }
            .filterIsInstance<LessonExercise.BuildSentence>().single()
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
            assertIs<LessonStep.Exercise>(steps[1])
            assertTrue(steps.none { it is LessonStep.Exercise && it.spec is LessonExercise.MeaningChoice })
        }
    }

    @Test
    fun fallsBackToDictationWhenTheBlankHasOnlyOneDistractor() = runTest {
        val lesson = pilot()
        val revised = lesson.copy(
            vocabulary = listOf("habite", "parler", "New York", "ville2").map { VocabularyPair(it, "معنی") },
        )
        val step = assertIs<LessonStep.Exercise>(lessonSteps(revised, "fa")[3])
        assertIs<LessonExercise.Dictation>(step.spec)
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
        val other = pilot().copy(level = "A2")
        assertEquals(LessonStep.Summary, lessonSteps(other, "fa").last())

        val lesson = pilot()
        val noMatch = lesson.copy(vocabulary = lesson.vocabulary.mapIndexed { index, pair ->
            pair.copy(french = "zzzzz$index")
        })
        val exercise = assertIs<LessonStep.Exercise>(lessonSteps(noMatch, "fa")[3])
        assertIs<LessonExercise.Dictation>(exercise.spec)
    }

    @Test
    fun scoresOnlyGradeableStepsAndCountsComprehensionSeparately() = runTest {
        val steps = lessonSteps(pilot(), "fa")
        val draft = LessonQuestionDraft(answers = mapOf(
            "r0" to "1", "r1" to "1", "r3" to "0", "r5" to "1", "r7" to "1", "r8" to "no", "q1" to "yes",
        ))
        val results = stepResults(draft)
        assertEquals(mapOf(0 to true, 1 to true, 3 to false, 5 to true, 7 to true), results)
        val score = score(steps, results)
        assertEquals(3, score.correct)
        assertEquals(10, score.total)
        assertEquals(30, score.points)
        assertEquals(1, score.comprehensionCorrect)
        assertEquals(1, streakBefore(steps, results, 3))
        assertEquals(0, streakBefore(steps, results, 5))
        assertEquals(2, streakBefore(steps, results, 8))
        assertEquals(0, streakBefore(steps, results, 10))
        val fill = (steps[3] as LessonStep.Exercise).spec as LessonExercise.FillBlank
        assertEquals(listOf(fill.word), wrongWords(steps, results))
        assertEquals(6f / 14, lessonProgressFraction(stepIndex = 6, stepCount = steps.size))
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
        val before = mapOf("r1" to "1", "r3" to "0", "r5" to "1")
        val accepted = LessonQuestionDraft(step = 6, answers = before + ("r6" to "1"), checked = true)
        val advanced = accepted.copy(step = 7, checked = false)
        val skipped = advanced.copy(answers = before)
        for (draft in listOf(accepted, advanced, skipped)) {
            assertEquals(draft, restoreInteractiveDraft(steps, draft))
        }
        assertEquals(LessonQuestionDraft(), restoreInteractiveDraft(steps, accepted.copy(answers = before)))
        assertEquals(
            LessonQuestionDraft(),
            restoreInteractiveDraft(steps, advanced.copy(answers = before + ("r6" to "0"))),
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

    @Test
    fun lessonPassNeedsSeventyPercent() {
        assertTrue(passesLesson(7, 10))
        assertFalse(passesLesson(6, 10))
        assertTrue(passesLesson(0, 0))
        assertTrue(passesLesson(3, 4))
        assertFalse(passesLesson(2, 4))
    }
}
