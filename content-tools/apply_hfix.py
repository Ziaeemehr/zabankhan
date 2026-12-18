#!/usr/bin/env python3
"""Apply haiku review fixes (hfix.*.tsv: word,pos,sense,verdict,new_fa) to sense_fa.
A valid Persian new_fa replaces fa (source 'haiku'); a wrong_word/wrong_sense without a fix drops the row to 'uncertain'; awkward without a fix is kept."""
import re, sqlite3, sys, glob
db = sqlite3.connect(sys.argv[1], timeout=120)
fixed = dropped = kept = 0
for path in sorted(glob.glob(sys.argv[2])):
    for line in open(path, encoding="utf-8"):
        p = line.rstrip("\n").split("\t")
        if len(p) < 4:
            continue
        w, pos, s, verdict = p[0], p[1], p[2], p[3]
        fa = p[4].strip() if len(p) > 4 else ""
        if not s.isdigit():
            continue
        if fa and re.search(r"[؀-ۿ]", fa) and not re.search(r"[A-Za-z]", fa) and len(fa) < 120:
            n = db.execute("UPDATE sense_fa SET fa=?, source='haiku' WHERE word=? AND pos=? AND sense=? AND status='passed'", (fa, w, pos, int(s))).rowcount
            fixed += n
        elif verdict in ("wrong_word", "wrong_sense"):
            dropped += db.execute("UPDATE sense_fa SET status='uncertain' WHERE word=? AND pos=? AND sense=? AND status='passed'", (w, pos, int(s))).rowcount
        else:
            kept += 1
db.commit()
print(f"fixed {fixed}, dropped to uncertain {dropped}, kept {kept}")
