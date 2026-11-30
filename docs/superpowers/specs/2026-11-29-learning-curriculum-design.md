# A1/A2 curriculum improvement

User approved auditing and implementing the five-point proposal in this conversation: CEFR coverage, focused progression with recycling, practical production, independent listening, and fresh cumulative unit/level assessment.

## Educational intent
Map every lesson to communicative can-do goals. Retain the existing 50 lessons and IDs, add targeted lessons for verified gaps, and add concrete production/listening tasks to every lesson. Provide new short everyday texts (forms, notices, messages) and new situations in reviews. CEFR alignment is an editorial mapping, not certification or a validated proficiency examination.

Reference: Council of Europe, CEFR self-assessment grid, https://www.coe.int/en/web/common-european-framework-reference-languages/table-2-cefr-3.3-common-reference-levels-self-assessment-grid and the official English grid https://rm.coe.int/CoERMPublicCommonSearchServices/DisplayDCTMContent?documentId=090000168045bb52 (read 2026-11-29). Paraphrased A1 goals include familiar slow speech, simple notices, familiar questions, descriptions, personal-detail forms and short greetings. A2 includes routine exchanges, short announcements, predictable information in menus/timetables, education/work descriptions, practical notes and simple personal letters.

## Approach
Extend existing pack models with optional `study` metadata and unit `reviewQuestions`/`assessmentQuestions`. This keeps legacy packs loadable and supports editorially authored tasks rather than automatically generated generic drills. A separate practice screen offers listening, writing and oral rehearsal. Reuse the existing audio player/TTS, DataStore and question renderer. Keep the earlier maximum of three principal grammar suggestions.

Alternative considered: more multiple-choice lessons alone would preserve the reading-only bias. A new AI grading service would introduce credentials, costs and unreliable judgments for open answers. The selected approach uses explicit models/checklists and an optional model answer; it never labels open answers automatically correct.

## Behavior
- Lesson `study`: canDoFr, goals, reviewOf (earlier lessons), optional readingText, production task (French/Persian instruction, model, concrete French checklist), listening task (existing turn IDs, French question/options and one answer).
- Listening uses downloaded clips when present; otherwise existing TTS. No transcript before checking. Show failures and replay; dispose audio on navigation. Require successful playback before checking.
- Production accepts a personal draft, persists it through DataStore, shows a model only on request and supports checklist self-assessment. Also invite oral rehearsal without looking at the draft. No automated grading.
- Unit reviews and level assessment use different fresh questions, with answer-specific explanations shown after submission; new short reading texts remain visible as the input to reading questions. Legacy packs fall back to the original recap. Version recap score keys so previous counts cannot masquerade as a passed new review.
- Unit map exposes level assessment when supplied. Results are practice results, not CEFR certification.
- Existing progress, IDs, answer keys, translations and audio remain valid. New lesson recordings may use TTS until authored MP3s exist; downloaded audio status must not claim all lesson audio is present.

## Scope
Audit the 50 current lessons; repair task quality; add a small set of targeted missing communicative situations identified by the audit; add coverage evidence and remaining limitations to docs. Do not claim exhaustive CEFR mastery. No commits or publication in this task.
