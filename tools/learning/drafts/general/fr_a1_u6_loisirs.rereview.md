# Re-review fr_a1_u6_loisirs.json
sha256: 229228b210bc95b21a652e0e2be045d917ad08dad06ca41320a3e0b044244f53
Verdict: REVISE (4 high, 4 medium, 2 low)

## Previous items
- Persian feedback present: done, but format wrong (H2).
- distractorFeedback: filled but wrong content (H1).
- grammarNoteIds/grammarTips/skill grammar: present, ids exist in notes.json (verbes-modaux, prepositions-de-lieu, interrogation, articles); but questions do not test the tips (M1).
- reorder fix: sentences natural and unique, but not quoted from dialogue (H3).
- fill-in feedback lesson-specific: done; stray "other" key (H3).
- neutral ids o1/o2 shuffled: done. objectiveFr French: done. extra top-level fields removed: done. 'y' removed: done. ASCII ids: ok.
- No repeats of u1-u5 turns/stimuli found. Edito/Taxi/TCF copying not verifiable offline; nothing suspicious.

## Findings
- H1 all lessons q1/q2 distractorFeedback: text is copied from the sibling question, not about the wrong option (e.g. L1 q2 o1 cooking gets dessiner/songs text; L2 q1 o2 library gets Sunday lunch; L3 q1 o1 restaurant gets card game; L4 q1 o1 sea gets jazz). Rewrite each to explain its own distractor. Also the correct-answer feedback list carries a second line about the distractor; keep one line.
- H2 feedback.fa and distractorFeedback in q1/q2 are JSON arrays; u5 and validator use plain strings. Use strings.
- H3 validate_dialogues.py rules fail: L1 q1 stimulus is not a dialogue turn; fill-ins L1/L2/L3/L4 q3 stimuli (rewritten) are not turn quotes and evidence is not inside stimulus; L1 q3 and L3 q3 distractorFeedback has stray key "other" (must equal wrong options exactly); all four reorder sentences are not quoted from a turn. Quote real turn text (or have the validator rule consciously changed).
- H4 L1 q1 ambiguous: "what does Eli like to do" - o2 (songs) is also said by Eli ("j'ecoute aussi des chansons"). Reword prompt to the first activity, or change distractor.
- M1 Grammar questions (skill=grammar) are lexical, not the tip: L1 tip peux+infinitive vs q3 dessiner/cuisiner; L2 tip au/a la vs q3 sors/reste; L3 tip "A quelle heure" vs q3 si/ou; L4 tip du/le vs q3 nage/danse. Make each test its tip. L1 tip example "Tu peux choisir un jeu" is not in the lesson (peux appears nowhere in L1); tie to aimer+infinitive instead.
- M2 L3 q3: "Apporte un jeu ou tu veux" is grammatical French; second option not clearly wrong. Use a clearer distractor.
- M3 L4 q3 and L2 q3: distractor grammatical, wrong only by dialogue meaning, but stimulus lacks that context. Add context in stimulus.
- M4 L3 tip "A quelle heure ?" is one phrase, weak vs note interrogation; fine only if q tests it.
- L1 L1 q1 stimulus mixes a turn and an invented sentence ("Eli aime dessiner dans son carnet"); keep to a real turn.
- L2 L4 tip mixes two points (faire du sport and le jazz); keep one.

## Passes
1 correctness: French/Persian turns, vocabulary, translations correct; reorder orders unique. Verdict PASS (content), flagged H4/M2.
2 adversarial: distractorFeedback wrong (H1), ambiguity H4/M2. REVISE.
3 schema: shape matches u5 except feedback arrays, stray key, quote rules, grammar tip/question linkage. REVISE.
