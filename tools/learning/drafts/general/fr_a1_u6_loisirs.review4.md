# Review 4: fr_a1_u6_loisirs.json
sha256: f9aed27895b3b5051a6308333de698c6abdf6e524a04aae6bb2577b3a1ed2c42
Verdict: REVISE (0 high, 3 medium, 5 low)

## Previous findings
- H1 distractorFeedback copied from sibling: fixed, each explains its own option.
- H2 arrays: fixed, plain strings. H3 stray "other": fixed. Fill-in/reorder quote own turns: fixed (checked by hand against validator rules: keys, evidence in stimulus, tokens = sentence.split, shuffled, sentence inside a turn, one accepted option, distractor keys = wrong options).
- H4 L1 q1 ambiguity: fixed (stimulus is turn 2 only).
- M1 grammar questions test tip: partly. L2 (au), L3 (À quelle heure), L4 (du) now match tip. L1 does not, see M1 below.
- M2/M3: fixed (distractors clear, "Où ?" and "le" are unambiguous).

## Findings
- M1 L1 grammarNoteIds/tip: note "verbes-modaux" is level A2 and covers pouvoir/vouloir/devoir/savoir + infinitive, not aimer + infinitive. Tip text and q3 (aimer + infinitive) do not match the note. Use a better A1 note (check notes.json for aimer/verbes en -er) or drop the note id and keep only usageNoteFa.
- M2 L1 q3 is a copy-the-word task: both options are infinitives, "cuisiner" is not in the stimulus, so it tests nothing about the tip. Use a fill-in style question on "aimer + infinitive" with a wrong form (e.g. dessine vs dessiner) in a quoted turn, or accept as weak.
- M3 Each lesson reuses the same sentence in 2-3 questions (L1 q1/q3/q4, L2 q1/q3/q4, L3 q3/q4, L4 q3/q4). Boring and the answer is visible in earlier stimulus. Give q4 a different turn (e.g. L1 "Tu dessines souvent ?" is too short; use turn 4 or 6).
- L1 L4 turn 5 persian "موسیقی گوش می‌کنی" is wrong Persian. Use "گوش می‌دهی".
- L2 L2 q1 distractorFeedback "یا برنامه‌های گفت‌وگو نیامده" awkward. Reword: "کتابخانه در گفت‌وگو نیامده است."
- L3 L4 q3 distractorFeedback for "le" does not say why wrong (faire du sport = idiom with partitive). Add one clause.
- L4 L4 vocabulary "municipal / municipale" persian "شهرداری" is a noun, not adjective; use "شهری / شهرداری (صفت)". Also L4 tip is one fixed phrase, fine.
- L5 L1 and L2 end on an unanswered question or flat turn; minor engagement point. L3 reorder with "!" and "?" as separate tokens is fiddly on mobile; prefer a sentence without separate punctuation tokens.

## Passes
1 correctness: French and Persian correct except the "گوش می‌کنی" slip; one correct answer each; reorder orders unique (capitalization fixes start). PASS.
2 adversarial: no repeats of u1-u5 sentences found; no sentence found in tcf-questions.json (piscine/carnet appear in TCF as words only; Edito/Taxi/GP not available offline, not verified). Level A1 fine ("préférer", "municipale" slightly high). Note-id mismatch M1. PASS with M1-M3.
3 schema: matches u5 shape and validator rules (lesson keys, 6 turns, 5 vocab, 4 questions, skill=grammar on q3, grammarNoteIds exist in notes.json, tips <=3). PASS.

Enjoyment: dialogues short, concrete and friendly (party invite is best); weakest is L1 q3 and the repeated stimuli.
