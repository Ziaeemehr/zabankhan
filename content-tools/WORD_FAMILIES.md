# French family supplements

`complete_word_families.py` supplements existing v2 word families using an explicit
lemma/POS allowlist, checked against `derived` records in the French Wiktionary
JSONL dump. It adds only direct bidirectional links, not an unrestricted transitive
closure or same-spelling/POS guesses. Every target must exist in the dictionary.
The report cites the source page for each new edge. No model calls are needed.

```sh
python3 content-tools/complete_word_families.py PACK DATABASE FRENCH.jsonl.gz NEW_OUTPUT
```

The output contains a staged pack, matching SQLite family fields, changes.tsv and
report.json. Existing Persian translations are preserved in each input format.
Existing JSON families are authoritative when reconciling the two input formats.
The report separates new supplement links from pre-existing database drift.
The tool checks all staged SQLite family fields against the staged JSON entries.

Source: French Wiktionary, CC BY-SA 4.0. Supplements are in
`data/fr-family-supplements.json`. The dictionary resolver also loads the matching checked-in supplement at
`zabankhan-dict/tools/data/fr-family-supplements.json` during Démonette rebuilds
and shard-family refreshes. Keep the two supplement copies aligned when editing
the allowlist.
