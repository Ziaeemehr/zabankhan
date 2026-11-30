# Re-review fr_exam_a1_tcf_irn_batch3.json
sha256: 60de7c56ba69e267c2d7e3f756a9a7b88c8aba6c47403b7fac4d1d87309d3571
Reviewer: Claude (independent). Previous fixes verified applied (instructionFr present, EO1 two tasks, ce.4 "le" lowercase).

## Pass 1 correctness: PASS with 1 defect
- CE3, CE4 French and Persian correct; each question has exactly one supported answer; evidence strings are substrings of stimulus.
- MEDIUM eo.1 prompt 2 selfAssessment[0] "به هر سه بخش پرسش پاسخ دادم" but the prompt asks two things (breakfast, chore). Fix: "هر دو بخش".
- LOW eo.1 prompt 2 French "quel travail faites-vous à la maison" is unnatural. Fix: "quelle tâche ménagère faites-vous". Persian "چه کار خانه‌ای" ok.
- LOW eo.1 prompt 2 instructionFa says "عادت‌های روزانه" but asks only breakfast + one chore; broad framing. Optional narrow.
- LOW eo.1 prompt 1 selfAssessment[0] "دست‌کم دو بخش از روزم" is vague vs the two explicit tasks (introduce, wake time). Fix: "هم خودم را معرفی کردم و هم ساعت بیدار شدن را گفتم."

## Pass 2 adversarial: PASS
- Distractors all wrong per text (lundi/mardi/vendredi; 8/10h; passeport/photo; mardi/samedi; salle 10/2; stylo/livre). "Mardi" in ce.3.q1 appears in text as opening day, plausible trap, not ambiguous.
- No verbatim Edito/Taxi/Grammaire/tcf-questions match found (grep of key phrases in repo found none); content is generic, original-looking. Not exhaustively checked against the books (not available).
- LOW ce.3 t3 / ce.4 t5 carry sentences no question uses (sur place, café avec Zoé); harmless distraction, A1-appropriate.

## Pass 3 A1 fit and schema: PASS with notes
- A1 vocabulary/grammar fit (24h "dix-sept heures" is standard).
- ASCII ids ok; question ids match exercise ids; exercise keys identical to pilot.
- Schema note: `speakingPrompts` is new vs pilot `writingPrompts`; no loader yet. EO prompts add `instructionFr`, absent from pilot EE prompts (inconsistent until loader defines it). Key order puts instructionFr last; cosmetic.
- LOW EO lesson has no turns/questions, unlike pilot skill_drills; confirm loader tolerates.
- LOW CE stimulus duplicates turns text; same as pilot, fine.

## Verdict: PASS WITH FIXES
Counts: high 0, medium 1, low 6 (incl. notes).
