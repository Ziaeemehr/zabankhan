#!/usr/bin/env bash
set -euo pipefail

pack=../zabankhan-dict/fr/v2
db=../zabankhan-dict/dist/fr-v2.sqlite
fr=../zabankhan-dict-src/frwiktionary-fr.jsonl.gz
en=../zabankhan-dict-src/kaikki.org-dictionary-French.jsonl.gz
mkdir -p content-tools/out
out=$(mktemp -d content-tools/out/family-verification.XXXXXX)

python3 -m unittest discover -s content-tools -p test_complete_word_families.py -v

stage_families() {
    local mode=$1
    shift
    python3 content-tools/complete_word_families.py "$pack" "$db" "$fr" "$out/$mode" "$@"
}
stage_families reviewed
stage_families coverage --english-dump "$en"
stage_families rich --english-dump "$en" --rich-families

python3 - "$pack" "$out" <<'PY'
from collections import Counter
from contextlib import closing
import json
from pathlib import Path
import sqlite3
import sys

source, output = map(Path, sys.argv[1:])
def load(path):
    return json.loads(path.read_text(encoding="utf-8"))

shards = load(source / "index.json")["shards"]
previous_evidence = []
for mode in ("reviewed", "coverage", "rich"):
    directory = output / mode
    report = load(directory / "report.json")
    evidence = report["evidence"]
    assert evidence[:len(previous_evidence)] == previous_evidence, mode
    db_path = (directory / "dictionary.sqlite").resolve().as_uri() + "?mode=ro"
    with closing(sqlite3.connect(db_path, uri=True)) as db:
        assert db.execute("PRAGMA quick_check").fetchone() == ("ok",), mode
        stored = {(word, pos): json.loads(family) for word, pos, family in
                  db.execute("SELECT word,pos,word_family FROM entry")}
    checked = set()
    for shard in shards:
        before = load(source / f"{shard}.json")["entries"]
        after = load(directory / "pack" / f"{shard}.json")["entries"]
        for original, staged in zip(before, after, strict=True):
            key = tuple(staged[1:3])
            assert original[:12] == staged[:12] and original[13:] == staged[13:], key
            assert (staged[12] if len(staged) > 12 else []) == stored[key], key
            checked.add(key)
    assert checked == stored.keys(), mode
    new_entries = {tuple(edge["from"]) for edge in evidence[len(previous_evidence):]}
    for edge in evidence:
        start, end = tuple(edge["from"]), tuple(edge["to"])
        assert list(end) in stored[start] and list(start) in stored[end], (start, end)
    for key in new_entries:
        counts = Counter(pos for word, pos in stored[key] if (word, pos) != key)
        assert max(counts.values(), default=0) <= 8, key
    print(f"{mode}: {len(checked)} entries, {len(evidence)} added directed links "
          f"({len(evidence)-len(previous_evidence)} beyond the preceding mode)")
    previous_evidence = evidence
PY
printf 'Verified bundles and reports: %s\n' "$out"
