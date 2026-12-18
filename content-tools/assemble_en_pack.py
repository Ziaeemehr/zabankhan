#!/usr/bin/env python3
"""Assemble the final English pack from the branch packs (no re-derivation, only copies fields by (word,pos)).

Base: out/en/{v2,learner/v1}. Overlays, per entry, matched by (word,pos) and checked per sense position:
  fa        out/en/en_work.sqlite sense_fa rows with status 'passed' (v2 sense slot 1; learner has no Persian slot -> skipped)
  family    out/en/family/{v2,learner/v1}   (v2 entry slot 11, learner key 'family')
  examples  out/en/examples_final/ if it has every shard, else out/en/examples/  (v2 sense slot 4, learner sense 'ex')
Output: out/en/final/{v2,learner/v1} (replaced on every run); nothing else is written.
Mismatches (missing entry, sense count or gloss differs, fa sense out of range) are counted and skipped, never fatal.

    python3 content-tools/assemble_en_pack.py [--out DIR]
"""
import argparse, json, shutil, sqlite3, sys
from collections import Counter
from pathlib import Path

from build_en_dictionary import shard_key

HERE = Path(__file__).resolve().parent
EN = HERE / "out/en"
CREDITS = "Some example sentences: Tatoeba.org, CC BY 2.0 FR; see tatoeba_credits.tsv. Persian meanings and some example sentences: machine-assisted (Luna), unreviewed in part"
KINDS = (("v2", True), ("learner/v1", False))


def load_fa(db_path):
    """{(word,pos): {sense_idx: (gloss, fa)}} for passed rows with non-empty fa."""
    fa = {}
    if not Path(db_path).exists():
        return fa
    db = sqlite3.connect(f"file:{db_path}?mode=ro", uri=True)
    for w, p, i, g, f in db.execute("SELECT word,pos,sense,gloss,fa FROM sense_fa WHERE status='passed'"):
        if f and f.strip():
            fa.setdefault((w, p), {})[int(i)] = (g or "", f.strip())
    return fa


def _key(e, wire):
    return (e[1], e[2]) if wire else (e["word"], e["pos"])


def _senses(e, wire):
    return e[7] if wire else e["senses"]


def _gloss(s, wire):
    return s[0] if wire else s.get("d", "")


def norm(t):
    return " ".join(str(t).casefold().replace("’", "'").split()).rstrip(".")


def same_senses(a, b, wire):
    """Sense lists align when counts match and (v2 only; learner d is shortened) glosses are equal."""
    if len(a) != len(b):
        return False
    return not wire or all(norm(_gloss(x, True)) == norm(_gloss(y, True)) for x, y in zip(a, b))


def merge_entry(e, wire, fa, fam, ex, stats):
    """Mutate base entry e. fa: {sense_idx:(gloss,fa)} or None; fam/ex: same-key entry from the other branch or None."""
    senses = _senses(e, wire)
    if wire:
        for s in senses:
            s[1] = ""
        for i, (g, f) in (fa or {}).items():
            if not 0 <= i < len(senses):
                stats["fa_bad_index"] += 1
            elif g and norm(g) != norm(_gloss(senses[i], True)):
                stats["fa_gloss_mismatch"] += 1
            else:
                senses[i][1] = f
                stats["fa_senses"] += 1
    if fam is not None:
        if wire:
            e[11] = fam[11]
        elif "family" in fam:
            e["family"] = fam["family"]
        else:
            e.pop("family", None)
    else:
        stats["family_missing"] += 1
    if ex is not None:
        osen = _senses(ex, wire)
        if same_senses(senses, osen, wire):
            for s, o in zip(senses, osen):
                if wire:
                    s[4] = o[4]
                elif o.get("ex"):
                    s["ex"] = o["ex"]
                else:
                    s.pop("ex", None)
        else:
            stats["examples_sense_mismatch"] += 1
    else:
        stats["examples_missing"] += 1
    if wire:
        stats["with_family"] += bool(e[11])
        stats["with_example"] += any(s[4] for s in senses)
        stats["senses"] += len(senses)
    else:
        stats["with_family"] += bool(e.get("family"))
        stats["with_example"] += any(s.get("ex") for s in senses)
        stats["senses"] += len(senses)


def read(p):
    return json.loads(Path(p).read_text("utf-8"))


def write_shard(out, key, shard, wire, index, width=None):
    """Write a shard; learner shards grown past the cap by overlays are split one key char deeper (index['split'])."""
    raw = json.dumps(shard, ensure_ascii=False, separators=(",", ":"))
    width = width or len(key)
    if len(raw.encode()) <= 999_999 or wire:
        (out / f"{key}.json").write_text(raw, "utf-8")
        return
    parts = {}
    for e in shard.get("entries", []):
        parts.setdefault(shard_key(e["word"], width + 1), {"entries": [], "redirects": {}})["entries"].append(e)
    for f, v in shard.get("redirects", {}).items():
        parts.setdefault(shard_key(f, width + 1), {"entries": [], "redirects": {}})["redirects"][f] = v
    index.setdefault("split", {})[key] = sorted(parts)
    for k, v in parts.items():
        write_shard(out, k, v, wire, index, width + 1)


def assemble(kind, wire, base, fam_dir, ex_dir, fa, out, credits_src=None):
    stats = Counter()
    if out.exists():
        shutil.rmtree(out)
    out.mkdir(parents=True)
    index = read(base / "index.json")
    for fp in sorted(base.glob("*.json")):
        if fp.name == "index.json":
            continue
        shard = read(fp)
        def side(d):
            p = d / fp.name
            if not p.exists():
                return {}
            m = {}
            for e in read(p).get("entries", []):
                m.setdefault(_key(e, wire), e)
            return m
        fam, ex = side(fam_dir), side(ex_dir)
        for e in shard.get("entries", []):
            k = _key(e, wire)
            stats["entries"] += 1
            merge_entry(e, wire, fa.get(k) if wire else None, fam.get(k), ex.get(k), stats)
        write_shard(out, fp.stem, shard, wire, index)
    index["entries"] = stats["entries"]
    if wire:
        index["persian"] = stats["fa_senses"]
    index["shards"] = sorted(p.stem for p in out.glob("*.json") if p.name != "index.json" and not p.stem.startswith("reverse-"))
    index["sources"] = base_sources(index.get("sources", index.get("license", "")))
    index["credits"] = CREDITS
    (out / "index.json").write_text(json.dumps(index, ensure_ascii=False, separators=(",", ":")), "utf-8")
    if credits_src and credits_src.exists():
        shutil.copy(credits_src, out / "tatoeba_credits.tsv")
    stats["bytes"] = sum(p.stat().st_size for p in out.iterdir())
    return stats


def base_sources(s):
    return s if "Tatoeba" in s else (s + "; Tatoeba.org (CC BY 2.0 FR)").lstrip("; ")


def complete(d, base):
    return d.exists() and {p.name for p in base.glob("*.json")} <= {p.name for p in d.glob("*.json")}


def main(argv=None):
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", type=Path, default=EN / "final")
    a = ap.parse_args(argv)
    fa = load_fa(EN / "en_work.sqlite")
    for kind, wire in KINDS:
        base = EN / kind
        ex_dir = EN / "examples_final" / kind
        if not complete(ex_dir, base):
            print(f"[{kind}] examples_final incomplete/missing, using examples/")
            ex_dir = EN / "examples" / kind
        else:
            print(f"[{kind}] using examples_final")
        st = assemble(kind, wire, base, EN / "family" / kind, ex_dir, fa, a.out / kind, EN / "examples/tatoeba_credits.tsv")
        n = st["entries"]
        print(f"[{kind}] entries {n} senses {st['senses']} fa-senses {st['fa_senses']} ({100*st['fa_senses']/max(st['senses'],1):.1f}%)"
              f" family {st['with_family']} example {st['with_example']} size {st['bytes']/1e6:.1f} MB")
        print(f"[{kind}] skipped: {dict((k, v) for k, v in st.items() if k.endswith(('mismatch', 'missing', 'bad_index')))}")
        if not wire:
            print(f"[{kind}] learner format has no Persian slot: fa skipped")


if __name__ == "__main__":
    sys.exit(main())
