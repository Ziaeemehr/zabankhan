# Re-review: fr_exam_a1_tcf_irn_batch2.json

- sha256: 8ff1bad4397110439382d11389d008ff51e5b481449d3203697caf9ce7176d41
- Reviewer: Claude Sonnet 5.5 (Claude family), independent of the GPT author.
- Scope: CE and writing. CO (co.2) out of scope for exam path; not bundled.

## Pass 1 Blind correctness: PASS
CE solved from stimulus: deuxieme, lundi_mercredi, appeler. All match acceptedOptionIds, one correct option each. CO q1-q3 also solved (tomates, mairie, neuf), correct. French and Persian accurate.

## Pass 2 Adversarial: PASS
- ce.2.q3 attendre feedback now fine (says message asks to call). "Attendre lundi" is not supported by the text, so no valid alternative.
- Evidence strings occur in stimuli; distractorFeedback keys match option ids; no copying seen.
- ce.2.q2 two distractor feedbacks are identical (low, acceptable).

## Pass 3 Pedagogical/schema: FAIL (1 medium)
- fr.exam.a1.co.2 (medium): `"audio": "synthesized-xtts-planned"` contradicts the decision to drop listening; the pilot co.1 and ce.1 have no audio field. Fix: remove the field, and keep co.2 out of the bundle (or remove the lesson from this file).
- ASCII ids OK (ecole fixed). `.2` ids unique, pilot `.1` not reused. Structure matches pilot. A1 fit and objectives OK.
- fr.exam.a1.ce.2 (low): stimulus/turns repeat in every question, same as pilot; no change needed.
- fr.a1.u5 not deeply compared; ids/shape follow the pilot.

## Overall: FAIL (minor). 0 high, 1 medium, 1 low. Remove the co.2 audio field, then PASS.
