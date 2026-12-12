package com.ziaee.zabankhan.learning

import com.ziaee.zabankhan.lang.Languages
import com.ziaee.zabankhan.lang.wordAt
import com.ziaee.zabankhan.ui.reader.LessonSection
import com.ziaee.zabankhan.ui.reader.paragraphs
import kotlinx.serialization.encodeToString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Reads a file under `files/learning/`. */
internal expect fun readDialoguePreviewFixture(path: String): String

class DialoguePreviewTest {
    @Test
    fun questionPromptsPreferTargetLanguageAndFallBackForLegacyPacks() {
        assertEquals("Choisissez le mot.", questionPrompt("fr", mapOf("fr" to "Choisissez le mot.", "fa" to "واژه را انتخاب کنید."), "fa"))
        assertEquals("واژه را انتخاب کنید.", questionPrompt("fr", mapOf("fa" to "واژه را انتخاب کنید."), "fa"))
        assertEquals("Pick a word.", questionPrompt("de", mapOf("en" to "Pick a word."), "en"))
        assertEquals("Prompt", questionPrompt("fr", mapOf("fr" to " ", "fa" to "Prompt"), "en"))
    }

    @Test
    fun isolatesFrenchRunsInPersianAndPreservesWordLookup() {
        val text = isolateLtrRuns("در گفت‌وگوی دوستانه، «Et toi ?» برای ...")
        assertEquals("در گفت‌وگوی دوستانه، «\u2066Et toi ?\u2069» برای ...", text)
        assertEquals("toi", wordAt(text, text.indexOf("toi"), Languages.FRENCH)?.text)
        assertEquals(
            "بگو \u20662 cafés, s’il vous plaît !\u2069 و بعد \u2066merci\u2069 را بگو",
            isolateLtrRuns("بگو 2 cafés, s’il vous plaît ! و بعد merci را بگو"),
        )
        // Hyphenated numbers must stay inside one run, or the phrase is reordered on screen.
        assertEquals(
            "بگویید «⁦À dix-huit heures, je ne peux pas⁩».",
            isolateLtrRuns("بگویید «À dix-huit heures, je ne peux pas»."),
        )
    }

    @Test
    fun preservesPersianOnlyAndFrenchFirstLines() {
        val persian = "«۳» در گفت‌وگوی دوستانه"
        val french = "«Et toi ?» یعنی و تو؟"
        assertEquals(persian, isolateLtrRuns(persian))
        assertEquals(french, isolateLtrRuns(french))
    }

    @Test
    fun leavesPreviouslyIsolatedTextUnchanged() {
        val isolated = isolateLtrRuns("بگو merci !")
        assertEquals(isolated, isolateLtrRuns(isolated))
        val mixed = "بگو \u2068merci\u2069 و salut"
        assertEquals(mixed, isolateLtrRuns(mixed))
    }

    /** The whole bundled content; [edit] rewrites each unit file's JSON text first. */
    private suspend fun bundle(edit: (String) -> String = { it }) = loadDialogueBundle({ path ->
        readDialoguePreviewFixture(path).let { if (path == "index.json") it else edit(it) }
    })

    private suspend fun firstUnitFile() = readDialoguePreviewFixture(DialoguePreviewIndex.fromJson(readDialoguePreviewFixture("index.json")).units.first().file)

    @Test fun cafeCorrectionReplacesSavedGrammarInPlace() = kotlinx.coroutines.test.runTest {
        val edits = strictJson.decodeFromString<Map<String, LessonEditorialCorrection>>(
            readDialoguePreviewFixture("editorial-corrections.json"),
        )
        val correction = edits.getValue("fr.a1.cafe")
        val original = bundle().lessons.first().copy(
            id = "fr.a1.cafe",
            grammarTips = listOf(GrammarTip(tipFa = correction.tips.single().before,
                examplesFr = listOf("Un café, s’il vous plaît.", "Une eau, merci."))),
        )
        val revised = correction.applyTo(original)
        assertEquals(original.turns, revised.turns)
        assertTrue(revised.grammarTips.single().tipFa.contains("De l’eau"))
        val oldParts = paragraphs(original.asMarkdown(), original.externalKey)
        val replaced = oldParts.map { part ->
            revised.correctedBlocks[part.text]?.let(part::withLessonReplacement) ?: part
        }
        assertEquals(oldParts.map { it.offset }, replaced.map { it.offset })
        assertTrue(replaced.any { it.block.plainText == "Un verre d’eau, s’il vous plaît." })
        assertEquals(
            paragraphs(revised.asMarkdown(), revised.externalKey).map { it.block },
            replaced.map { it.block },
        )
        replaced.zip(oldParts).forEach { (rendered, old) ->
            assertTrue(rendered.sourceOffsets.all { it in old.offset until (old.offset + old.text.length) })
        }
    }

    @Test fun questionCorrectionsApplyToLessonAndUnitAndRespectNewerRevisions() = kotlinx.coroutines.test.runTest {
        val edits = strictJson.decodeFromString<QuestionEditorialCorrections>(
            readDialoguePreviewFixture("question-editorial-corrections.json"),
        )
        assertEquals(setOf("A1", "A2", "B1"), edits.questions.values.map { it.choice.level }.toSet())
        val lessonEdit = edits.questions.getValue("fr.a1.meubles.q2")
        val unitEdit = edits.questions.getValue("fr.a1.u3.review.application")
        fun previous(question: DialogueQuestion): DialogueQuestion {
            val text = strictJson.encodeToString(question).replace(
                "\"revision\":${question.choice.revision}", "\"revision\":${question.choice.revision - 1}",
            )
            return strictJson.decodeFromString(text)
        }
        val original = bundle()
        val lesson = original.lessons.first()
        val unit = original.units.first { it.id == lesson.unitId }
        val sample = DialoguePreviewBundle(
            listOf(unit.copy(reviewQuestions = listOf(previous(unitEdit)))),
            listOf(lesson.copy(questions = listOf(previous(lessonEdit), lesson.questions.first()))),
        )
        val revised = edits.applyTo(sample)
        assertEquals(lessonEdit, revised.lessons.single().questions.first())
        assertEquals(unitEdit, revised.units.single().reviewQuestions.single())
        assertEquals(revised, edits.applyTo(revised))
        assertEquals(lesson.questions.first(), revised.lessons.single().questions.last())
    }

    @Test fun vocabularySupplementsMatchDialogueAndPreserveSavedOffsets() = kotlinx.coroutines.test.runTest {
        val original = bundle()
        val supplements = strictJson.decodeFromString<Map<String, List<VocabularyPair>>>(
            readDialoguePreviewFixture("vocabulary-supplements.json")
        )
        val augmented = original.withVocabularySupplements(supplements)
        assertEquals(augmented, augmented.withVocabularySupplements(supplements))
        for ((old, updated) in original.lessons.zip(augmented.lessons)) {
            val added = updated.vocabulary.drop(old.vocabulary.size)
            assertTrue(added.isNotEmpty())
            val oldBody = old.asMarkdown()
            val extended = updated.appendMissingVocabulary(oldBody)
            assertTrue(extended.startsWith(oldBody))
            assertEquals(extended, updated.appendMissingVocabulary(extended))
            assertTrue(added.all { it.french in extended.removePrefix(oldBody) })

            val matcher = com.ziaee.zabankhan.ui.reader.lessonPhraseHighlighter(
                updated.vocabulary.map { it.french },
                com.ziaee.zabankhan.lang.Languages.FRENCH,
            )
            val matches = updated.turns.flatMap { turn ->
                matcher.findMatches(turn.french).map { turn.french.substring(it.range).lowercase() }
            }
            assertTrue(added.all { it.french.lowercase() in matches }, matches.toString())
        }
    }

    @Test
    fun bundledPreviewHasValidDraftLessonsAndFiltersByTargetLanguage() = kotlinx.coroutines.test.runTest {
        val bundle = bundle()
        assertTrue(bundle.lessons.isNotEmpty())
        assertTrue(bundle.lessons.all { it.generation == "llm" && it.status == "draft" })
        assertEquals(bundle.lessons.count { it.targetLanguage == "fr" }, bundle.forLanguage("fr").size)
        assertTrue(bundle.forLanguage("fr").all { it.targetLanguage == "fr" })
        assertTrue(bundle.forLanguage("de").isEmpty())
        bundle.lessons.forEach { lesson ->
            assertTrue(lesson.turns.size in 6..10)
            assertEquals(lesson.turns.size, lesson.turns.map { it.id }.toSet().size)
            assertTrue(lesson.turns.all { it.speaker.isNotBlank() && it.french.isNotBlank() && it.persian.isNotBlank() })
            assertTrue(lesson.vocabulary.size in 4..6)
            assertTrue(lesson.questions.size >= 2)
            assertTrue(lesson.usageNoteFa.isNotBlank())
            lesson.questions.forEach { question ->
                val exercise = question.exercise ?: return@forEach
                assertEquals(lesson.targetLanguage, exercise.targetLanguage)
                if (BLANK_MARK !in exercise.stimulus) assertTrue(lesson.turns.any { exercise.stimulus in it.french })
                assertEquals(1, exercise.options.keys.count { exercise.evaluate(it)?.isCorrect == true })
                assertTrue(exercise.options.keys.all { requireNotNull(exercise.evaluate(it)).feedback.isNotBlank() })
            }
        }
    }

    @Test
    fun legacyDialogueUsesPersianAsDefaultAndEnglishFallback() = kotlinx.coroutines.test.runTest {
        val lesson = DialogueUnitFile.fromJson(firstUnitFile()).lessons.first()
        val line = "**Lina** — Bonjour ! Je m’appelle Lina. Et toi ?"
        val persian = "سلام! من لینا هستم. تو چطور؟"
        assertEquals(persian, lesson.linesByBlock().getValue(line).translation)
        assertEquals(persian, lesson.linesByBlock("en").getValue(line).translation)
        assertTrue("در گفت‌وگوی دوستانه" in lesson.asMarkdown("en"))

        val exercise = lesson.questions.first().choice
        val feedback = "لینا در پاریس زندگی می‌کند؛ نوئه می‌گوید لیون."
        assertEquals(feedback, exercise.evaluate("paris")?.feedback)
        assertEquals(feedback, exercise.evaluate("paris", "en")?.feedback)
    }

    @Test
    fun dialogueRendersEnglishMeaningWhereTheJsonProvidesIt() = kotlinx.coroutines.test.runTest {
        val raw = firstUnitFile()
            .replaceFirst(
                """"persian": "سلام! من لینا هستم. تو چطور؟"""",
                """"persian": "سلام! من لینا هستم. تو چطور؟", "persianI18n": {"en": "Hello! My name is Lina. And you?"}""",
            )
            .replaceFirst(
                """"persian": "نام داشتن"""",
                """"persian": "نام داشتن", "persianI18n": {"en": "to be called"}""",
            )
            .replaceFirst(
                """"usageNoteFa":""",
                """
                    "grammarTips": [{"tipFa": "نکتهٔ گرامر", "examplesFr": ["Je m’appelle Lina."],
                        "tipI18n": {"en": "Use this expression to introduce yourself."}}],
                    "usageNoteI18n": {"en": "Use «Et toi ?» to ask the same question back."},
                    "usageNoteFa":
                """.trimIndent(),
            )
            .replaceFirst(
                """"distractorFeedback":""",
                """"distractorFeedbackI18n": {"paris": {"en": "Lina lives in Paris. Noé lives in Lyon."}}, "distractorFeedback":""",
            )
            .replaceFirst(
                """"feedback": {""",
                """"feedback": {"en": "Correct. Noé lives in Lyon.",""",
            )

        val lesson = DialogueUnitFile.fromJson(raw).lessons.first()
        val lines = lesson.linesByBlock("en")
        assertEquals("Hello! My name is Lina. And you?", lines.getValue("**Lina** — Bonjour ! Je m’appelle Lina. Et toi ?").translation)
        assertEquals("سلام، من نوئه هستم.", lines.getValue("**Noé** — Salut, moi c’est Noé.").translation)
        assertEquals("to be called", lines.getValue("- **s’appeler**").translation)
        val markdown = lesson.asMarkdown("en")
        assertTrue("Use this expression to introduce yourself." in markdown)
        assertTrue("Use «Et toi ?» to ask the same question back." in markdown)
        assertTrue("نکتهٔ گرامر" in lesson.asMarkdown())

        val exercise = lesson.questions.first().choice
        assertEquals(LearningReadingResult(false, "Lina lives in Paris. Noé lives in Lyon."), exercise.evaluate("paris", "en"))
        assertEquals(LearningReadingResult(true, "Correct. Noé lives in Lyon."), exercise.evaluate("lyon", "en"))
    }

    @Test
    fun downloadedPackPreservesEnglishUnitTitle() {
        val raw = """{"id": "fr.a1.u1", "level": "A1", "titleFr": "Se présenter", "titleFa": "معرفی خود", "order": 1,
            "titleI18n": {"en": "Introduce yourself"}}"""
        val unit = strictJson.decodeFromString<LearningPackUnit>(raw).asDialogueUnit()
        assertEquals("Introduce yourself", meaningText(unit.titleFa, unit.titleI18n, "en"))
        assertEquals("معرفی خود", meaningText(unit.titleFa, unit.titleI18n, "fa"))
    }

    @Test fun studyTasksValidateAndLessonTurnReferencesAreScoped() = kotlinx.coroutines.test.runTest {
        assertFailsWith<IllegalArgumentException> {
            LearningProductionTask("Écrivez.", "بنویسید", "Bonjour", listOf("یکی"))
        }
        assertFailsWith<IllegalArgumentException> {
            LearningListeningTask(listOf("x", "x"), "Que dit-elle ?", mapOf("a" to "Oui", "b" to "Non"), "a")
        }
        val source = bundle()
        val lesson = source.lessons.first()
        val legacyJson = kotlinx.serialization.json.Json { explicitNulls = false }.encodeToString(lesson.copy(study = null))
        assertNull(strictJson.decodeFromString<DialoguePreviewLesson>(legacyJson).study)
        val study = LearningStudy(
            listOf("Je peux saluer.", "Je peux me présenter."), listOf("Saluer une personne."),
            production = LearningProductionTask("Présentez-vous.", "خودتان را معرفی کنید.", "Je m'appelle Léa.", listOf("Je dis mon nom.", "Je salue.")),
            listening = LearningListeningTask(listOf(lesson.turns.first().id), "Comment s'appelle-t-elle ?", mapOf("a" to "Lina", "b" to "Noé"), "a"),
        )
        assertFailsWith<IllegalArgumentException> {
            DialoguePreviewBundle(source.units, source.lessons.map { if (it.id == lesson.id) it.copy(study = study.copy(listening = study.listening.copy(turnIds = listOf("missing")))) else it })
        }
        assertFailsWith<IllegalArgumentException> {
            DialoguePreviewBundle(source.units, source.lessons.map { if (it.id == lesson.id) it.copy(study = study.copy(reviewOf = listOf("missing"))) else it })
        }
        assertFailsWith<IllegalArgumentException> {
            DialoguePreviewBundle(source.units, source.lessons.map { if (it.id == lesson.id) it.copy(study = study.copy(reviewOf = listOf(lesson.id))) else it })
        }
        val later = source.lessonsIn(lesson.targetLanguage, lesson.unitId).firstOrNull { it.order > lesson.order }
        if (later != null) {
            assertFailsWith<IllegalArgumentException> {
                DialoguePreviewBundle(source.units, source.lessons.map {
                    if (it.id == lesson.id) it.copy(study = study.copy(reviewOf = listOf(later.id))) else it
                })
            }
            val laterStudy = study.copy(
                reviewOf = listOf(lesson.id),
                listening = study.listening.copy(turnIds = listOf(later.turns.first().id)),
            )
            val valid = DialoguePreviewBundle(source.units, source.lessons.map {
                if (it.id == later.id) it.copy(study = laterStudy) else it
            })
            assertEquals(listOf(lesson.id), valid.lessons.first { it.id == later.id }.study?.reviewOf)
        }
        assertFailsWith<IllegalArgumentException> {
            val unit = source.units.first { it.id == lesson.unitId }.copy(reviewQuestions = lesson.questions)
            DialoguePreviewBundle(source.units.map { if (it.id == unit.id) unit else it }, source.lessons)
        }
        assertFailsWith<IllegalArgumentException> {
            val duplicate = source.units.first { it.id == lesson.unitId }.copy(
                reviewQuestions = listOf(lesson.questions.first()),
                assessmentQuestions = listOf(lesson.questions.first()),
            )
            DialoguePreviewBundle(source.units.map { if (it.id == duplicate.id) duplicate else it }, source.lessons)
        }
    }

    @Test fun reviewUsesAuthoredQuestionsThenLegacyFallbackAndNewScoreNamespaces() = kotlinx.coroutines.test.runTest {
        val bundle = bundle()
        val unit = bundle.units.first()
        assertEquals(unit.reviewQuestions, unitReviewQuestions(bundle, "fr", unit))
        val legacyUnit = unit.copy(reviewQuestions = emptyList())
        assertEquals(bundle.lessonsIn("fr", unit.id).flatMap { it.questions }, unitReviewQuestions(bundle, "fr", legacyUnit))
        val authored = bundle.lessonsIn("fr", unit.id).first().questions.filter { it.exercise != null }
        assertEquals(authored, unitReviewQuestions(bundle, "fr", unit.copy(reviewQuestions = authored)))
        assertEquals("learning:review:v2:fr:${unit.id}", unitReviewScoreKey("fr", unit.id))
        assertEquals("learning:assessment:v1:fr:A1", levelAssessmentScoreKey("fr", "A1"))
        assertEquals("learning:midcourse:v1:fr:B1", levelAssessmentScoreKey("fr", "b1", midcourse = true))
        assertFalse(unitReviewScoreKey("fr", unit.id) == unit.id)
    }

    @Test fun studyPlaybackPropagatesTtsAndRecordingFailures() = kotlinx.coroutines.test.runTest {
        val lesson = bundle().lessons.first()
        val selected = lesson.turns.take(2)
        val played = mutableListOf<String>()
        val spoken = mutableListOf<Pair<String, String>>()
        playStudyTurns(
            lesson, selected.map { it.id },
            resolveClip = { turn -> if (turn.id == selected.first().id) "${turn.id}.mp3" else null },
            playClip = { played += it },
            speak = { text, language -> spoken += text to language },
        )
        assertEquals(listOf("${selected.first().id}.mp3"), played)
        assertEquals(listOf(selected.last().french to lesson.targetLanguage), spoken)
        val synthesisFailed = try {
            playStudyTurns(lesson, listOf(selected.first().id), { null }, {}) { _, _ ->
                error("synthesis failed")
            }
            false
        } catch (_: IllegalStateException) {
            true
        }
        assertTrue(synthesisFailed)
        val failed = try {
            playStudyTurns(lesson, listOf(selected.first().id), { "clip.mp3" }, { error("playback failed") }, { _, _ -> })
            false
        } catch (_: IllegalStateException) {
            true
        }
        assertTrue(failed)
    }

    @Test
    fun rejectsInvalidEvidenceAndAcceptedOptionKeysAndScoresWithFeedback() = kotlinx.coroutines.test.runTest {
        val raw = firstUnitFile()
        val valid = bundle().lessons.first().questions.first()
        val correct = valid.choice.options.keys.first { valid.choice.evaluate(it)?.isCorrect == true }
        assertTrue(requireNotNull(valid.choice.evaluate(correct)).feedback.isNotBlank())
        assertNull(valid.choice.evaluate("unknown"))
        val wrong = valid.choice.options.keys.first { valid.choice.evaluate(it)?.isCorrect == false }
        assertFalse(requireNotNull(valid.choice.evaluate(wrong)).isCorrect)
        assertFailsWith<IllegalArgumentException> {
            DialogueUnitFile.fromJson(raw.replaceFirst(Regex("\"acceptedOptionIds\"\\s*:\\s*\\[\\s*\""), "\"acceptedOptionIds\":[\"missing_"))
        }
        val evidence = Regex("\"evidence\"\\s*:\\s*\"([^\"]+)\"").find(raw)?.groupValues?.get(1)
        assertTrue(evidence != null)
        assertFailsWith<IllegalArgumentException> {
            DialogueUnitFile.fromJson(raw.replaceFirst(Regex("\"evidence\"\\s*:\\s*\"${Regex.escape(evidence!!)}\""), "\"evidence\":\"not present in dialogue\""))
        }
    }

    @Test
    fun groupsLessonsIntoUnitsAndRejectsUnknownUnit() = kotlinx.coroutines.test.runTest {
        val bundle = bundle()
        val units = bundle.unitsFor("fr", "A1")
        assertTrue(units.isNotEmpty())
        assertEquals(bundle.forLanguage("fr").size, units.sumOf { bundle.lessonsIn("fr", it.id).size })
        assertEquals(bundle.lessonsIn("fr", units.first().id).map { it.order }.sorted(), bundle.lessonsIn("fr", units.first().id).map { it.order })
        assertFailsWith<IllegalArgumentException> {
            bundle { it.replaceFirst("\"unitId\": \"fr.a1.u1\"", "\"unitId\": \"fr.a1.nope\"") }
        }
    }

    @Test
    fun lessonMarkdownStartsWithCoverImageOnlyWhenCoverIsSet() = kotlinx.coroutines.test.runTest {
        val lesson = bundle().lessons.first { it.cover != null }
        assertTrue(lesson.asMarkdown().startsWith("![](epubimg:lessoncover:${lesson.cover})"))
        assertFalse(lesson.copy(cover = null).asMarkdown().contains("!["))
    }

    @Test
    fun lessonMarkdownPlacesTurnImageAfterItsTurnOnly() = kotlinx.coroutines.test.runTest {
        val lesson = bundle().lessons.first()
        assertFalse(lesson.asMarkdown().contains("lessonimg"))
        val turn = lesson.turns[1]
        val markdown = lesson.copy(turns = lesson.turns.map { if (it.id == turn.id) it.copy(image = "pharmacy") else it }).asMarkdown()
        assertTrue(markdown.contains("**${turn.speaker}** — ${turn.french}\n\n![](epubimg:lessonimg:pharmacy)\n\n"))
        assertEquals(1, Regex("lessonimg:").findAll(markdown).count())
        assertFailsWith<IllegalArgumentException> { turn.copy(image = " ") }
    }

    @Test
    fun readerParagraphsMapToTurnIdsInOrderIncludingRepeatedLines() = kotlinx.coroutines.test.runTest {
        val original = bundle().lessons.first { it.turns.size < 10 }
        val first = original.turns.first()
        val second = original.turns[1]
        val lesson = original.copy(
            turns = listOf(first.copy(image = "scene"), first.copy(id = "repeated", image = null)) + original.turns.drop(1),
            usageNoteFa = "**${second.speaker}** — ${second.french}",
        )
        val markdown = lesson.asMarkdown().replace("## Dialogue {#lesson-dialogue}", "## Conversation {#lesson-dialogue}")
        assertTrue("## Conversation {#lesson-dialogue}" in markdown)
        val blocks = paragraphs(markdown, lesson.externalKey)
        val turnsByParagraph = lesson.turnIdsByParagraph(blocks)
        val imageIndex = blocks.indexOfFirst { it.text.contains("lessonimg:scene") }

        assertEquals(lesson.turns.map { it.id }, turnsByParagraph.values.toList())
        assertEquals(first.id, turnsByParagraph[blocks.indexOfFirst { it.block.lessonHeading == LessonSection.DIALOGUE } + 1])
        assertTrue(imageIndex >= 0)
        assertNull(turnsByParagraph[imageIndex])
        assertNull(turnsByParagraph[blocks.lastIndex])
        val edited = markdown.replace("![](epubimg:lessonimg:scene)", "An inserted paragraph.\n\n![](epubimg:lessonimg:scene)")
        assertEquals("repeated", lesson.turnIdsByParagraph(paragraphs(edited, lesson.externalKey))[imageIndex + 2])
        val legacy = lesson.asMarkdown().replace(Regex(" \\{#lesson-[a-z]+}"), "")
        assertEquals(turnsByParagraph, lesson.turnIdsByParagraph(paragraphs(legacy, lesson.externalKey)))
    }

    @Test
    fun linkedGrammarNotesExistAndLegacyIdMapsIntoList() = kotlinx.coroutines.test.runTest {
        val known = Regex("\"id\"\\s*:\\s*\"([^\"]+)\"").findAll(readDialoguePreviewFixture("../fr/grammar/notes.json")).map { it.groupValues[1] }.toSet()
        val lessons = bundle().lessons
        assertTrue(lessons.any { it.linkedGrammarNotes.isNotEmpty() })
        lessons.forEach { lesson -> assertTrue(known.containsAll(lesson.linkedGrammarNotes), "${lesson.id}: ${lesson.linkedGrammarNotes}") }
        val lesson = lessons.first()
        val tip = GrammarTip("tip-note", "t", listOf("Un café."))
        val linked = lesson.copy(grammarNoteIds = listOf("a", "b"), grammarNoteId = "legacy", grammarTips = listOf(tip, tip.copy(noteId = "a"))).linkedGrammarNotes
        assertEquals(listOf("a", "b", "legacy", "tip-note"), linked)
    }

    @Test
    fun suggestedGrammarNotesPreferDistinctCuratedTipsAndFallBackToLegacyLinks() = kotlinx.coroutines.test.runTest {
        val lesson = bundle().lessons.first()
        val curated = lesson.copy(
            grammarNoteIds = (1..14).map { "incidental-$it" },
            grammarTips = listOf(
                GrammarTip("main-a", "t", listOf("Un café.")),
                GrammarTip("main-b", "t", listOf("Je suis ici.")),
            ),
        )
        assertEquals(listOf("main-a", "main-b"), curated.suggestedGrammarNotes)
        assertEquals(listOf("main-a"), lesson.copy(
            grammarNoteIds = listOf("incidental"),
            grammarTips = listOf(
                GrammarTip("main-a", "t", listOf("Un café.")),
                GrammarTip("main-a", "t", listOf("Je suis ici.")),
                GrammarTip(null, "t", listOf("Merci.")),
            ),
        ).suggestedGrammarNotes)
        assertEquals(listOf("legacy"), lesson.copy(
            grammarNoteIds = emptyList(),
            grammarNoteId = "legacy",
            grammarTips = listOf(GrammarTip(null, "t", listOf("Merci."))),
        ).suggestedGrammarNotes)
        assertEquals(listOf("legacy-a", "legacy-b"), lesson.copy(
            grammarNoteIds = listOf("legacy-a", "legacy-b"),
            grammarNoteId = null,
            grammarTips = emptyList(),
        ).suggestedGrammarNotes)
        assertEquals(listOf("a", "b", "c"), lesson.copy(
            grammarNoteIds = listOf("a", "b", "c", "d"),
            grammarNoteId = null,
            grammarTips = emptyList(),
        ).suggestedGrammarNotes)
    }

    @Test
    fun grammarTipsRenderBeforeUsageNoteAndAreLimited() = kotlinx.coroutines.test.runTest {
        val lesson = bundle().lessons.first()
        assertFalse(lesson.asMarkdown().contains("## Grammaire"))
        val tip = GrammarTip(null, "Je suis یعنی «من هستم».", listOf("Je suis ici.", "Tu es là."))
        val markdown = lesson.copy(grammarTips = listOf(tip)).asMarkdown()
        val grammar = markdown.indexOf("## نکته‌های دستور زبان {#lesson-grammar}")
        val takeaway = markdown.indexOf("## نکته‌ای برای یادآوری {#lesson-takeaway}")
        assertTrue(grammar in 0 until takeaway)
        val blocks = paragraphs(markdown, lesson.externalKey).map { it.block }
        val explanation = blocks.first { "یعنی" in it.plainText }
        assertTrue(explanation.plainText.startsWith("\u200F\u2066Je suis\u2069"))
        assertTrue(blocks.any { it.lessonHeading == LessonSection.TAKEAWAY })
        assertTrue(blocks.any { it.plainText == "Je suis ici." })
        assertEquals(MAX_GRAMMAR_TIPS, lesson.copy(grammarTips = List(MAX_GRAMMAR_TIPS) { tip }).grammarTips.size)
        assertFailsWith<IllegalArgumentException> { lesson.copy(grammarTips = List(MAX_GRAMMAR_TIPS + 1) { tip }) }
        assertFailsWith<IllegalArgumentException> { GrammarTip(null, "t", emptyList()) }
        assertFailsWith<IllegalArgumentException> { GrammarTip(null, "t", listOf(" ")) }
        assertFailsWith<IllegalArgumentException> { GrammarTip(null, "", listOf("x")) }
    }

    @Test
    fun questionSkillDefaultsToComprehensionAndRejectsUnknown() = kotlinx.coroutines.test.runTest {
        val question = bundle().lessons.first().questions.first()
        assertEquals(SKILL_COMPREHENSION, question.skill)
        assertFalse(question.isGrammar)
        assertTrue(question.copy(skill = SKILL_GRAMMAR).isGrammar)
        assertFailsWith<IllegalArgumentException> { question.copy(skill = "speaking") }
    }

    @Test
    fun loadsOnlyRequestedUnitFiles() = kotlinx.coroutines.test.runTest {
        val read = mutableListOf<String>()
        val loaded = loadDialogueBundle({ read += it; readDialoguePreviewFixture(it) }, { it.id == "fr.a1.u1" })
        assertEquals(listOf("index.json", loaded.units.single().file), read)
        assertTrue(loaded.lessons.all { it.unitId == "fr.a1.u1" })
        assertTrue(loadDialogueBundle({ readDialoguePreviewFixture(it) }, { it.level == "C2" }).lessons.isEmpty())
    }

    @Test
    fun lessonScoreCombinesReadingAndAnswers() = kotlinx.coroutines.test.runTest {
        assertEquals(0, lessonScore(0, 0, 2))
        assertEquals(25, lessonScore(0, 1, 2))
        assertEquals(50, lessonScore(100, 0, 2))
        assertEquals(75, lessonScore(50, 2, 2))
        assertEquals(100, lessonScore(100, 2, 2))
        assertEquals(50, lessonScore(100, 9, 2).let { it - 50 })
        assertFalse(lessonComplete(100, 1, 2))
        assertFalse(lessonComplete(99, 2, 2))
        assertTrue(lessonComplete(100, 2, 2))
        assertEquals(GroupProgress(50, 1, 2), groupProgress(listOf(LessonState(100, true), LessonState(0, false))))
    }

    @Test
    fun scoresSelectedAnswers() = kotlinx.coroutines.test.runTest {
        val questions = bundle().lessons.first().questions.filter { it.exercise != null }
        val right = questions.associate { q -> q.id to q.choice.options.keys.first { q.choice.evaluate(it)?.isCorrect == true } }
        val wrong = questions.associate { q -> q.id to q.choice.options.keys.first { q.choice.evaluate(it)?.isCorrect == false } }
        assertEquals(questions.size, scoreAnswers(questions, right))
        assertEquals(0, scoreAnswers(questions, wrong))
        assertEquals(questions.size - 1, scoreAnswers(questions, right - questions.last().id))
    }

    @Test
    fun rejectsInconsistentUnitStructure() = kotlinx.coroutines.test.runTest {
        val b = bundle()
        val unit = b.units.first()
        val inUnit = b.lessons.filter { it.unitId == unit.id }
        assertFailsWith<IllegalArgumentException> {
            DialoguePreviewBundle(b.units.map { if (it.id == unit.id) it.copy(level = "A2") else it }, b.lessons)
        }
        assertFailsWith<IllegalArgumentException> {
            DialoguePreviewBundle(b.units, b.lessons.map { if (it.id == inUnit[1].id) it.copy(order = inUnit[0].order) else it })
        }
        assertFailsWith<IllegalArgumentException> {
            DialoguePreviewBundle(b.units, b.lessons.filter { it.unitId != unit.id })
        }
        assertFailsWith<IllegalArgumentException> {
            DialoguePreviewBundle(b.units + unit.copy(id = unit.id), b.lessons)
        }
    }

    @Test
    fun levelProgressAggregatesUnitsAndLessons() = kotlinx.coroutines.test.runTest {
        val b = bundle()
        val firstUnit = b.units.first().id
        val progress = b.levelProgress("fr", "A1") { lesson ->
            if (lesson.unitId == firstUnit) LessonState(100, true) else LessonState(0, false)
        }
        val inFirst = b.lessons.count { it.unitId == firstUnit }
        assertEquals(inFirst, progress.lessons.completed)
        assertEquals(b.lessons.size, progress.lessons.total)
        assertEquals(1, progress.units.completed)
        assertEquals(b.units.size, progress.units.total)
        assertEquals(100 * inFirst / b.lessons.size, progress.lessons.score)
        assertEquals(GroupProgress(0, 0, 0), groupProgress(emptyList()))
    }

    private fun quoted(text: String) = kotlinx.serialization.json.JsonPrimitive(text).toString()

    private fun blankQuestion(lesson: DialoguePreviewLesson): DialogueQuestion {
        val turn = lesson.turns.first { it.french.split(' ').size >= 2 }.french
        val word = turn.split(' ').first()
        val json = """{"id":"x.blank","revision":1,"level":"A1","targetLanguage":${quoted(lesson.targetLanguage)},
            "objective":{"fa":"o"},"stimulus":${quoted(turn.replaceFirst(word, BLANK_MARK))},"prompt":{"fa":"p"},
            "options":{"a":${quoted(word)},"b":"zzz"},"acceptedOptionIds":["a"],"evidence":"$BLANK_MARK",
            "feedback":{"fa":"f"},"distractorFeedback":{"b":"d"}}"""
        return DialogueQuestion("x.blank", LearningReadingExercise.fromJson(json))
    }

    private fun reorderQuestion(lesson: DialoguePreviewLesson): DialogueQuestion {
        val sentence = lesson.turns.map { it.french }.first { it.split(' ').size >= 3 && it.split(' ').reversed().joinToString(" ") != it }
        return DialogueQuestion("x.reorder", reorder = ReorderExercise("x.reorder", sentence, sentence.split(' ').reversed(), mapOf("fa" to "p")))
    }

    @Test
    fun fillInBlankAndReorderScoreOfflineAndCountInLesson() = kotlinx.coroutines.test.runTest {
        val lesson = bundle().lessons.first()
        val blank = blankQuestion(lesson)
        val reorder = reorderQuestion(lesson)
        val extended = lesson.copy(questions = lesson.questions + blank + reorder)
        assertEquals(lesson.questions.size + 2, extended.questions.size)
        val tokens = requireNotNull(reorder.reorder).tokens
        val right = tokens.indices.sortedBy { i -> -i }.joinToString(",")
        assertTrue(reorder.isCorrect(right))
        assertFalse(reorder.isCorrect(tokens.indices.joinToString(",")))
        assertFalse(reorder.answered("0"))
        assertTrue(reorder.answered(right))
        assertTrue(blank.isCorrect("a"))
        assertFalse(blank.isCorrect("b"))
        assertEquals(2, scoreAnswers(listOf(blank, reorder), mapOf(blank.id to "a", reorder.id to right)))
        assertEquals(0, scoreAnswers(listOf(blank, reorder), mapOf(blank.id to "b", reorder.id to "0")))
        assertFailsWith<IllegalArgumentException> {
            lesson.copy(questions = lesson.questions + DialogueQuestion("x.blank", LearningReadingExercise.fromJson(blankOutsideDialogue())))
        }
        assertFailsWith<IllegalArgumentException> { reorder.reorder!!.copy(tokens = tokens.drop(1)) }
        assertFailsWith<IllegalArgumentException> { DialogueQuestion("x", null, null) }
    }

    private fun blankOutsideDialogue() = """{"id":"x.blank","revision":1,"level":"A1","targetLanguage":"fr",
        "objective":{"fa":"o"},"stimulus":"Pas dans le dialogue $BLANK_MARK","prompt":{"fa":"p"},
        "options":{"a":"mot","b":"zzz"},"acceptedOptionIds":["a"],"evidence":"$BLANK_MARK",
        "feedback":{"fa":"f"},"distractorFeedback":{"b":"d"}}"""
}
