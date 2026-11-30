# A1/A2 curriculum implementation plan

> Implement in this session using existing Codex execution workflow. No commits.

**Goal:** Improve the two current levels with evidence-based coverage and practical skill practice.
**Architecture:** Optional study metadata on lessons and fresh questions on units; reuse quiz, speech and DataStore; keep legacy packs valid.
**Tech Stack:** Kotlin/Compose Multiplatform, kotlinx serialization, DataStore, existing speech; Python content validators.
**Spec:** docs/superpowers/specs/2026-11-29-learning-curriculum-design.md

## Global constraints
JDK17. Android play debug only. Common code cannot use Java/Android/org.json or regex Unicode classes. Content direction follows text. No horizontal chip menus. French content derives target language from lesson/LanguageSpec. No changes to FrenchReaderSpike. Preserve untracked external files. Use gpt-6-luna low/medium. No commits/push.

## Review focus
Legacy packs and saved scores; no transcript/answer leaks during listening and reviews; failure/cancellation of speech; saved personal drafts; reviewOf refs and independent assessment coverage.

## Task 1: Audit and authored content
- [x] Inspect all 50 lessons and officially sourced can-do descriptors; record coverage evidence/gaps in docs/LEARNING-CURRICULUM-AUDIT.md.
- [x] Prepare contextual production/listening metadata for every lesson and two distinct fresh questions per unit (review and reserved level assessment).
- [x] Add targeted new lessons for uncovered practical written/interaction situations. Preserve IDs/answer keys/audio of existing lessons.
- [x] Build new immutable pack versions and catalog metadata; update bundled example using the same metadata.

## Task 2: Models and validation
Files: learning/DialoguePreview.kt, LearningPackRepository.kt (including the study models); tools/learning/validate_dialogues.py and tests.
- [x] Test optional legacy decode, valid study decode, invalid turn IDs/correct options, reviewOf future/self/missing refs, duplicate question IDs, and score namespaces.
- [x] Add `study: LearningStudy? = null` to lessons and `reviewQuestions: List<DialogueQuestion> = emptyList()`, `assessmentQuestions: List<DialogueQuestion> = emptyList()` to both unit models with forwarding in asDialogueUnit.
- [x] Add typed serializable study/production/listening classes and init validation. Unit questions are fresh scenarios and are not required to quote dialogue.
- [x] Extend Python validator and meaningful negative fixtures. Preserve current fixture behavior.

## Task 3: Skill practice screen
Files: new learning/LessonSkillsScreen.kt, learning/LessonStudyFlow.kt, App.kt, data/Prefs.kt, new learning/LearningPracticePrefs.kt, values{,-fa,-fr}/learning.xml.
- [x] Add DataStore tests for draft/checklist persistence, separate lesson identity, update without losing draft/checks.
- [x] Add route learn/skills/{level}/{id} and footer entry when study exists, loading the correct language/level/lesson.
- [x] Render can-do goals, optional short reading artifact and earlier lesson titles, independent listening and personal written production with optional model/checklist, oral rehearsal instruction.
- [x] Playback actual selected turn clips or existing TTS; hide transcript before check; playback errors cannot unlock a check; cancel/stop on navigation. Add playback state tests where logic warrants it.
- [x] Persist draft/checklist via SettingsRepository; no fake exact-match grading.

## Task 4: Fresh reviews and assessment
Files: learning/LessonStudyFlow.kt, DialoguePreviewScreen.kt, App.kt, learning model helpers and tests.
- [x] Test unit fresh review selection/fallback, reserved distinct level assessment questions and versioned score keys.
- [x] Use unit reviewQuestions when present; existing recap fallback otherwise. Keep new reading stimuli visible as necessary input; show answer-specific feedback only after submission.
- [x] Add learn/assessment/{level} and level-map entry; use distinct score namespace for new assessment and new unit recaps. Fix displayed question totals.

## Task 5: Verification
- [x] Validate all new packs and catalog hashes/bytes; no duplicate IDs, unknown grammar IDs or incorrect references. Audit generated content semantically against dialogues and French levels.
- [x] Run Python learning tests and `git diff --check` in both repos.
- [x] Run JDK17 gate: `./gradlew :composeApp:assemblePlayDebug :composeApp:testPlayDebugUnitTest :composeApp:iosSimulatorArm64Test :composeApp:linkDebugFrameworkIosArm64`.
- [x] Test .debug on fr_test: new content load, practice listen/reveal, draft persistence, fresh unit review, level assessment, old lesson questions/translations, grammar suggestion limit.
- [x] Report changed files, outcomes and actual remaining coverage limitations, without claiming CEFR certification.
