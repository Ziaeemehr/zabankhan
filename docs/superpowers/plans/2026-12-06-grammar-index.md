# Grammar study index

User-directed design: add a branching study index at the beginning of grammar, linking every existing lesson in a pedagogical sequence. The existing Subjonctif route becomes one branch.

Approach: a single language-pack grammar/index.json owns ordered sections, nested branches, localized headings, aliases and note IDs. Reuse existing lesson navigation; a dedicated expandable index screen preserves its state on return. Search review paths use the same branches, replacing per-note review metadata. No separate content copy or dependency. An invalid index never hides the ordinary lesson list.

Plan: test nested parsing, order, aliases and reference validation; author all 80 French links exactly once; wire data loading, index entry and screen; migrate Subjonctif search; run full JDK17 gate and test on fr_test with the debug package. No commits. Existing unrelated changes remain untouched.
