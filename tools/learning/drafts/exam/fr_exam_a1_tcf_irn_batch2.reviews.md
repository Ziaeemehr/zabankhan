# Review: fr_exam_a1_tcf_irn_batch2.json

- sha256: 4fe6f32659cc4c657f2758173661bf5e680c256bb5363b77d8f0722a00e4b9f0
- Reviewer: Claude Sonnet 5.5 (Claude family), independent of the GPT author.

## Pass 1 Blind correctness: PASS
All 6 items solved from stimulus alone (tomates, mairie, neuf, deuxième, lundi et mercredi après-midi, appeler); all match acceptedOptionIds. One correct option each, distractors clearly wrong. French natural at A1; Persian meaning accurate.

## Pass 2 Adversarial: PASS (1 low)
- evidence strings are all phrases inside the full stimulus; distractorFeedback keys match option ids; feedback claims supported.
- No copying found: only common words (mairie, colis) overlap with tcf-questions.json, in unrelated sentences.
- fr.exam.a1.ce.2.q3 (low): feedback for `attendre` says no need to wait; Camille is home Monday so waiting is not absurd. Fix: "کامیل گفته است در صورت داشتن بسته با او تماس بگیرید، نه اینکه منتظر بمانید."

## Pass 3 Pedagogical/schema: FAIL (1 medium, 1 low)
- fr.exam.a1.co.2.q2 (medium): option id `école` is non-ASCII; the pilot review required ASCII ids. Fix: rename to `ecole` in options and distractorFeedback.
- fr.exam.a1.co.2 (low): section CO has no audio, only a transcript shown as turns (same as pilot). Fix: confirm audio is planned, or mark text-only in the metadata.
- Other checks OK: ids unique, `.1` pilot ids not reused, A1 vocabulary and grammar, objectives match content, no answer key shown as a lesson (skill_drill only), structure matches pilot.

## Overall: FAIL (minor). 0 high, 1 medium, 2 low. Fix the `école` id, then PASS.
