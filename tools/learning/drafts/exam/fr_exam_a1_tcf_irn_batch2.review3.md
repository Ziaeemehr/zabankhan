# Review 3: fr_exam_a1_tcf_irn_batch2.json

- sha256: 443150182b4160b14e7b9586a7e9c901a2e0e1bd316262c0f37e0e51b287b97d
- Reviewer: Claude Sonnet 5.5 (independent of GPT author). Scope: CE + writing; CO co.2 out of scope.

## Pass 1 Blind correctness: PASS
Solved before reading keys: ce.2 q1 deuxieme, q2 lundi_mercredi, q3 appeler; co.2 tomates, mairie, neuf. All match; one correct option each. French and Persian accurate.
Script check: evidence is a substring of stimulus, accepted id in options, distractorFeedback keys = wrong options, option ids ASCII.

## Pass 2 Adversarial: PASS
- No valid alternative answer. "Attendre lundi" is unsupported by text.
- ce.2.q2 mardi_jeudi and samedi_dimanche feedback identical (low).
- ce.2.q2 stem "lundi et mercredi après-midi" could be read as Monday all day (low, acceptable at A1).
- Persian turn t2 translates street name "rue des Lilas" as "خیابان لیلاها" (low); keep the French name or transliterate.
- Not found as copy from Edito/Taxi/Grammaire sources by memory; no verbatim source text known. Could not check books themselves; tcf-questions.json not matched.

## Pass 3 Pedagogical/schema: PASS
- co.2 has no audio field (previous medium finding fixed). Must stay unbundled until CO is in scope.
- Fields match pilot skill_drill (type,id,section,titleFa,objectiveFa,turns,questions,writingPrompts) and exercise shape matches fr.a1.u5 questions. No stray fields. Ids unique, `.2` not reusing pilot `.1`.
- A1 fit OK (colis, mairie, ordinals slightly above but guessable). Objectives OK.
- co.2 status draft and reviewRequired true: keep.
- Stimulus repeated per question, same as pilot (info).

## Verdict: PASS
0 high, 0 medium, 3 low, 1 info.
