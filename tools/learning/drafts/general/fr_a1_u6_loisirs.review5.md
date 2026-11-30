# Review 5: fr_a1_u6_loisirs.json
sha256: 7aded1f01894e72b2a9711197c365bd65c8d677aaf8bd3319d221e4d153524f4
Verdict: REVISE (0 high, 2 medium, 5 low)

## Previous findings (review4)
- M1 L1 note: fixed by dropping "verbes-modaux"; grammarNoteIds=[] and the tip has no noteId. Valid for the validator, but see N1 below.
- M2 L1 q3: fixed (faire vs fais, tests "aimer + infinitif"). Still answer visible in stimulus, see N3.
- M3 repeated sentence: partly. L1 and L4 fixed. L2 q1 and q3 share the same stimulus (see N2). L3 q3/q4 and L4 q3/q4 differ: fixed.
- "گوش می‌دهی": fixed. L2 q1 feedback: fixed. L4 "le" feedback: fixed. "municipale": persian now "شهری" (adjective): fixed. Reorder punctuation: fixed (attached to words). L1 ending: now a question, OK.

## New findings
- N1 medium L1 grammarNoteIds=[] and tip without noteId. Section 10.6 says tie each tip to an existing note. Note "present" (A1) exists; use it (noteId + grammarNoteIds) for aimer/préférer + infinitif.
- N2 medium L2 q1 and q3 use the same stimulus "Oui, je vais au marché avec mon cousin."; q1 evidence "au marché" gives q3 away. Give q3 another turn or a quoted fill-in with a wrong form.
- N3 low Grammar questions L1 q3, L2 q3, L3 q3, L4 q3 show the answer in the stimulus (copy the visible word). L3 q3 "Où ?" is an obviously wrong distractor and the question is just finding a phrase. Prefer a blank in a quoted turn (e.g. "Tu vas ___ marché ?").
- N4 low L3 q4 reorder has two sentences; the sentence order "Apporte un jeu si tu veux. Vers sept heures." is also grammatical, so the order is ambiguous. Use one sentence ("Apporte un jeu si tu veux.").
- N5 low L2 usageNoteFa mentions "le matin" which is not in the dialogue (only "Samedi matin"). Use "samedi matin".
- N6 low L3 "jeu de cartes" persian "بازی کارتی" is colloquial; "ورق‌بازی / بازی ورق" is more natural.
- N7 low L3 q3 "À quelle heure" already taught in u4 (3 turns); fine as review, no copy of whole sentences found.

## Passes
1 correctness: French and Persian correct; one correct answer each; reorders unique except L3 q4 (N4). PASS with N4.
2 adversarial: no sentence from u1-u5 or tcf-questions.json found (only "À quelle heure" fragment in u4; "piscine municipale" not found in u1-u5). Edito/Taxi/GP not available offline, not verified. Distractors clear. A1 level fine. PASS with N2, N3.
3 schema: same shape as u5 plus grammarTips/skill (allowed); 6 turns, 5 vocab, 4 questions, tokens match sentence, tips <=3, note ids exist (prepositions-de-lieu, interrogation, articles). Rule 10.6 gap: N1. PASS with N1.

Enjoyment: friendly, concrete (party invite best). Weak: copy-the-word grammar questions.
