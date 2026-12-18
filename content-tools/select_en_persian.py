#!/usr/bin/env python3
"""Pick Persian meanings per English sense with Luna (effort low) from the candidates in out/en/en_work.sqlite.

    select_en_persian.py [--db out/en/en_work.sqlite] [--words 5000] [--shard I/N] [--batch 30]

Takes the `--words` most frequent single-word lemmas, every `todo` sense of them, and the `fa_cand` candidates
(Wiktionary with sense hint, shirin without POS). Luna chooses or corrects 1-3 equivalents per sense.
Writes sense_fa: status `passed` + source `luna` (high confidence) or `uncertain` (kept for review).
Resumable: only `todo` rows are processed. Shards split words by rowid, write to one WAL database.
"""
import argparse, json, re, sqlite3, subprocess, sys, tempfile
from pathlib import Path

PERSIAN = re.compile(r"[؀-ۿ]")
SCHEMA = {"type": "object", "additionalProperties": False, "required": ["items"], "properties": {"items": {"type": "array", "items": {
    "type": "object", "additionalProperties": False, "required": ["id", "fa", "confidence"],
    "properties": {"id": {"type": "string"}, "fa": {"type": ["string", "null"]}, "confidence": {"type": "string", "enum": ["high", "low"]}}}}}}
PROMPT = """You write the Persian side of an English learner's dictionary. Each line is ONE sense: id, word, pos, en (its English gloss), candidates.
candidates are noisy suggestions from other dictionaries (some belong to other senses of the word, some are wrong). Rules:
- fa = 1-3 natural Persian equivalents of THIS sense only, most common first, separated by "، ". Verbs as Persian infinitives.
- Use a candidate only if it fits this sense and this part of speech; fix or replace it if it does not; never copy a wrong one.
- Persian script only, no Latin letters, no explanations, under 120 characters.
- If candidates do not fit, write the best natural equivalents yourself; a second pass means a first attempt was unsure, so decide from the English gloss and the word's usual meaning.
- confidence "low" and fa null when you are not sure (also for pure grammar glosses such as 'plural of X').
Answer JSON only: {"items":[{"id":...,"fa":...,"confidence":"high|low"}]} covering every id.

"""


def ask(prompt):
    with tempfile.TemporaryDirectory() as tmp:
        Path(tmp, "s.json").write_text(json.dumps(SCHEMA))
        r = subprocess.run(["codex", "exec", "-m", "gpt-6-luna", "-c", "model_reasoning_effort=low", "-s", "read-only", "--ephemeral",
                            "--skip-git-repo-check", "-C", tmp, "--output-schema", f"{tmp}/s.json", "-o", f"{tmp}/a.json", prompt],
                           capture_output=True, text=True, timeout=900, stdin=subprocess.DEVNULL)
        if r.returncode:
            raise RuntimeError(r.stderr[-300:])
        return json.loads(Path(tmp, "a.json").read_text())


def valid(fa):
    return isinstance(fa, str) and PERSIAN.search(fa) and not re.search(r"[A-Za-z]", fa) and len(fa) < 120


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--db", default=str(Path(__file__).parent / "out/en/en_work.sqlite"))
    p.add_argument("--words", type=int, default=5000)
    p.add_argument("--shard", default="0/1")
    p.add_argument("--batch", type=int, default=30)
    p.add_argument("--expressions", action="store_true", help="multi-word entries (phrasal verbs, idioms) instead of single words")
    p.add_argument("--status", default="todo", choices=["todo", "uncertain"], help="uncertain = second pass over rows the first pass left unsure")
    a = p.parse_args()
    i, n = map(int, a.shard.split("/"))
    db = sqlite3.connect(a.db, timeout=120)
    if db.execute("PRAGMA journal_mode").fetchone()[0] != "wal":
        db.execute("PRAGMA journal_mode=WAL")
    words = [w for (w,) in db.execute(f"SELECT word FROM entry WHERE word {'LIKE' if a.expressions else 'NOT LIKE'} '% %' GROUP BY word ORDER BY MAX(frequency) DESC LIMIT ?", (a.words,))]
    mine = [w for k, w in enumerate(words) if k % n == i]
    cand = {}
    for w, pos, src, fa, hint in db.execute("SELECT word,pos,source,fa,sense_hint FROM fa_cand"):
        c = cand.setdefault((w, pos), [])
        if len(c) < 12:
            c.append({"fa": fa, "hint": hint} if hint else fa)
    todo = []
    for w in mine:
        for pos, sense, gloss in db.execute("SELECT pos,sense,gloss FROM sense_fa WHERE word=? AND status=? AND sense<5 ORDER BY pos,sense", (w, a.status)):
            todo.append({"id": f"{w}|{pos}|{sense}", "word": w, "pos": pos, "en": gloss[:200], "candidates": cand.get((w, pos), [])})
    print(f"shard {i}/{n}: {len(mine)} words, {len(todo)} senses", flush=True)
    for o in range(0, len(todo), a.batch):
        chunk = todo[o:o + a.batch]
        got = {}
        for _ in range(3):
            try:
                got = {x["id"]: x for x in ask(PROMPT + "\n".join(json.dumps(x, ensure_ascii=False) for x in chunk))["items"]}
                break
            except Exception as e:
                print("retry:", e, file=sys.stderr, flush=True)
        for it in chunk:
            x = got.get(it["id"])
            if not x:
                continue  # stays todo, retried on the next run
            w, pos, sense = it["id"].split("|")
            ok = x["confidence"] == "high" and valid(x["fa"])
            db.execute("UPDATE sense_fa SET fa=?, source='luna', status=? WHERE word=? AND pos=? AND sense=? AND status=?",
                       (x["fa"] if valid(x["fa"]) else None, "passed" if ok else "uncertain", w, pos, int(sense), a.status))
        db.commit()
        print(f"shard {i}: {o + len(chunk)}/{len(todo)}", flush=True)


if __name__ == "__main__":
    main()
