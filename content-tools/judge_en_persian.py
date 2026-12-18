#!/usr/bin/env python3
"""Independent Luna judge over a random sample of passed Persian senses.

    judge_en_persian.py [--db out/en/en_work.sqlite] [--n 500] [--seed 7] [--out out/en/judge.jsonl]
Verdict per sense: ok | wrong_sense | wrong_word | awkward. Prints the error rate and writes the failures for review.
"""
import argparse, json, random, sqlite3, subprocess, tempfile
from pathlib import Path

SCHEMA = {"type": "object", "additionalProperties": False, "required": ["items"], "properties": {"items": {"type": "array", "items": {
    "type": "object", "additionalProperties": False, "required": ["id", "verdict", "note"],
    "properties": {"id": {"type": "string"}, "verdict": {"type": "string", "enum": ["ok", "wrong_sense", "wrong_word", "awkward"]}, "note": {"type": "string"}}}}}}
PROMPT = """You review an English-Persian learner dictionary. Each line: id, word, pos, en (English gloss of one sense), fa (proposed Persian equivalents).
Verdict: ok = fa is a correct, natural equivalent of THIS sense; wrong_sense = correct for another sense of the word; wrong_word = wrong or unrelated; awkward = understandable but unnatural or not what a Persian speaker would say. note: max 8 words.
Answer JSON only: {"items":[{"id":...,"verdict":...,"note":...}]} covering every id.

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


def main():
    p = argparse.ArgumentParser()
    here = Path(__file__).parent
    p.add_argument("--db", default=str(here / "out/en/en_work.sqlite"))
    p.add_argument("--n", type=int, default=500)
    p.add_argument("--all-words", type=int, default=0, help="judge EVERY passed luna row of the N most frequent single words; flagged rows go back to status 'uncertain'")
    p.add_argument("--shard", default="0/1")
    p.add_argument("--seed", type=int, default=7)
    p.add_argument("--out", default=str(here / "out/en/judge.jsonl"))
    a = p.parse_args()
    db = sqlite3.connect(a.db, timeout=120)
    rows = db.execute("SELECT word,pos,sense,gloss,fa FROM sense_fa WHERE status='passed' AND source='luna'").fetchall()
    if a.all_words:
        i, n = map(int, a.shard.split("/"))
        top = [w for (w,) in db.execute("SELECT word FROM entry WHERE word NOT LIKE '% %' GROUP BY word ORDER BY MAX(frequency) DESC LIMIT ?", (a.all_words,))]
        mine = {w for k, w in enumerate(top) if k % n == i}
        rows = sorted(r for r in rows if r[0] in mine)
        a.out = a.out + f".all{i}"
    else:
        random.Random(a.seed).shuffle(rows)
        rows = rows[:a.n]
    res = []
    for o in range(0, len(rows), 25):
        chunk = rows[o:o + 25]
        lines = [json.dumps({"id": f"{w}|{pos}|{s}", "word": w, "pos": pos, "en": g[:200], "fa": fa}, ensure_ascii=False) for w, pos, s, g, fa in chunk]
        got = {}
        for _ in range(3):
            try:
                got = {x["id"]: x for x in ask(PROMPT + "\n".join(lines))["items"]}
                break
            except Exception as e:
                print("retry:", e)
        for w, pos, s, g, fa in chunk:
            x = got.get(f"{w}|{pos}|{s}", {"verdict": "unjudged", "note": ""})
            if a.all_words and x["verdict"] in ("wrong_sense", "wrong_word", "awkward"):
                db.execute("UPDATE sense_fa SET status='uncertain' WHERE word=? AND pos=? AND sense=? AND source='luna' AND status='passed'", (w, pos, s))
            res.append({"word": w, "pos": pos, "sense": s, "en": g, "fa": fa, **{k: x[k] for k in ("verdict", "note")}})
    db.commit()
    Path(a.out).write_text("\n".join(json.dumps(r, ensure_ascii=False) for r in res))
    from collections import Counter
    c = Counter(r["verdict"] for r in res)
    print(dict(c), f"error rate {1 - c['ok'] / max(1, len(res)):.1%} of {len(res)}")


if __name__ == "__main__":
    main()
