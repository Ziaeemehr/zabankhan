#!/usr/bin/env python3
"""English learner-pack pilot: top-N words, Persian meanings by Luna with/without Wiktionary hints.

    pilot_en_meanings.py sample OUT_DIR [N]              # OUT_DIR/sample.jsonl (needs wordfreq, out/kaikki-en.jsonl.gz)
    pilot_en_meanings.py run {A,B} OUT_DIR I/N           # method A = alone, B = + wiktionary hints; shard I of N
    pilot_en_meanings.py score OUT_DIR                   # compare with wiktionary Persian pairs
Resumable: finished ids in OUT_DIR/<method>.<i>.jsonl are skipped. Luna runs at effort low.
"""
import gzip, json, re, subprocess, sys, tempfile
from pathlib import Path

HERE = Path(__file__).parent
POS = {"noun", "verb", "adj", "adv"}
PERSIAN = re.compile(r"[؀-ۿ]")
BATCH = 40
SHIRIN = "/private/tmp/claude-501/s/294583084924/scratchpad/shirin/dictionary.jsonl"
SCHEMA = {"type": "object", "additionalProperties": False, "required": ["items"], "properties": {"items": {"type": "array", "items": {
    "type": "object", "additionalProperties": False, "required": ["id", "fa", "confidence"],
    "properties": {"id": {"type": "string"}, "fa": {"type": ["string", "null"]}, "confidence": {"type": "string", "enum": ["high", "low"]}}}}}}
PROMPT = """Translate each English dictionary sense into 1-3 natural Persian equivalents of THIS sense only, most common first, separated by "، ". Verbs as Persian infinitives. Persian script only, no Latin letters, under 120 characters. Use null and confidence low if unsure.
{hint}Answer JSON only: {{"items":[{{"id":...,"fa":...,"confidence":"high|low"}}]}} covering every id.

"""
HINT = "Each line may carry wiktionary_fa: suggestions from Wiktionary. Prefer them when they fit this sense; never copy one that does not fit.\n"


def sample(out, n):
    from wordfreq import top_n_list
    cand = [w for w in top_n_list("en", 4000) if w.isalpha() and w.islower() and len(w) > 2]
    rank = {w: i for i, w in enumerate(cand)}
    found = {}
    with gzip.open(HERE / "out/kaikki-en.jsonl.gz", "rt") as f:
        for line in f:
            # cheap prefilter: skip lines for words we do not want without full json parse
            m = re.match(r'\{"pos": "(\w+)"', line)
            if not m or m.group(1) not in POS:
                continue
            e = json.loads(line)
            w = e.get("word")
            if w not in rank:
                continue
            glosses = []
            for s in e.get("senses", []):
                g = (s.get("glosses") or [""])[0]
                if g and not set(s.get("tags", [])) & {"obsolete", "archaic", "rare", "dated"} and "form of" not in g:
                    glosses.append(g)
                if len(glosses) == 2:
                    break
            if glosses:
                found.setdefault(w, []).append({"pos": e["pos"], "glosses": glosses})
    words = [w for w in cand if w in found][:n]
    fa = json.loads((HERE / "data/en-fa-wiktionary.json").read_text())
    rows = []
    for w in words:
        for p in found[w][:2]:
            for i, g in enumerate(p["glosses"]):
                hint = [x["fa"] for x in fa.get(w, []) if x.get("pos") == p["pos"]][:4]
                rows.append({"id": f"{w}:{p['pos']}:{i}", "word": w, "pos": p["pos"], "en": g, "hint": hint})
    Path(out).mkdir(parents=True, exist_ok=True)
    Path(out, "sample.jsonl").write_text("\n".join(json.dumps(r, ensure_ascii=False) for r in rows))
    print(len(words), "words", len(rows), "senses", sum(1 for r in rows if r["hint"]), "with hints")


def ask(prompt):
    with tempfile.TemporaryDirectory() as tmp:
        Path(tmp, "s.json").write_text(json.dumps(SCHEMA))
        r = subprocess.run(["codex", "exec", "-m", "gpt-6-luna", "-c", "model_reasoning_effort=low", "-s", "read-only", "--ephemeral",
                            "--skip-git-repo-check", "-C", tmp, "--output-schema", f"{tmp}/s.json", "-o", f"{tmp}/a.json", prompt],
                           capture_output=True, text=True, timeout=900, stdin=subprocess.DEVNULL)
        if r.returncode:
            raise RuntimeError(r.stderr[-300:])
        return json.loads(Path(tmp, "a.json").read_text())


def shirin(words):
    """Candidate Persian renderings (unlicensed dataset: hints for the model only, never shipped)."""
    out = {}
    for l in Path(SHIRIN).read_text().splitlines():
        x = json.loads(l)
        if x["english"] in words and len(out.setdefault(x["english"], [])) < 8 and x["persian"] not in out[x["english"]]:
            out[x["english"]].append(x["persian"])
    return out


def run(method, out, shard):
    i, n = map(int, shard.split("/"))
    rows = [json.loads(l) for l in Path(out, "sample.jsonl").read_text().splitlines()]
    words = sorted({r["word"] for r in rows})
    mine = {w for k, w in enumerate(words) if k % n == i}
    path = Path(out, f"{method}.{i}.jsonl")
    done = {json.loads(l)["id"] for l in path.read_text().splitlines()} if path.exists() else set()
    todo = [r for r in rows if r["word"] in mine and r["id"] not in done]
    cand = shirin(mine) if method == "C" else {}
    for o in range(0, len(todo), BATCH):
        chunk = todo[o:o + BATCH]
        lines = []
        for r in chunk:
            d = {"id": r["id"], "word": r["word"], "pos": r["pos"], "en": r["en"]}
            if method == "B" and r["hint"]:
                d["wiktionary_fa"] = r["hint"]
            if method == "C" and cand.get(r["word"]):
                d["wiktionary_fa"] = cand[r["word"]]
            lines.append(json.dumps(d, ensure_ascii=False))
        got = {}
        for _ in range(3):
            try:
                got = {x["id"]: x for x in ask(PROMPT.format(hint=HINT if method in "BC" else "") + "\n".join(lines))["items"]}
                break
            except Exception as e:
                print("retry:", e, file=sys.stderr, flush=True)
        with path.open("a") as f:
            for r in chunk:
                x = got.get(r["id"], {})
                fa = x.get("fa")
                ok = isinstance(fa, str) and PERSIAN.search(fa) and not re.search(r"[A-Za-z]", fa) and len(fa) < 120
                f.write(json.dumps({"id": r["id"], "fa": fa if ok else None, "conf": x.get("confidence", "low")}, ensure_ascii=False) + "\n")
        print(f"{method} {i}: {o + len(chunk)}/{len(todo)}", flush=True)


def norm(s):
    s = re.sub(r"[ً-ٰٟ‌\s]", "", s.replace("ي", "ی").replace("ك", "ک"))
    return s


def score(out):
    rows = {json.loads(l)["id"]: json.loads(l) for l in Path(out, "sample.jsonl").read_text().splitlines()}
    fa = json.loads((HERE / "data/en-fa-wiktionary.json").read_text())
    for m in "ABC":
        res = {}
        for p in Path(out).glob(f"{m}.*.jsonl"):
            for l in p.read_text().splitlines():
                x = json.loads(l)
                res[x["id"]] = x
        total = len(res)
        ok = sum(1 for x in res.values() if x["fa"])
        high = sum(1 for x in res.values() if x["fa"] and x["conf"] == "high")
        gt = hit = 0
        for id_, x in res.items():
            w, pos = id_.split(":")[:2]
            truth = {norm(t["fa"]) for t in fa.get(w, []) if t.get("pos") == pos}
            if truth and x["fa"]:
                gt += 1
                mine = {norm(v) for v in re.split(r"[،,]", x["fa"])}
                hit += bool(mine & truth)
        print(f"method {m}: {total} senses, valid {ok}, high-conf {high}, vs-wiktionary overlap {hit}/{gt}")


if __name__ == "__main__":
    a = sys.argv[1:]
    if a[0] == "sample":
        sample(a[1], int(a[2]) if len(a) > 2 else 500)
    elif a[0] == "run":
        run(a[1], a[2], a[3])
    else:
        score(a[1])
