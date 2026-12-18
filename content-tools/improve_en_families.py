#!/usr/bin/env python3
"""Rebuild English word families from direct, trustworthy links only (no model calls).

Reads a COPY of the work database (out/en/family/work_family.sqlite, made with `sqlite3 .backup`), the kaikki dump,
OEWN and the built packs; writes only under out/en/family/:
  family_stage.sqlite  table family_stage(word,pos,family json,sources json) + table negative(positive,negative)
  v2/, learner/v1/     copies of the pack shards with the entry family patched
  report.txt

    python3 content-tools/improve_en_families.py            # kaikki related cache is built on first run (about 10 min)

Links (each target is a lemma headword of the pack; links are symmetric; at most CAP per entry):
  affix            both words are headwords and one is the other plus an English affix (POS fits)
  kaikki-derived   Wiktionary derived term, kept only with a stem relation or as a compound (headword + part)
  kaikki-related   Wiktionary related term, kept only if the two words share a stem by the affix rules
  oewn             Open English WordNet derivation pointer
Pairs formed with a negating prefix on adjectives/adverbs (happy/unhappy) go to table `negative`; the pack has no
slot for them, so they stay in the family list too (the app pairs them by prefix, like FamilyPairRow in French).
"""
import argparse
import gzip
import json
import re
import shutil
import sqlite3
import subprocess
from collections import defaultdict
from pathlib import Path

HERE = Path(__file__).resolve().parent
OUT = HERE / "out/en"
FAM = OUT / "family"
KAIKKI = HERE / "out/kaikki-en.jsonl.gz"
OEWN = OUT / "src/oewn.xml.gz"
CAP = 12
WORD_RE = re.compile(rb'"word": "((?:[^"\\]|\\.)*)", "lang": "English", "lang_code": "en"')
KPOS = {"noun": "noun", "verb": "verb", "adj": "adjective", "adv": "adverb"}

N, V, A, R = "noun", "verb", "adjective", "adverb"
# suffix -> (POS of the longer word, POS of the base, spelling repairs of the stripped stem)
SUFFIX = {
    "ly": ({R}, {A}, ("", "i>y", "le")), "ness": ({N}, {A}, ("i>y",)), "ment": ({N}, {V}, ("",)),
    "ful": ({A}, {N, V}, ("i>y",)), "less": ({A}, {N}, ("i>y",)), "able": ({A}, {V}, ("", "e", "dd", "i>y")),
    "ible": ({A}, {V}, ("", "e", "dd")), "er": ({N}, {V}, ("", "e", "dd", "i>y")), "or": ({N}, {V}, ("", "e")),
    "ion": ({N}, {V}, ("", "e")), "ation": ({N}, {V}, ("", "e", "y")), "ication": ({N}, {V}, ("y",)),
    "ity": ({N}, {A}, ("", "e")), "ive": ({A}, {V, N}, ("", "e")), "al": ({A}, {N}, ("", "e")),
    "ize": ({V}, {N, A}, ("", "dd")), "ise": ({V}, {N, A}, ("", "dd")), "ish": ({A}, {N, A}, ("", "dd")),
    "y": ({A}, {N, V}, ("", "e", "dd")), "ing": ({N}, {V}, ("", "e", "dd")),
}
PREFIX = ["un", "re", "dis", "in", "im", "il", "ir", "non", "mis", "over", "under"]
NEG_PREFIX = {"un", "dis", "in", "im", "il", "ir", "non"}
MIN_BASE = 3


def repairs(stem, fixes):
    for f in fixes:
        if f == "":
            yield stem
        elif f == "e":
            yield stem + "e"
        elif f == "y":
            yield stem + "y"
        elif f == "le":
            yield stem + "le"
        elif f == "i>y" and stem.endswith("i"):
            yield stem[:-1] + "y"
        elif f == "dd" and len(stem) > 2 and stem[-1] == stem[-2]:
            yield stem[:-1]


def base_candidates(word):
    """Yield (base, affix, kind, pos_of_word, pos_of_base) for every way `word` could be affix+base."""
    for s, (wpos, bpos, fixes) in SUFFIX.items():
        if word.endswith(s) and len(word) - len(s) >= 2:
            seen = set()
            for b in repairs(word[:-len(s)], fixes):
                if b not in seen and (len(b) >= MIN_BASE or (s == "ing" and len(b) == 2)):
                    seen.add(b)
                    yield b, s, "suffix", wpos, bpos
    for p in PREFIX:
        if word.startswith(p) and len(word) - len(p) >= MIN_BASE:
            yield word[len(p):], p, "prefix", None, None


def affix_bases(word, heads):
    """Direct bases of `word` in `heads` {word: {"pos": set, "zipf": float}} -> list of (base, affix, kind)."""
    hw = heads[word]
    out = []
    for b, aff, kind, wpos, bpos in base_candidates(word):
        hb = heads.get(b)
        if not hb or b == word:
            continue
        if kind == "suffix":
            if not (hw["pos"] & wpos and hb["pos"] & bpos):
                continue
        else:
            pos = hw["pos"] & hb["pos"] & {N, V, A, R}
            if not pos or (aff == "re" and V not in pos):
                continue
            if aff in ("in", "im", "il", "ir") and not (pos & {A, R}):
                continue
            if aff in ("un", "non", "dis") and not (pos & {A, R, V}):
                continue
        if hb["zipf"] < hw["zipf"] - 2.2:  # derived words are rarely much more frequent than the base: blocks number/numb, reply/ply
            continue
        out.append((b, aff, kind))
    return out


def stem_closure(word, heads, memo, depth=3):
    """Words reachable from `word` by repeatedly stripping affixes, including `word`."""
    if word in memo:
        return memo[word]
    res = {word}
    if depth:
        for b, _, _ in affix_bases(word, heads):
            res |= stem_closure(b, heads, memo, depth - 1)
    memo[word] = res
    return res


def stem_related(a, b, heads, memo):
    sa, sb = stem_closure(a, heads, memo), stem_closure(b, heads, memo)
    if a in sb or b in sa:
        return True
    return any(len(x) >= MIN_BASE for x in sa & sb)


def build_links(heads, derived, related, oewn_der, cap=CAP):
    """heads {w: {pos:set, zipf}}; derived/related {w: [targets]}; oewn_der {w: set}. -> (family {w: [w]}, sources {(a,b): set}, negative {(pos,neg)})."""
    edges = defaultdict(set)
    memo = {}

    def add(a, b, src):
        if a != b and a in heads and b in heads:
            edges[(a, b) if a < b else (b, a)].add(src)
    negative = set()
    for w in sorted(heads):
        for b, aff, kind in affix_bases(w, heads):
            add(w, b, "affix")
            if kind == "prefix" and aff in NEG_PREFIX and heads[w]["pos"] & heads[b]["pos"] & {A, R}:
                negative.add((b, w))
    for w in sorted(derived):
        for t in derived[w]:
            # kaikki "derived" lists contain unrelated words (go -> set, ready, togo): need a stem relation or a compound
            compound = len(w) >= 4 and (t.startswith(w) or t.endswith(w)) and len(t) > len(w) + 1
            if w in heads and t in heads and (compound or stem_related(w, t, heads, memo)):
                add(w, t, "kaikki-derived")
    for w in sorted(related):
        for t in related[w]:
            if t in heads and w in heads and stem_related(w, t, heads, memo):
                add(w, t, "kaikki-related")
    for w in sorted(oewn_der):
        for t in sorted(oewn_der[w]):
            add(w, t, "oewn")

    def strong(e):
        s = edges[e]
        return len(s) > 1 or "affix" in s or "kaikki-related" in s or "oewn" in s

    nbrs = defaultdict(list)
    for e in edges:
        nbrs[e[0]].append(e[1])
        nbrs[e[1]].append(e[0])
    keep = {}
    for w, ns in nbrs.items():
        ranked = sorted(ns, key=lambda t: (not strong((w, t) if w < t else (t, w)), -heads[t]["zipf"], t))
        keep[w] = set(ranked[:cap])
    family = defaultdict(list)
    kept = {}
    for (a, b), srcs in edges.items():
        if b in keep[a] and a in keep[b]:
            kept[(a, b)] = srcs
            family[a].append(b)
            family[b].append(a)
    family = {w: sorted(ts, key=lambda t: (-heads[t]["zipf"], t)) for w, ts in family.items()}
    return family, kept, {(p, n) for p, n in negative if ((p, n) if p < n else (n, p)) in kept}


# ------------------------------------------------------------------ inputs
def load_heads(db):
    heads = {}
    for w, pos, fq in db.execute("SELECT word,pos,frequency FROM entry WHERE word NOT LIKE '% %' AND pos NOT IN ('phrase','phrasal verb')"):
        h = heads.setdefault(w, {"pos": set(), "zipf": 0.0})
        h["pos"].add(pos)
        h["zipf"] = max(h["zipf"], fq)
    return heads


def kaikki_relations(heads, cache):
    """word -> derived targets, word -> related targets; streamed once from the dump, cached."""
    if not cache.exists():
        proc = subprocess.Popen(["gzip", "-dc", str(KAIKKI)], stdout=subprocess.PIPE)
        with open(cache, "w", encoding="utf-8") as out:
            for line in proc.stdout:
                if b'"derived"' not in line and b'"related"' not in line:
                    continue
                m = WORD_RE.search(line)
                if not m or m.group(1).decode() not in heads:
                    continue
                d = json.loads(line)
                if d.get("pos") not in KPOS:
                    continue
                out.write(json.dumps({"w": d["word"], "p": d["pos"], "d": [x["word"] for x in d.get("derived", []) if x.get("word")],
                                      "r": [x["word"] for x in d.get("related", []) if x.get("word")]}, ensure_ascii=False) + "\n")
    der, rel = defaultdict(set), defaultdict(set)
    for line in open(cache, encoding="utf-8"):
        d = json.loads(line)
        der[d["w"]].update(t for t in d["d"] if t in heads)
        rel[d["w"]].update(t for t in d["r"] if t in heads)
    return der, rel


def oewn_derivations(heads):
    import sys
    sys.path.insert(0, str(HERE))
    from build_en_dictionary import load_oewn
    return {w: {t for t in ts if t in heads} for w, ts in load_oewn(OEWN)["der"].items() if w in heads}


# ------------------------------------------------------------------ outputs
def write_stage(path, heads, family, kept, negative, db):
    path.unlink(missing_ok=True)
    out = sqlite3.connect(path)
    out.execute("CREATE TABLE family_stage(word TEXT NOT NULL, pos TEXT NOT NULL, family TEXT NOT NULL, sources TEXT NOT NULL, PRIMARY KEY(word,pos))")
    out.execute("CREATE TABLE negative(positive TEXT NOT NULL, negative TEXT NOT NULL, PRIMARY KEY(positive,negative))")
    rows = []
    for w, pos in db.execute("SELECT word,pos FROM entry WHERE word NOT LIKE '% %' AND pos NOT IN ('phrase','phrasal verb') ORDER BY word,pos"):
        fam = family.get(w, [])
        src = {t: sorted(kept[(w, t) if w < t else (t, w)]) for t in fam}
        rows.append((w, pos, json.dumps(fam, ensure_ascii=False, separators=(",", ":")),
                     json.dumps(src, ensure_ascii=False, separators=(",", ":"), sort_keys=True)))
    out.executemany("INSERT INTO family_stage VALUES(?,?,?,?)", rows)
    out.executemany("INSERT INTO negative VALUES(?,?)", sorted(negative))
    out.commit()
    out.close()


def patch_packs(family, outdir):
    """Copy v2 and learner/v1 shards with the family field replaced for lemma entries (word-level list)."""
    for sub, patch in (("v2", lambda e: e.__setitem__(11, family.get(e[1], []))),
                       ("learner/v1", lambda e: e.update({"family": family.get(e["word"], [])[:4]}) if family.get(e["word"]) else e.pop("family", None))):
        src, dst = OUT / sub, outdir / sub
        if dst.exists():
            shutil.rmtree(dst)
        dst.mkdir(parents=True)
        for f in sorted(src.glob("*.json")):
            if f.name == "index.json":
                shutil.copy(f, dst / f.name)
                continue
            d = json.loads(f.read_text(encoding="utf-8"))
            for e in d.get("entries", []):
                word, pos = (e[1], e[2]) if isinstance(e, list) else (e["word"], e["pos"])
                if " " not in word and pos not in ("phrase", "phrasal verb"):
                    patch(e)
            (dst / f.name).write_text(json.dumps(d, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")


def pct_stats(rows, key):
    n = len(rows)
    has = sum(1 for r in rows if key(r))
    return 100 * has / n, sum(len(key(r)) for r in rows) / n


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--db", default=str(FAM / "work_family.sqlite"))
    ap.add_argument("--out", default=str(FAM))
    ap.add_argument("--no-packs", action="store_true")
    a = ap.parse_args()
    outdir = Path(a.out)
    outdir.mkdir(parents=True, exist_ok=True)
    db = sqlite3.connect(f"file:{a.db}?mode=ro", uri=True)
    heads = load_heads(db)
    der, rel = kaikki_relations(heads, outdir / "kaikki_rel.jsonl")
    family, kept, negative = build_links(heads, der, rel, oewn_derivations(heads))
    write_stage(outdir / "family_stage.sqlite", heads, family, kept, negative, db)
    if not a.no_packs:
        patch_packs(family, outdir)
    before = {w: json.loads(f) for w, f in db.execute("SELECT word,family FROM entry WHERE word NOT LIKE '% %' AND pos NOT IN ('phrase','phrasal verb')")}
    lemmas = list(before)
    srcn = defaultdict(int)
    for s in kept.values():
        for x in s:
            srcn[x] += 1
    lines = [f"lemma words {len(lemmas)}",
             "before: %.1f%% with links, %.2f links/word" % pct_stats(lemmas, lambda w: before[w]),
             "after:  %.1f%% with links, %.2f links/word" % pct_stats(lemmas, lambda w: family.get(w, [])),
             f"edges {len(kept)} by source {dict(sorted(srcn.items()))}; negative pairs {len(negative)}"]
    for w in ("go", "make", "happy", "create", "nation", "run", "good", "strong"):
        lines.append(f"{w}: before {before.get(w)} -> after {[(t, sorted(kept[(w, t) if w < t else (t, w)])) for t in family.get(w, [])]}")
    (outdir / "report.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print("\n".join(lines))


if __name__ == "__main__":
    main()
