# French evidence audit

Design and implementation: Sol. Review execution: gpt-6-luna, low effort.

The input audit TSV needs word, pos, english, old_fa, new_fa, stage and
preference columns. Currently `prepare` selects `preference=uncertain` rows.
This is a pilot for disputed translations, not yet a whole-dictionary scan.

```sh
python3 content-tools/audit_persian_dictionary.py prepare AUDIT.tsv SOURCE_PACK FRENCH_DUMP.jsonl.gz RUN_DIR
bash content-tools/run_french_audit.sh RUN_DIR 3
```

Each worker saves checkpoints. Rerun with the same worker count after a failure.
`apply` writes a staged pack and TSV report; inspect decisions before promotion.
French definitions are shared once per request. Cases without evidence require no
model request. All French senses are retained; examples remain in the manifest
for inspection rather than being repeated in the model prompt.

Do not treat model confidence or a cited evidence ID as independently proven
correctness. Compare compact and full-context decisions before increasing scale.

Current publication limitation: `publish` updates JSON pack shards, but does not
synchronize the canonical SQLite translation database. Until database synchronization
and rollback are implemented, do not use it for bulk promotion: a future database
rebuild can overwrite pack-only changes. Parallel workers speed execution; they do
not reduce token cost. Use usage logs to measure input/output tokens per sense.
