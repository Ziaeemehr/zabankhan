# Review 8: fr_a1_u6_loisirs.json
sha256: f7fe7a35c7f35a9f5ecabefac76a6232b8d54e54d649b2298a8704ff83156762
Verdict: PASS (0 high, 0 medium, 3 low)

## Review7 fixes
H1 fixed: L2 q1 distractorFeedback covers only o1 (wrong option). H2 fixed: L2 q3 feedback and distractor say marché (مذکر). Ran validate_lesson on all 4 lessons (with files_root): all OK.

## Findings (all low, optional)
- L1 L3 q3 grammar (heures) not covered by the L3 tip (À quelle heure, noteId interrogation). Accept, or add "sept heures" to the tip.
- L2 L4 turn 3 "quelqu'un" has no vocabulary entry (turn translation "با کسی" glosses it). Accept, or add vocab. Also vocab "municipale" = "شهری" while q1 option says "شهرداری"; harmless.
- L3 L1 q1 "what does Eli like" : o2 (listening to songs) is also something Eli does (turn 4), only pinned by the stimulus turn. Acceptable; the distractor feedback says so. L1 q3 tip uses noteId "present" for aimer+infinitive (tangential).

## Passes
1 correctness: French and Persian correct, one correct answer each, reorders have one natural order. PASS.
2 adversarial: none of the 24 turns occurs verbatim in u1-u5 or tcf-questions.json (script check). Edito/Taxi/Grammaire progressive/Grammaire en dialogues not available offline, not verified. Distractors plausible, no second correct answer. PASS.
3 schema: validator passes; fill-in stimuli with the accepted option are substrings of turns; noteIds present, prepositions-de-lieu, interrogation, articles exist in notes.json; 1 tip and 1 grammar question per lesson. PASS.

Enjoyment/A1: concrete, friendly (drawing, market, party, pool); A1 appropriate.
