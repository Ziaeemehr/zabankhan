# Adaptive practice standard (all lessons, all languages)

Goal: every lesson teaches its grammar with short questions, explains every answer in one or two sentences, and, after a wrong answer, sends the learner to practice for that exact topic.

## 1. Question contract (content)

A grammar question is a `DialogueQuestion` with `skill: "grammar"` and a new optional field `noteId` (string): the id of a grammar note from the lesson's `linkedGrammarNotes`. Choice questions only (3 options); reorder questions keep `noteId` null for now.

- Every lesson has at least 3 grammar questions. Each `noteId` of `suggestedGrammarNotes` has at least 1.
- Wording: question in the target language; Persian in `fa` fields. No trick questions. One grammar point per question.
- Correct answer: `feedback.fa` = one short sentence saying why it is right ("because ...").
- Each wrong option: `distractorFeedback.<id>.fa` = one short sentence saying why that exact option is wrong, naming the rule. Never just "wrong".
- Option text is always in the target language, never a Persian translation (owner rule, explicit for French B1). Persian appears only in `fa` fields and feedback.
- Persian text is meaning/explanation only (no Persian-language learning).

## 2. Tracking (app)

On each answered grammar question record the `noteId` and correct/wrong for the lesson attempt (in the lesson draft/result state already kept per lesson). No new server or account. A topic is **weak** when the learner got at least one question of that `noteId` wrong in the lesson.

## 3. Suggestion (app)

On the lesson Summary step, for each weak topic (max 2, most wrong first) show a card: topic title (grammar note title), "N wrong", and a button **Practice** that opens a practice set: up to 5 grammar questions with the same `noteId`, taken first from other installed lessons of the same language (not yet answered correctly), else the same lesson's own questions again. Same question UI and same per-option feedback as in the lesson. A card also links to the grammar note and its poster (existing related-posters section). No weak topic: no card.

## 4. Done criteria for a lesson

Passes the content validator: at least 3 grammar questions, every one has `noteId`, `feedback.fa` and a `distractorFeedback.fa` for each wrong option, and every `noteId` exists in the lesson's linked notes.

See also `docs/LESSON-AUTHORING-STANDARD.md` (whole-course authoring, B1/B2 interaction, audio).
