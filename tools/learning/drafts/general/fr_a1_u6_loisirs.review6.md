# Review 6: fr_a1_u6_loisirs.json
sha256: de0c72848aee885664881a26925904e604256bbd4ee16678a1c57e5ceeecde6d
Verdict: REVISE (4 high, 0 medium, 3 low)

## Previous findings (review5)
- N1 fixed: noteId "present" exists in notes.json; tip and grammarNoteIds set.
- N2 fixed in content (L2 q3 uses a new turn), but see H2.
- N3 partly: answers hidden behind a blank, but see H1-H4.
- N4 fixed: L3 q4 is one sentence, tokens match, capital/period fix the order.
- N5 fixed ("samedi matin"). N6 fixed ("ورق‌بازی"; one leftover, see L1). N7 ok (fragment "À quelle heure" repeats u4, review only).

## Findings
- H1 high L1 q3, L2 q3, L3 q3, L4 q3: stimulus wrapped in « » . validate_exercise replaces ___ with the accepted option and requires the result to be a substring of a turn; « » is in no turn, so all four fail. u5 uses bare turn text (e.g. "J’habite dans une petite ___."). Remove the guillemets.
- H2 high L2 q3: "Je vais ___ parc avec ma sœur." is not in any turn (turn 2 is "je vais au marché avec mon cousin"). Validator fails. Use a real turn with a blank, e.g. "Oui, je vais ___ marché avec mon cousin." (but that gives away q1; then change q1 to a different turn, e.g. turn 4/6 about home or Sunday) or add a turn with a place.
- H3 high L3 q3: "La fête commence ___ ?" is not in any turn. Validator fails. Use turn 4 "Avec plaisir ! ___ ?" is odd; better "Je fais une petite ___ chez moi." or "Vers sept ___." with options heures/où-type; or rewrite turn so it holds the question.
- H4 high L4 q3: "Je fais ___ sport cette année ?" is not a turn ("Tu fais du sport cette année ?") and is a statement ending with "?". Validator fails. Use the exact turn: "Tu fais ___ sport cette année ?".
- L1 low L3 q2 distractorFeedback says "بازی کارتی‌اش", inconsistent with the vocabulary "ورق‌بازی". Use "ورق‌بازی‌اش".
- L2 low L1 grammarTip tipFa "مصدر به شکل پایهٔ فعل باقی می‌ماند" is vague/awkward; say "مصدر یعنی شکل اصلی فعل، مثل dessiner".
- L3 low L3 q3 prompt already says "about time", so the distractor "où" is trivially wrong. Drop the hint from the prompt once H3 is rewritten.

## Passes
1 correctness: French and Persian correct; one correct answer each; reorders unique (first word capitalised, last punctuated). PASS (apart from the L4 q3 "?" punctuation inside H4).
2 adversarial: no turn or sentence of u1-u5 or tcf-questions.json repeated (substring check on all 24 turns; only fragment "À quelle heure" from u4). Edito/Taxi/Grammaire progressive/Grammaire en dialogues not available offline, not verified. Distractors plausible, no second correct answer once the prompt is read. PASS.
3 schema: same keys as u5 plus grammarTips; 6 turns, 5 vocab, 4 questions, reorder tokens equal sentence words and are shuffled and quote a turn; note ids present/prepositions-de-lieu/interrogation/articles exist; 1 tip each, 1 grammar question each (§10.6 ok). FAIL on fill-in stimulus rule (H1-H4).

Enjoyment/A1: friendly, concrete (party invite best); vocabulary and grammar A1. Fill-in questions would become the weak spot only if they stay invented sentences.
