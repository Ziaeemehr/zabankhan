# Review: fr_exam_a1_tcf_irn_batch3.json

- sha256: 2cb872e750974cdd53f2e763e72e8b805d9b7b76b8775dd6c33c72573a65fc80
- Reviewer: Claude Sonnet 5.5 (independent of GPT author). Scope: ce.3, ce.4, eo.1.

## Pass 1 Blind correctness: PASS
Solved first: ce.3 q1 lundi, q2 neuf, q3 carte; ce.4 q1 jeudi, q2 douze, q3 cahier. All match keys; one correct option each. French and Persian accurate. Script: evidence is a substring of stimulus, distractorFeedback keys = wrong options, stimulus = joined turns, ids ASCII.
EO: Persian instructions and outlines accurate. Self-assessment items are can-do statements, not scores.

## Pass 2 Adversarial: PASS
- No alternative valid answer. "Son cahier" is Adam's (son = ton), unambiguous.
- No Edito/Taxi/Grammaire/tcf-questions.json match found (repo grep; books not checkable).
- ce.3 q1 distractor vendredi never appears in text; fine.

## Pass 3 Pedagogical/schema
- medium: eo.1 uses `speakingPrompts`; no precedent in pilot or batch2 (they use `writingPrompts`), no loader reads it. Confirm schema with the importer before bundling.
- low: EO prompts have no French instruction (only Persian `instructionFa`), so naturalness of French cannot be checked. Same as the pilot EE pattern; acceptable only if the app shows Persian only.
- low: EO prompt 1 asks introduction + wake time + tasks + evening: four asks for A1; objective mentions routine only. Drop the introduction or the evening.
- low: EO prompt 2 asks "چه زمانی" for rest but outline says "زمان یا شیوهٔ"; align.
- info: ce.4 stimulus "Salut Adam, Le cours" has capital L after a comma; the turns split it as a greeting. Use a period or a line break.
- info: "dix-sept heures" (24h) and "salle douze" are A1-fine. Ids unique, `.3`/`.4`/`eo.1` do not reuse earlier ids. status draft, reviewRequired true: keep. No stray fields in CE lessons.

## Verdict: PASS with 1 medium
0 high, 1 medium, 3 low, 2 info.
