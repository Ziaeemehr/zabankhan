# Review: fr_exam_a1_tcf_irn_pilot.json
Content hash: sha256 e0d0882dff7f37299c5856ac836f69e546cee8eb1bff4722661b0bf6977cb5d5
Reviewer: Claude Sonnet 5.5 (claude-sonnet-5-5), Claude family. Author: GPT family (Luna).

## Pass 1 Blind correctness: FAIL (1 high)
All 9 questions solved from stimulus; each has exactly one correct option and clearly wrong distractors. French is correct and natural at A1. Persian is natural.
- F1 (high) fr.exam.a1.co.1.q2: distractorFeedback key "école" does not match option id "ecole". Feedback for that distractor is orphaned and may never show. Fix: rename key to "ecole".

## Pass 2 Adversarial: FAIL (1 medium, 2 low)
No valid alternative answers; no textbook copying found (all dialogues/messages look original). Timings in format lesson (CO 20, CE 35, written 30, oral 10, total 1h35, 4 mandatory) match the reference facts; the TCF IRN block of exams.json confirms 4 mandatory sections and 1h35 total.
- F2 (medium) all 6 questions in co.1/ce.1: each stimulus quotes the exact answer line, so items are string-matching, not comprehension. CO items especially: co.1 has no audio field, only text turns. Fix: make stimulus the full dialogue/message (or audio ref) and keep the evidence line separate; ensure a CO drill declares an audio/TTS source.
- F3 (low) co.1.q1 and co.1.q3, ce.1.q3: evidence equals or nearly equals stimulus. Fix: shorten evidence to the minimal span, or drop the stimulus duplication.
- F4 (low) co.1.t5 "À deux heures" and co.1 turn t4 "À quelle heure ?" are never tested; no ambiguity issue. Optional: add a time question to CO for parity with CE.q2.

## Pass 3 Pedagogical/source: FAIL (1 medium, 2 low)
Level fit A1: good (days, times, places, food). Objectives match content. Ids unique (all prefixed fr.exam.a1.*; exercise.id equals question id). No answer key presented as lesson.
- F5 (medium) schema: draft uses titleFa/objectiveFa, `type`, `section`, `writingPrompts`, and has no `vocabulary`/`usageNoteFa`; fr.a1.u5.json uses titleFr/objectiveFr, `vocabulary`, `usageNoteFa`, and lesson ids like fr.a1.maison. Loader/validator may reject or ignore the new fields. Fix: confirm the loader supports the exam lesson shape, or add a schema note; add short `vocabulary` for CO/CE drills if the UI expects it.
- F6 (low) format lesson has a writingPrompt of type "EE" though the lesson is informational. Fix: move it to a skill_drill or label as practice.
- F7 (low) all questions have 3 options with trivially wrong distractors (e.g. "Un livre"). Fix: use plausible same-category distractors (e.g. another fruit) in 2-3 items for exam realism.

## Counts
high 1, medium 2, low 4 (F1 high; F2, F5 medium; F3, F4, F6, F7 low).

## Overall verdict: FAIL (fix F1 minimum; F2 and F5 before promotion)
