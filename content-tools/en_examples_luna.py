#!/usr/bin/env python3
"""Finish English example sentences with Luna (effort low). Work db: out/en/examples/work_examples.sqlite (tables added only).

  en_examples_luna.py verify   [--shard I/N] [--batch 30] [--limit ROWS]   check POS of staged Tatoeba examples (words with >=2 POS entries)
  en_examples_luna.py generate [--shard I/N] [--batch 20] [--limit WORDS]  write one example per still-missing entry (source 'luna')
  en_examples_luna.py export                                               patched packs in out/en/examples_final/{v2,learner/v1}
Resumable (rows already in example_check / example_gen are skipped); shards write to one WAL database."""
import argparse, csv, json, re, shutil, sqlite3, subprocess, sys, tempfile
from collections import defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
from en_tatoeba_examples import BAD, MIN_W, MAX_W, OUT, EX  # noqa: E402

FINAL = OUT / "examples_final"
EXPR = {"phrasal verb", "phrase", "idiom", "proverb"}
SKIP_W = {"someone", "something", "one's", "oneself", "somebody", "one", "sb", "sth"}
TOK = re.compile(r"[a-z]+(?:'[a-z]+)?")

VERIFY_SCHEMA = {"type": "object", "additionalProperties": False, "required": ["items"], "properties": {"items": {"type": "array", "items": {
    "type": "object", "additionalProperties": False, "required": ["id", "pos_found"],
    "properties": {"id": {"type": "string"}, "pos_found": {"type": "string"}}}}}}
GEN_SCHEMA = {"type": "object", "additionalProperties": False, "required": ["items"], "properties": {"items": {"type": "array", "items": {
    "type": "object", "additionalProperties": False, "required": ["id", "text"],
    "properties": {"id": {"type": "string"}, "text": {"type": ["string", "null"]}}}}}}
VERIFY_PROMPT = """Each line: id, sentence, word, candidates (parts of speech the word has in a dictionary).
Decide which candidate part of speech the word has IN THIS SENTENCE (inflected forms count). pos_found must be exactly one candidate string,
or "none" (the word does not occur, or none of the candidates fits), or "unnatural" (the sentence is ungrammatical or odd). Cover every id.
Answer JSON only: {"items":[{"id":...,"pos_found":...}]}

"""
GEN_PROMPT = """Each line: id, word, pos, gloss. Write ONE short natural English example sentence per line:
- 6-14 words, B1 level, everyday context, no names, no profanity, no violence or politics.
- It must use the word (an inflected form is fine) as the given pos and in the sense of the gloss. For phrasal verbs and idioms use the whole expression (the verb may be inflected).
- text null if you cannot do it well. Cover every id.
Answer JSON only: {"items":[{"id":...,"text":...}]}

"""


def ask(prompt, schema):
    with tempfile.TemporaryDirectory() as tmp:
        Path(tmp, "s.json").write_text(json.dumps(schema))
        r = subprocess.run(["codex", "exec", "-m", "gpt-6-luna", "-c", "model_reasoning_effort=low", "-s", "read-only", "--ephemeral",
                            "--skip-git-repo-check", "-C", tmp, "--output-schema", f"{tmp}/s.json", "-o", f"{tmp}/a.json", prompt],
                           capture_output=True, text=True, timeout=900, stdin=subprocess.DEVNULL)
        if r.returncode:
            raise RuntimeError(r.stderr[-300:])
        return json.loads(Path(tmp, "a.json").read_text())["items"]


def ask_retry(prompt, schema):
    for _ in range(3):
        try:
            return {x["id"]: x for x in ask(prompt, schema)}
        except Exception as e:
            print("retry:", e, file=sys.stderr, flush=True)
    return {}


# ---- pure logic (tested) ----
def decide(pos, found, free):
    """pos: the entry's POS; found: Luna's answer; free: other candidate POS entries without an example.
    Returns ('keep',), ('move', pos2) or ('drop',)."""
    if found == pos:
        return ("keep",)
    if found in free:
        return ("move", found)
    return ("drop",)


def contains_headword(text, word, forms):
    """True if text has the headword or a known inflected form; multi-word: first token via forms, the rest literally."""
    toks = set(TOK.findall(text.lower()))
    parts = [p for p in word.lower().split() if p not in SKIP_W]
    if not parts:
        return False
    head = {parts[0]} | {f.lower().split()[0] for f in forms}
    return bool(toks & head) and all(p in toks for p in parts[1:])


def text_ok(text, word, forms):
    n = len(text.split())
    return (isinstance(text, str) and MIN_W <= n <= MAX_W and text.isascii() and text.rstrip()[-1:] in ".!?"
            and not (set(TOK.findall(text.lower())) & BAD) and contains_headword(text, word, forms))


def patch_entries(entries, wire, remove, add):
    """remove: {(word,pos,sense): text}; add: {(word,pos,sense): text}. Mutates entries; returns number of changes."""
    n = 0
    for e in entries:
        w, p, senses = (e[1], e[2], e[7]) if wire else (e["word"], e["pos"], e["senses"])
        for i, s in enumerate(senses):
            k = (w, p, i)
            t = remove.get(k)
            if t:
                if wire:
                    s[4] = [x for x in s[4] if x[0] != t]
                elif s.get("ex") == t:
                    s["ex"] = ""
                n += 1
            t = add.get(k)
            if t:
                if wire:
                    s[4].append([t, "", ""])
                elif not s.get("ex"):
                    s["ex"] = t
                n += 1
    return n


# ---- db ----
def connect():
    db = sqlite3.connect(EX / "work_examples.sqlite", timeout=120)
    if db.execute("PRAGMA journal_mode").fetchone()[0] != "wal":
        db.execute("PRAGMA journal_mode=WAL")
    db.execute("CREATE TABLE IF NOT EXISTS example_check(example_id TEXT PRIMARY KEY, verdict TEXT, pos_found TEXT, status TEXT)")
    db.execute("CREATE TABLE IF NOT EXISTS example_gen(word TEXT, pos TEXT, sense INTEGER, text TEXT, status TEXT, source TEXT DEFAULT 'luna', PRIMARY KEY(word,pos))")
    return db


def staged_rows():
    with open(EX / "staged.tsv", encoding="utf-8") as f:
        return list(csv.DictReader(f, delimiter="\t", quoting=csv.QUOTE_NONE))


def eid(r):
    return f"{r['word']}|{r['pos']}|{r['tatoeba_id']}"


def run_verify(a):
    db = connect()
    i, n = map(int, a.shard.split("/"))
    poss = defaultdict(set)
    for w, p in db.execute("SELECT word,pos FROM entry"):
        poss[w].add(p)
    done = {x for (x,) in db.execute("SELECT example_id FROM example_check")}
    todo = [r for r in staged_rows() if len(poss[r["word"]]) >= 2 and eid(r) not in done]
    todo = [r for k, r in enumerate(todo) if k % n == i][:a.limit]
    print(f"verify shard {i}/{n}: {len(todo)} rows", flush=True)
    for o in range(0, len(todo), a.batch):
        chunk = todo[o:o + a.batch]
        lines = [json.dumps({"id": eid(r), "sentence": r["text"], "word": r["word"], "candidates": sorted(poss[r["word"]])}, ensure_ascii=False) for r in chunk]
        got = ask_retry(VERIFY_PROMPT + "\n".join(lines), VERIFY_SCHEMA)
        for r in chunk:
            x = got.get(eid(r))
            if not x:
                continue
            f = x["pos_found"]
            verdict = "pos" if f in poss[r["word"]] else ("unnatural" if f == "unnatural" else "none")
            db.execute("INSERT OR REPLACE INTO example_check VALUES(?,?,?,'done')", (eid(r), verdict, f if verdict == "pos" else None))
        db.commit()
        print(f"verify {i}: {o + len(chunk)}/{len(todo)}", flush=True)


def run_generate(a):
    db = connect()
    i, n = map(int, a.shard.split("/"))
    done = {(w, p) for w, p in db.execute("SELECT word,pos FROM example_gen WHERE status!='error'")}
    rows = [json.loads(l) for l in open(EX / "still_missing.jsonl")]
    rows = [r for r in rows if r["senses"]]
    rows.sort(key=lambda r: (" " in r["word"], -r["zipf"]))  # stable: single words first, by frequency
    rows = [r for r in rows[:a.limit] if (r["word"], r["pos"]) not in done] if a.limit else [r for r in rows if (r["word"], r["pos"]) not in done]
    rows = [r for k, r in enumerate(rows) if k % n == i]
    forms = defaultdict(set)
    for form, lemma, pos in db.execute("SELECT word,lemma,pos FROM redirect"):
        forms[(lemma, pos)].add(form)
    print(f"generate shard {i}/{n}: {len(rows)} entries", flush=True)
    for o in range(0, len(rows), a.batch):
        chunk = rows[o:o + a.batch]
        lines = [json.dumps({"id": f"{r['word']}|{r['pos']}", "word": r["word"], "pos": r["pos"], "gloss": r["senses"][0]["gloss"][:160]}, ensure_ascii=False) for r in chunk]
        got = ask_retry(GEN_PROMPT + "\n".join(lines), GEN_SCHEMA)
        for r in chunk:
            x = got.get(f"{r['word']}|{r['pos']}")
            if not x:
                continue
            t = (x["text"] or "").strip().translate({0x2019: 0x27, 0x2018: 0x27, 0x201c: 0x22, 0x201d: 0x22})  # curly quotes -> ASCII
            ok = text_ok(t, r["word"], forms[(r["word"], r["pos"])])
            db.execute("INSERT OR REPLACE INTO example_gen VALUES(?,?,?,?,?,'luna')",
                       (r["word"], r["pos"], r["senses"][0]["sense"], t, "ok" if ok else "rejected"))
        db.commit()
        print(f"generate {i}: {o + len(chunk)}/{len(rows)}", flush=True)


def plan(db, staged, checks, gens):
    """Returns (remove, add) dicts keyed (word,pos,sense) from verdicts. staged rows: dicts; checks {example_id: (verdict,pos_found)}."""
    first = {}
    for w, p, s in db.execute("SELECT e.word,e.pos,min(s.position) FROM entry e JOIN sense s ON s.entry_id=e.id GROUP BY e.id"):
        first[(w, p)] = s
    has = {(w, p) for w, p in db.execute("SELECT e.word,e.pos FROM entry e JOIN sense s ON s.entry_id=e.id JOIN example x ON x.sense_id=s.id")}
    staged_keys = {(r["word"], r["pos"]) for r in staged}
    kept, bad = {(r["word"], r["pos"]) for r in staged}, []
    for r in staged:  # first pass: who keeps what
        v = checks.get(eid(r))
        if v and v[1] != r["pos"]:
            kept.discard((r["word"], r["pos"]))
            bad.append((r, v))
    remove = {(r["word"], r["pos"], int(r["sense"])): r["text"] for r, _ in bad}
    add = {}
    for r, (verdict, found) in bad:
        free = {p for (w, p) in first if w == r["word"] and (w, p) not in has and (w, p) not in kept and (w, p) not in staged_keys - kept}
        act = decide(r["pos"], found, free)
        if act[0] == "move":
            kept.add((r["word"], act[1]))
            add[(r["word"], act[1], first[(r["word"], act[1])])] = r["text"]
    for (w, p, s, t) in gens:
        if (w, p) not in has and (w, p) not in kept:
            add[(w, p, s)] = t
    return remove, add


def run_export(a):
    db = connect()
    staged = staged_rows()
    checks = {x: (v, f) for x, v, f in db.execute("SELECT example_id,verdict,pos_found FROM example_check WHERE status='done'")}
    gens = list(db.execute("SELECT word,pos,sense,text FROM example_gen WHERE status='ok'"))
    remove, add = plan(db, staged, checks, gens)
    print(f"remove {len(remove)} tatoeba examples, add {len(add)} (moved + luna)")
    before = {}
    for name, wire in (("v2", True), ("learner/v1", False)):
        dst = FINAL / name
        if dst.exists():
            shutil.rmtree(dst)
        shutil.copytree(EX / name, dst)
        tot = has = 0
        for fp in dst.glob("*.json"):
            if fp.name == "index.json":
                continue
            d = json.loads(fp.read_text())
            if not isinstance(d.get("entries"), list):
                continue
            if patch_entries(d["entries"], wire, remove, add):
                fp.write_text(json.dumps(d, ensure_ascii=False, separators=(",", ":")))
            for e in d["entries"]:
                tot += 1
                has += any((s[4] if wire else s.get("ex")) for s in (e[7] if wire else e["senses"]))
        shutil.copy(EX / "tatoeba_credits.tsv", dst / "tatoeba_credits.tsv")
        before[name] = (has, tot)
        if wire:  # stage count measured on the real shards, not taken from the report
            mid = 0
            for fp in (EX / name).glob("*.json"):
                d = json.loads(fp.read_text())
                if isinstance(d.get("entries"), list):
                    mid += sum(any(s[4] for s in e[7]) for e in d["entries"])
    base_has = db.execute("SELECT count(DISTINCT s.entry_id) FROM sense s JOIN example x ON x.sense_id=s.id").fetchone()[0]
    tot = before["v2"][1]
    print(f"entries with example: base {base_has}/{tot} ({100*base_has/tot:.1f}%) -> tatoeba stage unverified "
          f"{mid}/{tot} ({100*mid/tot:.1f}%) -> final {before['v2'][0]}/{tot} ({100*before['v2'][0]/tot:.1f}%)")


def main():
    p = argparse.ArgumentParser()
    p.add_argument("mode", choices=["verify", "generate", "export"])
    p.add_argument("--shard", default="0/1")
    p.add_argument("--batch", type=int, default=None)
    p.add_argument("--limit", type=int, default=None)
    a = p.parse_args()
    a.batch = a.batch or (30 if a.mode == "verify" else 20)
    {"verify": run_verify, "generate": run_generate, "export": run_export}[a.mode](a)


if __name__ == "__main__":
    main()
