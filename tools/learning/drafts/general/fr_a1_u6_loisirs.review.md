# Review: fr_a1_u6_loisirs.json
sha256: f11c2a25b5218a47a2da2bf9e7a47f7bea561805a771a325ed8b7b11739956a7
Reviewer: Claude (independent). Verdict: REVISE (3 high, 4 medium, 3 low).

## Pass 1 blind correctness: PASS with notes
All 8 comprehension and 4 fill-in items solved blind; each key matches, exactly one correct answer. French at A1 natural; Persian accurate and natural.
- loisirs.2.q4 reorder: "Ensemble, nous préparons le déjeuner" and "Nous préparons ensemble le déjeuner" are natural second orders. Capitalized tokens limit it but "ensemble." lowercase+period still lets "Nous préparons ensemble le déjeuner." Medium. Use a sentence with one order.
- loisirs.4.q4: duplicate token "le"; harmless. Sentence not in the dialogue (also q4 of lessons 1-3); fine.
- loisirs.2.q3: distractor "sors" gives "Je sors chez moi" (ungrammatical-ish); weak but one answer. Low.
- loisirs.1.q3 and 4.q3 stimulus copies a dialogue line almost verbatim (answer recall, not grammar). Low.
- loisirs.4 turn 3 "Tu y vas" uses pronoun y, above A1. Low; replace "Tu vas avec quelqu'un ?".

## Pass 2 adversarial: PASS
No alternative correct options. Reorder sentences and dialogue lines not found in other learning files or tcf-questions.json by grep. Only generic hits ("Tu viens ?", "du sport" are common phrases; "du sport" also in u4). Edito/Taxi/Grammaire books not available offline; no evidence of copying; not verifiable.

## Pass 3 schema and pedagogy: FAIL
- HIGH feedback.fa is English single word ("draw", "songs", "market", "lunch", "home", "cards", "pool", "jazz") in all 8 comprehension items; u5 uses a Persian sentence. Fix: Persian explanatory sentence.
- HIGH distractorFeedback is a French fragment ("écouter", "à la mer"...) in all 8 comprehension items; u5 gives a Persian explanation. Fix: Persian sentence saying why the option is wrong.
- HIGH No grammarNoteIds, grammarTips or skill:"grammar" questions in any lesson (checklist 10.6 requires 1-2 tips, notes list, 1-3 grammar questions). Existing note ids to use: verbes-modaux (peux), interrogation, prepositions-de-lieu (à la/au), articles, pronom-y. Fix: add them.
- MEDIUM Fill-in feedback/distractorFeedback generic ("جمله با این واژه کامل می‌شود.", "این واژه با متن گفت‌وگو هماهنگ نیست.") identical across lessons. Fix: specific Persian explanation.
- MEDIUM Option ids "right"/"wrong"/"correct"/"other" leak the answer and the right option is always first. u5 uses meaningful ids. Fix: neutral ids, vary order.
- MEDIUM objective.fa and objectiveFr: lessons 2-4 objectiveFr are Persian but the field is French (u5 and lesson 1 are French). Fix: write French.
- LOW Extra top-level fields unitId/titleFr/titleFa (u5 has only "lessons"); confirm validate_dialogues.py/merge accepts. Lesson ids and question ids ASCII and unique; revision 1; level A1; generation llm; status draft; order 1-4 OK.
- LOW fill-in/reorder objective.fa not matching u5 wording; acceptable.
