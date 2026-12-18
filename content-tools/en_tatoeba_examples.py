#!/usr/bin/env python3
"""Fill missing English example sentences from Tatoeba (CC BY 2.0 FR). See ENGLISH_DICTIONARY.md.
Run: venv/bin/python content-tools/en_tatoeba_examples.py   (reads out/en/examples/work_examples.sqlite, a copy of en_work.sqlite)
Outputs in out/en/examples/: staged.tsv, still_missing.jsonl, tatoeba_credits.tsv, v2/, learner/v1/, report.txt"""
import bz2, csv, heapq, json, re, shutil, sqlite3, sys
from collections import defaultdict
from pathlib import Path

OUT = Path(__file__).parent / "out/en"
EX = OUT / "examples"
TOK = re.compile(r"[A-Za-z]+(?:'[A-Za-z]+)?")
BAD = set("fuck fucking shit bitch bitches ass asshole dick cock pussy cunt whore slut bastard damn sex sexy rape raped nude naked porn kill killed killing suicide murder murdered terrorist nazi hitler dead die died death gay".split())
MIN_W, MAX_W = 6, 14


def tokens(text):
    return [t.lower() for t in TOK.findall(text)]


def sentence_ok(text):
    """Length 6-14 words, plain sentence, no digits, no profanity, at most one mid-sentence capital besides I (names)."""
    ws = text.split()
    if not MIN_W <= len(ws) <= MAX_W or any(c.isdigit() for c in text) or text[-1] not in ".?!":
        return False
    if any(c in text for c in '"“”()[]/\\;:'):
        return False
    toks = tokens(text)
    if len(toks) < MIN_W or BAD & set(toks):
        return False
    caps = [w for w in ws[1:] if w[0].isupper() and w.strip(".,?!'") != "I" and not w.startswith("I'")]
    return len(caps) <= 1 and (not caps or len(ws) > 8)


def match_keys(text, form_map, wanted):
    """Whole-token, case-insensitive match: {(word,pos): (token, exact)} for wanted entries any token maps to.
    form_map: form -> [(lemma,pos)] (redirects); a headword always maps to itself. Mid-sentence capitalised tokens (names) skipped."""
    out = {}
    for i, orig in enumerate(TOK.findall(text)):
        if i and orig[0].isupper() and orig != "I":
            continue
        t = orig.lower()
        for key in [(t, p) for p in wanted.get(t, ())] + list(form_map.get(t, ())):
            if key in wanted["__keys__"] and (key not in out or (key[0] == t and not out[key][1])):
                out[key] = (t, key[0] == t)
    return out


def build_wanted(keys, primary=None):
    """keys: all entries to fill. primary: word -> pos allowed for exact-headword matches (the surface form
    alone cannot tell POS apart, so only the main POS gets it; inflected forms via redirects carry their own POS)."""
    w = defaultdict(list)
    for word, pos in keys:
        if primary is None or primary.get(word) == pos:
            w[word].append(pos)
    w = dict(w)
    w["__keys__"] = set(keys)
    return w


def main():
    from wordfreq import zipf_frequency
    db = sqlite3.connect(EX / "work_examples.sqlite")
    needs = defaultdict(list)  # (word,pos) -> [(sense, gloss)]
    for l in open(OUT / "needs_examples.jsonl"):
        d = json.loads(l)
        needs[(d["word"], d["pos"])].append((d["sense"], d["gloss"]))
    keys = {k for k in needs if " " not in k[0]}
    primary = {}
    for word, pos, n in db.execute("select e.word,e.pos,count(s.id) c from entry e join sense s on s.entry_id=e.id group by e.id order by c"):
        primary[word] = pos  # last (most senses) wins
    wanted = build_wanted(keys, primary)
    form_map = defaultdict(list)
    for form, lemma, pos in db.execute("select word,lemma,pos from redirect"):
        if (lemma, pos) in keys:
            form_map[form].append((lemma, pos))
    zc = {}
    def z(t):
        if t not in zc: zc[t] = zipf_frequency(t, "en")
        return zc[t]
    cand = defaultdict(list)  # key -> heap of (score, id)
    sents = {}
    n = 0
    with bz2.open(OUT / "src/tatoeba/eng_sentences_detailed.tsv.bz2", "rt", encoding="utf-8") as f:
        for row in csv.reader(f, delimiter="\t", quoting=csv.QUOTE_NONE):
            if len(row) < 4 or row[1] != "eng" or not sentence_ok(row[2]):
                continue
            n += 1
            sid, text, author = row[0], row[2], row[3]
            toks = tokens(text)
            score = sum(min(z(t), 6.5) for t in toks) / len(toks) - 0.4 * sum(1 for t in toks if z(t) < 2.5)
            for key, (tok, exact) in match_keys(text, form_map, wanted).items():
                s = score + (0.5 if exact else 0)
                h = cand[key]
                heapq.heappush(h, (s, sid))
                if len(h) > 6: heapq.heappop(h)
            sents[sid] = (text, author)
    # greedy assignment, frequent words first; each sentence used at most twice
    used = defaultdict(int)
    order = sorted(keys, key=lambda k: -z(k[0]))
    staged, missing = [], []
    for key in order:
        sense, gloss = needs[key][0]
        pick = next((sid for s, sid in sorted(cand.get(key, []), reverse=True) if used[sid] < 2), None)
        if pick:
            used[pick] += 1
            staged.append((key[0], key[1], sense, sents[pick][0], "tatoeba", pick, sents[pick][1]))
        else:
            missing.append({"word": key[0], "pos": key[1], "zipf": round(z(key[0]), 2),
                            "senses": [{"sense": s, "gloss": g} for s, g in needs[key]]})
    for k in needs:
        if k not in keys:
            missing.append({"word": k[0], "pos": k[1], "zipf": 0, "senses": [{"sense": s, "gloss": g} for s, g in needs[k]]})
    missing.sort(key=lambda m: -m["zipf"])
    with open(EX / "staged.tsv", "w", newline="") as f:
        w = csv.writer(f, delimiter="\t")
        w.writerow(["word", "pos", "sense", "text", "source", "tatoeba_id", "author"])
        w.writerows(staged)
    with open(EX / "still_missing.jsonl", "w") as f:
        for m in missing: f.write(json.dumps(m, ensure_ascii=False) + "\n")
    with open(EX / "tatoeba_credits.tsv", "w") as f:
        f.write("# Example sentences from Tatoeba.org, CC BY 2.0 FR (https://creativecommons.org/licenses/by/2.0/fr/); author = Tatoeba contributor\ntatoeba_id\tauthor\turl\n")
        for sid in sorted({r[5] for r in staged}, key=int):
            f.write(f"{sid}\t{sents[sid][1]}\thttps://tatoeba.org/sentences/show/{sid}\n")
    patch_shards(staged)
    report(db, staged, missing, n)


def patch_shards(staged):
    by = {(w, p, s): t for w, p, s, t, *_ in staged}
    staged_keys = {(w, p) for w, p, _ in by}
    for name, wire in (("v2", True), ("learner/v1", False)):
        src, dst = OUT / name, EX / name
        if dst.exists(): shutil.rmtree(dst)
        shutil.copytree(src, dst)
        for fp in dst.glob("*.json"):
            if fp.name == "index.json": continue
            d = json.loads(fp.read_text())
            if "entries" not in d: continue
            hit = False
            for e in d["entries"]:
                w, p, senses = (e[1], e[2], e[7]) if wire else (e["word"], e["pos"], e["senses"])
                for i, s in enumerate(senses):
                    t = by.get((w, p, i))
                    if not t: continue
                    hit = True
                    if wire: s[4].append([t, "", ""])
                    elif not s.get("ex"): s["ex"] = t
                # learner shards cap senses, so a staged sense index can be missing: use the first sense without ex
                if not wire:
                    for i in sorted(k[2] for k in by if k[:2] == (w, p) and k[2] >= len(senses)) if (w, p) in staged_keys else ():
                        free = next((s for s in senses if not s.get("ex")), None)
                        if free is not None: free["ex"] = by[(w, p, i)]; hit = True
                        break
            if hit: fp.write_text(json.dumps(d, ensure_ascii=False, separators=(",", ":")))
        ix = json.loads((dst / "index.json").read_text())
        ix["credits"] = "Some example sentences: Tatoeba.org, CC BY 2.0 FR; see tatoeba_credits.tsv"
        (dst / "index.json").write_text(json.dumps(ix, ensure_ascii=False, separators=(",", ":")))
        shutil.copy(EX / "tatoeba_credits.tsv", dst / "tatoeba_credits.tsv")


def shard_coverage(root, wire):
    """Coverage read back from written shards: (entries, entries_with_ex, senses, senses_with_ex, {(word,pos,sense)})."""
    n = a = sn = sa = 0
    have = set()
    for fp in Path(root).glob("*.json"):
        if fp.name == "index.json": continue
        for e in json.loads(fp.read_text()).get("entries", []):
            w, p, ss = (e[1], e[2], e[7]) if wire else (e["word"], e["pos"], e["senses"])
            has = [bool(x[4]) if wire else bool(x.get("ex")) for x in ss]
            n += 1; a += any(has); sn += len(ss); sa += sum(has)
            have |= {(w, p, i) for i, h in enumerate(has) if h}
    return n, a, sn, sa, have


def report(db, staged, missing, n):
    src = db.execute("select source,count(*) from example group by 1").fetchall()
    exprs = {"phrasal verb", "phrase", "idiom", "proverb"}
    lines = [f"tatoeba usable sentences: {n}", f"staged examples: {len(staged)} (one per entry, authors {len({r[6] for r in staged})}); still missing entries: {len(missing)}",
             "existing by source: " + ", ".join(f"{a}={b}" for a, b in src) + f", tatoeba(new)={len(staged)}"]
    for name, wire in (("v2", True), ("learner/v1", False)):
        b = shard_coverage(OUT / name, wire); c = shard_coverage(EX / name, wire)
        ent = {(w, p) for w, p, _ in c[4]}
        lost = [r[:3] for r in staged if ((r[0], r[1], r[2]) not in c[4] if wire else (r[0], r[1]) not in ent)]
        lines.append(f"{name} (read from shards): entries {b[1]}/{b[0]} ({100*b[1]/b[0]:.1f}%) -> {c[1]}/{c[0]} ({100*c[1]/c[0]:.1f}%); "
                     f"senses {b[3]}/{b[2]} ({100*b[3]/b[2]:.1f}%) -> {c[3]}/{c[2]} ({100*c[3]/c[2]:.1f}%); staged rows not in shard: {len(lost)} {lost[:10]}")
    (EX / "report.txt").write_text("\n".join(lines) + "\n")
    print("\n".join(lines))


if __name__ == "__main__":
    main()
