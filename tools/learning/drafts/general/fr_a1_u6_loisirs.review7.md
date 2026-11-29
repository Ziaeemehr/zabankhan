# Review 7: fr_a1_u6_loisirs.json
sha256: 19c9befb9e68f8efaa52f49d450c8de40c289638be9c6734edee87a0bf9629e2
Verdict: REVISE (2 high, 0 medium, 3 low)

## Review6 findings
H1 fixed (no guillemets). H2 fixed (L2 q3 is turn 2 text). H3 fixed ("Vers sept ___."). H4 fixed ("Tu fais ___ sport cette année ?"). L1 fixed ("ورق‌بازی‌اش"). L2 fixed (tip reworded). L3 fixed (hint dropped).
Fill-in rule (validate_dialogues.py 76-78) checked by reading and by running validate_lesson: all 4 fill-ins and all 4 reorders pass (tokens = sentence words, shuffled, sentence quotes a turn). Only the error below.

## Findings
- H1 high L2 q1 distractorFeedback has keys o2 AND o1, but o2 is the accepted option. Validator: "distractorFeedback must cover every wrong option" FAILS (ran it). Delete the o2 entry, keep o1.
- H2 high L2 q3 feedback "پیش از نام مذکرِ پارک" and distractor "parc مذکر است": leftover from the old sentence; the stimulus is "au marché". Replace parc with marché (مذکر).
- L1 low L3 q3 grammar question (heures) does not match the L3 tip (À quelle heure, noteId interrogation). Add a tip example or note about "sept heures", or accept.
- L2 low L4 vocabulary/turns: "quelqu'un", "municipale" slightly above A1; "municipale" is glossed, "quelqu'un" is not. Gloss or simplify.
- L3 low L1 q1 prompt "چه کاری را دوست دارد" while turn 4 shows Éli also does another thing; stimulus pins turn 2, fine, but q2 then asks the other. No fix needed beyond keeping stimuli.

## Passes
1 correctness: French and Persian correct; one correct answer each; reorders have one natural order (capital first, period last). PASS except H2 text error.
2 adversarial: none of the 24 turns occurs in u1-u5 or tcf-questions.json (substring check; "À quelle heure" fragment appears twice, review only). Edito/Taxi/Grammaire progressive/Grammaire en dialogues not available offline, not verified. Distractors plausible, no second correct answer. PASS.
3 schema: keys as u5 plus grammarTips; 6 turns, 5 vocab, 4 questions per lesson; noteIds present/prepositions-de-lieu/interrogation/articles exist in notes.json; 1 tip, 1 grammar question each (§10.6). FAIL only on H1.

Enjoyment/A1: friendly and concrete (party invite, weekend plans); level A1 fits.
