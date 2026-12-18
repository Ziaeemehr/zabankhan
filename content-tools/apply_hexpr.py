#!/usr/bin/env python3
"""Apply haiku expression translations (hx/N/out.json: {"word|pos|sense": fa|null}) to sense_fa as passed/haiku.
Only pure-Persian, short values are taken; null/invalid rows stay todo."""
import json, re, sqlite3, sys, glob
db = sqlite3.connect(sys.argv[1], timeout=120)
ok = bad = 0
for path in sorted(glob.glob(sys.argv[2])):
    for key, fa in json.load(open(path, encoding="utf-8")).items():
        if not fa or not re.search(r"[؀-ۿ]", fa) or re.search(r"[A-Za-z]", fa) or len(fa) > 120:
            bad += 1
            continue
        w, pos, s = key.rsplit("|", 2)
        ok += db.execute("UPDATE sense_fa SET fa=?, status='passed', source='haiku' WHERE word=? AND pos=? AND sense=? AND status='todo'", (fa.strip(), w, pos, int(s))).rowcount
db.commit()
print(f"applied {ok}, skipped {bad}")
