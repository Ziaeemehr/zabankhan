# Final review: fr_exam_a1_tcf_irn_batch3.json
sha256: 0fd1668653e6756a5de44cce658fbfd1b8d3bb5ceacb32c87594f237a7765c54

Verdict: pass after one trivial fix.
Counts: high 0, medium 0, low 2, note 1.

Prior fixes verified: eo.1 p2 selfAssessment says 'هر دو بخش'; p1 selfAssessment names both items; p2 French instruction uses 'quelle tâche ménagère faites-vous'.

- fr_exam_a1_tcf_irn_batch3.json:323: low: instructionFr ends with "? ?" (double question mark typo). Change to a single "?".
- fr_exam_a1_tcf_irn_batch3.json:323: low: "tâche ménagère" is above A1 vocabulary; instructionFa already carries it. Optionally use "quel travail faites-vous à la maison ?" or keep as is.
- fr_exam_a1_tcf_irn_batch3.json:296: note: speakingPrompts key has no loader yet (schema note only).

Passes: CE answers and evidence strings all appear verbatim in stimulus; one correct option per question; distractors wrong; Persian feedback correct. Original text, no copying seen. JSON valid.
