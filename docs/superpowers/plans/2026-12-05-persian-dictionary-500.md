# Persian dictionary: first 500 headwords

Approved scope: three parallel Codex processes using `gpt-6-luna`, effort `low`; regenerate sense-level Persian and judge in a separate call. Examples are outside this run. No commits or publication.

Use the existing generation and judgement prompts against the current compact pack, rather than the older SQLite export. Select 500 distinct headwords by their lowest frequency-rank ID, including every part of speech. Each worker owns separate checkpoints and logs. Merge only high-confidence, structurally valid translations receiving `ok`; retain original values otherwise.

- [x] Add a Bash coordinator and Python prepare/worker/merge operations, reusing existing Codex helpers.
- [x] Verify selection, strict response IDs, preservation of unrelated fields, source hashes and incomplete-worker rejection with offline tests (9 passing).
- [x] Run three workers against a read-only source; stage the complete updated pack in `content-tools/out/persian-500-2026-12-05`.
- [x] Verify the staged diff, coverage and report: 1,816 senses generated, 1,519 accepted, 379 changed; 297 proposals retained the original translation. All 88,673 entries checked for unrelated changes; 33 reverse shards verified. Source hashes unchanged.

The source pack stays untouched. Automatic judgement is a filter, not evidence of human review. Failure or quota exhaustion must leave resumable checkpoints and prevent merging incomplete results.

Execution adjustment: initial 60-sense responses occasionally omitted IDs. Those responses were rejected. Generation and judgement now use 30-sense batches with three bounded attempts; completed checkpoints are reused. The staged Persian reverse search index is refreshed using the existing dictionary pack builder.
