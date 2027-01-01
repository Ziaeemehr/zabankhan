#!/usr/bin/env python3
"""Assemble the English offline dictionary packs (en/v2 and en/learner/v1), deterministically.

Run with the venv that has wordfreq:
    /private/tmp/claude-501/s/294583084924/scratchpad/venv/bin/python content-tools/build_en_dictionary.py --limit 500
Stages: extract (kaikki -> slim cache), assemble (in memory), export (shards + sqlite + reports).
Output: content-tools/out/en/{v2,learner/v1,en_work.sqlite,needs_examples.jsonl,report.txt}. See ENGLISH_DICTIONARY.md.
"""
import argparse
import gzip
import json
import re
import sqlite3
import subprocess
import sys
import time
import unicodedata
import xml.etree.ElementTree as ET
from collections import defaultdict
from pathlib import Path

HERE = Path(__file__).resolve().parent
OUT = HERE / "out/en"
SRC = OUT / "src"
KAIKKI = HERE / "out/kaikki-en.jsonl.gz"
SLIM = SRC / "kaikki-slim.jsonl"
CMU = SRC / "cmudict.dict"
OEWN = SRC / "oewn.xml.gz"
WIKT_FA = HERE / "data/en-fa-wiktionary.json"
SHIRIN = Path("/private/tmp/claude-501/s/294583084924/scratchpad/shirin/dictionary.jsonl")
MAX_SHARD = 950_000  # the packs refuse 1 MB; improve_pack.py adds text after the split
VERSION_SRC = ("English Wiktionary via kaikki.org (CC BY-SA 4.0); Open English WordNet 2024 (CC BY 4.0); "
               "CMU Pronouncing Dictionary; wordfreq")

POS = {"noun": "noun", "verb": "verb", "adj": "adjective", "adv": "adverb", "pron": "pronoun", "prep": "preposition",
       "conj": "conjunction", "intj": "interjection", "det": "article", "num": "numeral", "phrase": "phrase",
       "prep_phrase": "phrase", "proverb": "phrase", "particle": "particle", "contraction": "contraction"}
WN_POS = {"n": "noun", "v": "verb", "a": "adjective", "s": "adjective", "r": "adverb"}
PARTICLES = set("up down out off on in over away back through around along about by for with into apart ahead aside".split())
BAD_SENSE_TAGS = {"obsolete", "archaic", "historical", "dialectal", "nonstandard", "misspelling", "proscribed", "error-lua-exec"}
TAG_MAP = {"informal": "informal", "colloquial": "informal", "formal": "formal", "slang": "slang", "figuratively": "figurative",
           "figurative": "figurative", "dated": "dated", "rare": "rare", "vulgar": "vulgar", "derogatory": "derogatory",
           "offensive": "derogatory", "transitive": "transitive", "intransitive": "intransitive", "uncountable": "uncountable",
           "countable": "countable", "plural-only": "plural-only", "UK": "British", "British": "British", "US": "American",
           "American": "American", "idiomatic": "idiomatic"}
BAD_FORM_TAGS = {"obsolete", "archaic", "dialectal", "nonstandard", "rare", "alternative", "misspelling", "table-tags",
                 "inflection-template", "class", "error-unrecognized-form", "error-unknown-tag", "pronunciation-spelling"}
US_TAGS = {"US", "General-American", "GenAm", "GA", "California", "Midwestern-US"}
UK_TAGS = {"UK", "Received-Pronunciation", "RP", "British", "Southern-England"}

ARPA = {"AA": "ɑ", "AE": "æ", "AH": "ʌ", "AO": "ɔ", "AW": "aʊ", "AY": "aɪ", "EH": "ɛ", "ER": "ɝ", "EY": "eɪ", "IH": "ɪ",
        "IY": "i", "OW": "oʊ", "UH": "ʊ", "UW": "u", "B": "b", "CH": "tʃ", "D": "d", "DH": "ð", "F": "f", "G": "ɡ",
        "HH": "h", "JH": "dʒ", "K": "k", "L": "l", "M": "m", "N": "n", "NG": "ŋ", "P": "p", "R": "ɹ", "S": "s",
        "SH": "ʃ", "T": "t", "TH": "θ", "V": "v", "W": "w", "Y": "j", "Z": "z", "ZH": "ʒ"}


def dumps(v):
    return json.dumps(v, ensure_ascii=False, separators=(",", ":"))


def normalize(word):
    word = unicodedata.normalize("NFD", " ".join(word.replace("’", "'").split()).lower())
    return "".join(c for c in word if unicodedata.category(c) != "Mn")


def shard_key(word, width=2):
    n = normalize(word)
    token = n.split()[0] if n else ""
    return "".join(c if "a" <= c <= "z" else "_" for c in token[:width]).ljust(width, "_")


# ---------------------------------------------------------------- extraction
WORD_RE = re.compile(rb'"word": "((?:[^"\\]|\\.)*)", "lang": "English", "lang_code": "en"')


def slim(d):
    """Project one kaikki line to the fields the build needs."""
    senses = []
    for s in d.get("senses", []):
        if not s.get("glosses"):
            continue
        ex = [e["text"] for e in s.get("examples", []) if e.get("text") and e.get("type") != "quotation"][:5]
        senses.append({"g": s["glosses"][-1], "tags": [t for t in s.get("tags", []) + s.get("raw_tags", [])],
                       "ex": ex, "fo": [x["word"] for x in s.get("form_of", []) if x.get("word")],
                       "alt": [x["word"] for x in s.get("alt_of", []) if x.get("word")],
                       "syn": [x["word"] for x in s.get("synonyms", []) if x.get("word")],
                       "ant": [x["word"] for x in s.get("antonyms", []) if x.get("word")]})
    pairs = lambda k: [[x["word"], x.get("sense", "")] for x in d.get(k, []) if x.get("word")]
    return {"w": d["word"], "p": d.get("pos", ""), "s": senses,
            "f": [[f["form"], f.get("tags", [])] for f in d.get("forms", []) if f.get("form")],
            "i": [[m.group(0), x.get("tags", [])] for x in d.get("sounds", []) if x.get("ipa")
              for m in [re.match(r"/[^/]+/", x["ipa"])] if m][:14],
            "d": pairs("derived") + pairs("related"), "sy": pairs("synonyms"), "an": pairs("antonyms"),
            "fa": [[t["word"], t.get("sense", "")] for t in d.get("translations", []) if t.get("code") == "fa-ira" and t.get("word")]}


def extract(wanted, multi_first):
    """Stream the 3.4 GB dump once; keep wanted single words and multiword entries starting with a frequent word."""
    SRC.mkdir(parents=True, exist_ok=True)
    proc = subprocess.Popen(["gzip", "-dc", str(KAIKKI)], stdout=subprocess.PIPE)
    n = kept = 0
    with open(SLIM, "w", encoding="utf-8") as out:
        for line in proc.stdout:
            n += 1
            m = WORD_RE.search(line)
            if not m:
                continue
            w = m.group(1).decode("utf-8")
            if " " in w:
                if w != w.lower() or w.count(" ") > 3 or not w.split() or w.split()[0] not in multi_first:
                    continue
            elif w not in wanted:
                continue
            d = json.loads(line)
            if d.get("pos") in POS:
                out.write(dumps(slim(d)) + "\n")
                kept += 1
    print(f"extract: {n} lines read, {kept} kept", flush=True)


# ------------------------------------------------------------------ sources
def cmu_to_ipa(phones):
    """ARPAbet to IPA. shortcut: stress goes before one onset consonant (two for s+C or C+l/r/w/y)."""
    out = []
    for i, p in enumerate(phones):
        base, stress = (p[:-1], p[-1]) if p[-1].isdigit() else (p, "")
        ipa = ARPA.get(base, "")
        if base == "AH" and stress == "0":
            ipa = "ə"
        if base == "ER" and stress == "0":
            ipa = "ɚ"
        out.append((ipa, stress, stress != ""))
    res = [x[0] for x in out]
    marks = {}
    for i, (_, st, vowel) in enumerate(out):
        if vowel and st in "12":
            j = i
            while j > 0 and not out[j - 1][2]:
                j -= 1
            onset = i - j
            if onset >= 2:
                a, b = phones[i - 2], phones[i - 1]
                onset = 2 if (a == "S" or b in ("L", "R", "W", "Y")) else 1
            marks[i - onset] = "ˈ" if st == "1" else "ˌ"
    return "/" + "".join(marks.get(i, "") + s for i, s in enumerate(res)) + "/"


def load_cmu(path=CMU):
    d = {}
    if not Path(path).exists():
        return d
    for line in open(path, encoding="utf-8", errors="ignore"):
        parts = line.split()
        if len(parts) > 1 and "(" not in parts[0]:
            d.setdefault(parts[0], parts[1:])
    return d


def load_oewn(path=OEWN):
    """Per (lemma,pos): ordered synsets -> synonyms, examples, antonyms; plus derivation lemmas."""
    wn = {"syn": defaultdict(list), "ex": defaultdict(list), "ant": defaultdict(list), "der": defaultdict(set)}
    if not Path(path).exists():
        return wn
    sense = {}      # sense id -> (lemma, pos, synset)
    entries = []    # (lemma, pos, [sense ids])
    members = defaultdict(list)
    synset_ex = {}
    rels = []
    for _, el in ET.iterparse(gzip.open(path), events=("end",)):
        tag = el.tag.split("}")[-1]
        if tag == "LexicalEntry":
            lemma = el.find("Lemma")
            pos = WN_POS.get(lemma.get("partOfSpeech"), "")
            ids = []
            for s in el.findall("Sense"):
                sense[s.get("id")] = (lemma.get("writtenForm"), pos, s.get("synset"))
                members[s.get("synset")].append(lemma.get("writtenForm"))
                ids.append(s.get("id"))
                for r in s.findall("SenseRelation"):
                    rels.append((s.get("id"), r.get("relType"), r.get("target")))
            entries.append((lemma.get("writtenForm"), pos, ids))
            el.clear()
        elif tag == "Synset":
            synset_ex[el.get("id")] = [(e.text or "").strip() for e in el.findall("Example") if e.text]
            el.clear()
    for lemma, pos, ids in entries:
        key = (lemma.lower(), pos)
        for sid in ids:
            ss = sense[sid][2]
            wn["syn"][key].append([m for m in members[ss] if m.lower() != lemma.lower()])
            wn["ex"][key].append(synset_ex.get(ss, []))
            wn["ant"][key].append([])
    for sid, rel, target in rels:
        if target not in sense:
            continue
        lemma, pos, _ = sense[sid]
        tl = sense[target][0]
        key = (lemma.lower(), pos)
        if rel == "derivation":
            wn["der"][lemma.lower()].add(tl.lower())
    # antonym index: position of the sense within its entry
    pos_in_entry = {sid: (e_lemma.lower(), e_pos, i) for e_lemma, e_pos, ids in entries for i, sid in enumerate(ids)}
    for sid, rel, target in rels:
        if rel == "antonym" and target in sense and sid in pos_in_entry:
            lk, pk, i = pos_in_entry[sid]
            wn["ant"][(lk, pk)][i].append(sense[target][0])
    return wn


def load_fa_wikt(path=WIKT_FA):
    return json.load(open(path, encoding="utf-8")) if Path(path).exists() else {}


def load_shirin(words, path=SHIRIN):
    out = defaultdict(list)
    if not Path(path).exists():
        return out
    for line in open(path, encoding="utf-8"):
        d = json.loads(line)
        w = d["english"].lower()
        if w in words and d.get("persian"):
            out[w].append((d.get("sense_order") or 0, d["persian"]))
    return {w: [fa for _, fa in sorted(v)] for w, v in out.items()}


HARAKAT = re.compile("[ً-ٰٟ]")


def clean_fa(s):
    return HARAKAT.sub("", s).strip()


# ----------------------------------------------------------------- assembly
def band(zipf):
    return 5 if zipf >= 5.5 else 4 if zipf >= 4.8 else 3 if zipf >= 4.2 else 2 if zipf >= 3.5 else 1 if zipf > 0 else 0


def simple_def(gloss, words=18):
    g = re.sub(r"\s+", " ", gloss).strip()
    g = g.split(";")[0].strip().rstrip(".")
    w = g.split()
    if len(w) > words:
        cut = g.rfind(",", 0, len(" ".join(w[:words])))
        if cut > 20:
            g = g[:cut]
    return g[:1].upper() + g[1:] + "." if g else ""


def short_def(gloss, words=10):
    g = simple_def(gloss, words).rstrip(".")
    return g if len(g.split()) <= words + 4 else " ".join(g.split()[:words])


def form_label(tags):
    t = set(tags)
    if "participle" in t and "past" in t:
        return "pp"
    if "participle" in t and "present" in t:
        return "ppr"
    if "past" in t:
        return "past"
    if "plural" in t:
        return "pl"
    if "third-person" in t and "singular" in t:
        return "3s"
    if "comparative" in t:
        return "comp"
    if "superlative" in t:
        return "sup"
    return ""


def good_example(t):
    return 12 <= len(t) <= 160 and "Citations:" not in t and "quotations using" not in t and "\n" not in t


def assemble(records, ranked, zipf, cmu, wn, fa_wikt, shirin, limit, max_expr=8):
    """records: slim dicts. ranked: words by descending frequency. Returns the pack model."""
    by_key = defaultdict(list)
    for r in records:
        p = POS[r["p"]]
        by_key[(r["w"], p)].append(r)
    words_with_lemma = {w for (w, p), rs in by_key.items() if " " not in w and any(
        s for r in rs for s in r["s"] if not s["fo"] and not s["alt"])}
    lemma_words = [w for w in ranked if w in words_with_lemma and re.fullmatch(r"[a-z][a-z'-]*", w)][:limit]
    lemma_set = set(lemma_words)
    rank = {w: i for i, w in enumerate(lemma_words)}

    entries = {}  # (word,pos) -> entry dict

    def make(word, pos, rs, expr=False):
        senses, bads = [], []
        for r in rs:
            for s in r["s"]:
                if s["fo"] or s["alt"]:
                    continue
                tgs = {t for t in s["tags"]}
                (bads if tgs & BAD_SENSE_TAGS else senses).append(s)
        senses = (senses or bads)[:8]
        if not senses:
            return None
        sd = []
        entry_syn = [x for r in rs for x in r["sy"]]
        entry_ant = [x for r in rs for x in r["an"]]
        for i, s in enumerate(senses):
            tags = list(dict.fromkeys(TAG_MAP[t] for t in s["tags"] if t in TAG_MAP))
            ex = [(t, "kaikki") for t in s["ex"] if good_example(t)][:2]
            sd.append({"en": s["g"].strip()[:200], "tags": tags, "ex": ex,
                       "syn": [(w, "kaikki") for w in s["syn"]], "ant": [(w, "kaikki") for w in s["ant"]]})

        def attach(pairs, field):
            for w, hint in pairs:
                h = hint.lower()
                tgt = next((i for i, s in enumerate(sd) if h and (h in s["en"].lower() or s["en"].lower() in h)), None)
                if tgt is None and not any(s[field] for s in sd):
                    tgt = 0
                if tgt is not None:
                    sd[tgt][field].append((w, "kaikki"))
        attach(entry_syn, "syn")
        attach(entry_ant, "ant")
        key = (word.lower(), pos)
        for i, s in enumerate(sd):  # OEWN fills gaps; k-th synset maps to k-th sense (approximation)
            if not s["syn"] and i < len(wn["syn"].get(key, [])):
                s["syn"] = [(w, "oewn") for w in wn["syn"][key][i]]
            if not s["ant"] and i < len(wn["ant"].get(key, [])):
                s["ant"] = [(w, "oewn") for w in wn["ant"][key][i]]
            if not s["ex"] and i < len(wn["ex"].get(key, [])):
                s["ex"] = [(t, "oewn") for t in wn["ex"][key][i] if good_example(t)][:2]
        us = uk = ""
        for r in rs:
            for ipa, tags in r["i"]:
                if not ipa.startswith("/"):
                    continue
                if not us and (set(tags) & US_TAGS):
                    us = ipa
                if not uk and (set(tags) & UK_TAGS) and not (set(tags) & US_TAGS and ipa == us):
                    uk = ipa
        if not us:
            us = next((ipa for r in rs for ipa, tags in r["i"] if ipa.startswith("/") and not tags), "")
        ipa_src = "kaikki" if us else ""
        if not us:
            toks = word.lower().split()
            if all(t in cmu for t in toks):
                us = cmu_to_ipa([p for t in toks for p in cmu[t]]) if len(toks) == 1 else \
                    "/" + " ".join(cmu_to_ipa(cmu[t])[1:-1] for t in toks) + "/"
                ipa_src = "cmudict"
        if not us and uk:
            us, ipa_src = uk, "kaikki"
        forms = {}
        for r in rs:
            for f, tags in r["f"]:
                if " " in f or set(tags) & BAD_FORM_TAGS or f == word:
                    continue
                lab = form_label(tags)
                names = {"pp": "past_participle", "ppr": "present_participle", "past": "past", "pl": "plural",
                         "3s": "third_person", "comp": "comparative", "sup": "superlative"}
                if lab and names[lab] not in forms:
                    forms[names[lab]] = f
                if "participle" in tags and "past" in tags and "past" not in forms:
                    forms["past"] = f
        z = zipf(word)
        return {"word": word, "pos": pos, "senses": sd, "ipa": us, "ipa_uk": uk if uk != us else "", "ipa_src": ipa_src,
                "freq": band(z), "zipf": z, "forms": forms, "expressions": [], "family": [], "expr": expr,
                "derived": [w for r in rs for w, _ in r["d"]]}

    for (w, p), rs in sorted(by_key.items()):
        if w in lemma_set and " " not in w:
            e = make(w, p, rs)
            if e:
                entries[(w, p)] = e
    # expressions: multiword entries attached to a lemma in the pack
    multi = {(w, p): rs for (w, p), rs in by_key.items() if " " in w}
    attach_to = defaultdict(list)
    listed_by = defaultdict(set)
    for (lw, lp), lrs in by_key.items():
        if lw in lemma_set:
            for r in lrs:
                for d, _ in r["d"]:
                    if " " in d:
                        listed_by[d].add(lw)
    for (w, p), rs in multi.items():
        toks = w.split()
        owners = {toks[0]} | listed_by.get(w, set())
        for o in owners & lemma_set:
            attach_to[o].append((w, p))
    lemma_entries = defaultdict(list)
    for (lw, lp), e in entries.items():
        lemma_entries[lw].append(e)
    for o, items in attach_to.items():
        def sortkey(it):
            toks = it[0].split()
            return (len(toks), -min(zipf(t) for t in toks), it[0])
        keep = []
        for w, p in sorted(set(items), key=sortkey):
            if len(keep) >= max_expr:
                break
            if (w, p) not in entries:
                pos = "phrasal verb" if p == "verb" and len(w.split()) == 2 and w.split()[1] in PARTICLES else p
                e = make(w, p, multi[(w, p)], expr=True)
                if not e:
                    continue
                e["pos"] = pos
                entries[(w, p)] = e
            keep.append(w)
        for e in [e for e in lemma_entries.get(o, ())]:
            e["expressions"] = list(keep)
    # entry ids by frequency
    order = sorted(entries.values(), key=lambda e: (-e["zipf"], e["word"], e["pos"]))
    for i, e in enumerate(order, 1):
        e["id"] = i
    heads = {}
    for e in order:
        heads.setdefault(e["word"], e)
    # redirects from lemma forms and form-of / alt-of lines
    redirects = defaultdict(set)  # form -> {(lemma,pos,label)}
    by_word = {}
    for e in order:
        by_word.setdefault(e["word"], e)
    for e in order:
        if e["expr"]:
            continue
        for r in by_key[(e["word"], e["pos"])]:
            for f, tags in r["f"]:
                if " " in f or set(tags) & BAD_FORM_TAGS or f == e["word"] or not re.fullmatch(r"[a-z][a-z'-]*", f):
                    continue
                redirects[f].add((e["word"], e["pos"], form_label(tags) or "form"))
    for (w, p), rs in by_key.items():
        for r in rs:
            for s in r["s"]:
                for lem, lab in [(x, form_label(s["tags"]) or "form") for x in s["fo"]] + [(x, "alt") for x in s["alt"]]:
                    tgt = entries.get((lem, p)) or by_word.get(lem)
                    if tgt and " " not in w and w != lem and re.fullmatch(r"[a-z][a-z'-]*", w) and not tgt["expr"]:
                        redirects[w].add((tgt["word"], tgt["pos"], lab))
    resolvable = set(heads) | set(redirects)

    def ok(w):
        return w.lower() in resolvable
    for e in order:
        for s in e["senses"]:
            for field in ("syn", "ant"):
                seen = []
                for w, src in s[field]:
                    if w.lower() != e["word"].lower() and ok(w) and w not in [x[0] for x in seen]:
                        seen.append((w, src))
                s[field] = seen[:5]
        e["expressions"] = [w for w in e["expressions"] if w in heads]
    # family: direct links (kaikki derived/related + OEWN derivation) between pack lemmas, symmetric
    fam = defaultdict(set)
    for e in order:
        if e["expr"]:
            continue
        cands = [d for d in e["derived"] if " " not in d] + list(wn["der"].get(e["word"], []))
        for d in cands:
            d = d.lower()
            if d != e["word"] and d in heads and not heads[d]["expr"]:
                fam[e["word"]].add(d)
                fam[d].add(e["word"])
    for e in order:
        e["family"] = sorted(fam.get(e["word"], ()), key=lambda w: (-heads[w]["zipf"], w))[:8] if not e["expr"] else []
        for s in e["senses"]:
            s["more_words"] = []
    return {"entries": order, "heads": heads, "redirects": redirects, "by_key": by_key,
            "fa": persian_stage(order, by_key, fa_wikt, shirin)}


def persian_stage(order, by_key, fa_wikt, shirin):
    """Per sense: passed Persian only when a Wiktionary fa-ira translation names the same sense; every other
    word gets candidates (source-tagged) for the later LLM stage."""
    senses, cands = [], []
    for e in order:
        w = e["word"]
        wk = [t for t in fa_wikt.get(w, []) if {"adj": "adjective", "adv": "adverb"}.get(t["pos"], t["pos"]) == e["pos"]]
        for t in wk:
            cands.append((w, e["pos"], "wiktionary", clean_fa(t["fa"]), t["sense"]))
        if not e["expr"]:
            for fa in list(dict.fromkeys(shirin.get(w, [])))[:10]:
                cands.append((w, e["pos"], "shirin", fa, ""))
        for i, s in enumerate(e["senses"]):
            g = s["en"].lower()
            hit = [clean_fa(t["fa"]) for t in wk if t["sense"] and (t["sense"].lower() in g or g in t["sense"].lower())]
            hit = list(dict.fromkeys(hit))[:3]
            s["fa"] = "، ".join(hit)
            senses.append((w, e["pos"], i, g, s["fa"], "wiktionary" if hit else "", "passed" if hit else "todo"))
    return {"senses": senses, "cands": cands}


# ------------------------------------------------------------------ export
def build_shards(items, build_payload, width=2, split=None, out=None, *, key_for=shard_key):
    """items: list of (word, obj). Recursive split by key width when a shard exceeds MAX_SHARD."""
    split = {} if split is None else split
    out = {} if out is None else out
    groups = defaultdict(list)
    for w, o in items:
        groups[key_for(w, width)].append((w, o))
    for key, g in sorted(groups.items()):
        payload = build_payload([o for _, o in g])
        if len(dumps(payload).encode()) > MAX_SHARD and any(len(normalize(w).split()[0]) > width for w, _ in g):
            children = {key_for(w, width + 1) for w, _ in g}
            split[key] = sorted(children)
            build_shards(g, build_payload, width + 1, split, out, key_for=key_for)
        else:
            out[key] = payload
    return out, split


def v2_payload(model):
    ids = defaultdict(list)
    for entry in model["entries"]:
        ids[entry["word"], entry["pos"]].append(entry["id"])

    def payload_for(objs):
        entries = [o for o in objs if o[0] == "e"]
        reds = [o for o in objs if o[0] == "r"]
        labels, redirects, targets = {}, {}, {}
        for _, form, lemma, pos, label in reds:
            label_index = labels.setdefault(label, len(labels))
            for eid in ids[lemma, pos]:
                targets[str(eid)] = [lemma, pos]
                redirects.setdefault(form, []).append([eid, label_index])
        return {"entries": [o[1] for o in entries], "redirects": redirects, "targets": targets, "form_labels": list(labels)}
    return payload_for


def wire_entry(e):
    senses = [[s["en"], s.get("fa", ""), s["tags"], [w for w, _ in s["syn"]],
               [[t, "", ""] for t, _ in s["ex"]], [w for w, _ in s["ant"]]] for s in e["senses"]]
    ipa = e["ipa"]
    return [e["id"], e["word"], e["pos"], e["freq"], ipa, "", "", senses, e["forms"], e["expressions"], [],
            e["family"], e["ipa_uk"]]


def merged_redirects(model):
    """form -> ordered list of (lemma,pos,label), labels joined per lemma."""
    out = []
    for form, tg in sorted(model["redirects"].items()):
        per = defaultdict(list)
        for lemma, pos, label in sorted(tg):
            if label not in per[(lemma, pos)]:
                per[(lemma, pos)].append(label)
        for (lemma, pos), labs in per.items():
            out.append((form, lemma, pos, ";".join(labs)))
    return out


def learner_entry(e, model):
    ss = e["senses"]
    out_s = []
    for s in ss[:3]:
        o = {"d": simple_def(s["en"]), "ex": s["ex"][0][0] if s["ex"] else "", "reg": next((t for t in s["tags"] if t in
             ("informal", "formal", "slang", "dated", "vulgar", "derogatory", "figurative")), ""),
             "syn": [w for w, _ in s["syn"]][:3], "ant": [w for w, _ in s["ant"]][:3]}
        out_s.append({k: v for k, v in o.items() if v})
    phr = []
    for w in e["expressions"][:5]:
        x = model["heads"][w]
        phr.append({"p": w, "d": short_def(x["senses"][0]["en"])})
    o = {"word": e["word"], "pos": e["pos"], "ipa": e["ipa"], "uk": e["ipa_uk"], "freq": e["freq"], "senses": out_s,
         "more": [short_def(s["en"]) for s in ss[3:8]], "phrases": phr, "family": e["family"][:4], "forms": e["forms"]}
    return {k: v for k, v in o.items() if v}


def write_packs(model, outdir, fmt_version):
    outdir = Path(outdir)
    reds = merged_redirects(model)
    # v2
    v2 = outdir / "v2"
    v2.mkdir(parents=True, exist_ok=True)
    items = [(e["word"], ("e", wire_entry(e))) for e in model["entries"]] + \
            [(f, ("r", f, l, p, lab)) for f, l, p, lab in reds]
    shards, split = build_shards(items, v2_payload(model))
    for old in v2.glob("*.json"):
        old.unlink()
    for k, p in shards.items():
        (v2 / f"{k}.json").write_text(dumps(p), encoding="utf-8")
    n_fa = sum(1 for e in model["entries"] for s in e["senses"] if s.get("fa"))
    (v2 / "index.json").write_text(dumps({"lang": "en", "format": 2, "version": fmt_version, "entries": len(model["entries"]),
        "persian": n_fa, "shards": sorted(shards), "split": split, "sources": VERSION_SRC, "audio_prefixes": [],
        "ext": {"entry": ["family", "ipa_uk"], "sense": ["antonyms"]}}), encoding="utf-8")
    # learner
    ln = outdir / "learner/v1"
    ln.mkdir(parents=True, exist_ok=True)
    by_form = defaultdict(list)
    for f, l, p, lab in reds:
        by_form[f].append([l, p])
    lit = [(e["word"], ("e", learner_entry(e, model))) for e in model["entries"]] + \
          [(f, ("r", f, tg)) for f, tg in by_form.items()]

    def lpayload(objs):
        return {"entries": [o[1] for o in objs if o[0] == "e"], "redirects": {o[1]: o[2] for o in objs if o[0] == "r"}}
    lshards, lsplit = build_shards(lit, lpayload)
    for old in ln.glob("*.json"):
        old.unlink()
    for k, p in lshards.items():
        (ln / f"{k}.json").write_text(dumps({k2: v for k2, v in p.items() if v}), encoding="utf-8")
    (ln / "index.json").write_text(dumps({"lang": "en", "format": 1, "version": fmt_version, "entries": len(model["entries"]),
        "license": "CC BY-SA 4.0 (English Wiktionary), CC BY 4.0 (Open English WordNet)", "shards": sorted(lshards),
        "split": lsplit}), encoding="utf-8")
    return reds


def write_sqlite(model, reds, path):
    path = Path(path)
    old = {}
    if path.exists():
        c = sqlite3.connect(path)
        try:
            old = {(w, p, i): (g, fa, src, st) for w, p, i, g, fa, src, st in c.execute(
                "SELECT word,pos,sense,gloss,fa,source,status FROM sense_fa")}
        except sqlite3.Error:
            pass
        c.close()
        path.unlink()
    db = sqlite3.connect(path)
    db.executescript("""
CREATE TABLE entry(id INTEGER PRIMARY KEY, word TEXT NOT NULL, pos TEXT NOT NULL, freq INTEGER NOT NULL, frequency REAL NOT NULL,
  ipa TEXT NOT NULL, ipa_uk TEXT NOT NULL, ipa_source TEXT NOT NULL, gender TEXT NOT NULL DEFAULT '', audio TEXT NOT NULL DEFAULT '',
  forms TEXT NOT NULL, expressions TEXT NOT NULL, family TEXT NOT NULL, UNIQUE(word,pos));
CREATE TABLE sense(id INTEGER PRIMARY KEY, entry_id INTEGER NOT NULL REFERENCES entry(id), position INTEGER NOT NULL,
  en TEXT NOT NULL, fa TEXT NOT NULL DEFAULT '', tags TEXT NOT NULL, synonyms TEXT NOT NULL, antonyms TEXT NOT NULL,
  learner_def TEXT NOT NULL, rel_source TEXT NOT NULL);
CREATE TABLE example(id INTEGER PRIMARY KEY, sense_id INTEGER NOT NULL REFERENCES sense(id), position INTEGER NOT NULL,
  text TEXT NOT NULL, en TEXT NOT NULL DEFAULT '', fa TEXT NOT NULL DEFAULT '', source TEXT NOT NULL);
CREATE TABLE redirect(word TEXT NOT NULL, lemma TEXT NOT NULL, pos TEXT NOT NULL, form TEXT NOT NULL, PRIMARY KEY(word,lemma,pos));
CREATE TABLE fa_cand(word TEXT NOT NULL, pos TEXT NOT NULL, source TEXT NOT NULL, fa TEXT NOT NULL, sense_hint TEXT NOT NULL);
CREATE TABLE sense_fa(word TEXT NOT NULL, pos TEXT NOT NULL, sense INTEGER NOT NULL, gloss TEXT NOT NULL, fa TEXT, source TEXT,
  status TEXT NOT NULL, PRIMARY KEY(word,pos,sense));
CREATE TABLE meta(key TEXT PRIMARY KEY, value TEXT NOT NULL);
CREATE INDEX entry_word ON entry(word); CREATE INDEX sense_entry ON sense(entry_id); CREATE INDEX example_sense ON example(sense_id);
CREATE INDEX fa_cand_word ON fa_cand(word,pos);""")
    for e in model["entries"]:
        db.execute("INSERT INTO entry VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)", (e["id"], e["word"], e["pos"], e["freq"], e["zipf"],
                   e["ipa"], e["ipa_uk"], e["ipa_src"], "", "", dumps(e["forms"]), dumps(e["expressions"]), dumps(e["family"])))
        for i, s in enumerate(e["senses"]):
            sid = db.execute("INSERT INTO sense(entry_id,position,en,fa,tags,synonyms,antonyms,learner_def,rel_source) VALUES(?,?,?,?,?,?,?,?,?)",
                             (e["id"], i, s["en"], s.get("fa", ""), dumps(s["tags"]), dumps([w for w, _ in s["syn"]]),
                              dumps([w for w, _ in s["ant"]]), simple_def(s["en"]),
                              dumps({"syn": sorted({x for _, x in s["syn"]}), "ant": sorted({x for _, x in s["ant"]})}))).lastrowid
            for j, (t, src) in enumerate(s["ex"]):
                db.execute("INSERT INTO example(sense_id,position,text,source) VALUES(?,?,?,?)", (sid, j, t, src))
    db.executemany("INSERT INTO redirect VALUES(?,?,?,?)", reds)
    db.executemany("INSERT INTO fa_cand VALUES(?,?,?,?,?)", model["fa"]["cands"])
    for w, p, i, g, fa, src, st in model["fa"]["senses"]:
        prev = old.get((w, p, i))
        if prev and prev[0] == g and prev[3] == "passed" and prev[2] not in ("", "wiktionary"):
            fa, src, st = prev[1], prev[2], prev[3]  # keep results of the later LLM stage
        db.execute("INSERT INTO sense_fa VALUES(?,?,?,?,?,?,?)", (w, p, i, g, fa, src, st))
    db.execute("INSERT INTO meta VALUES('sources',?)", (VERSION_SRC,))
    db.commit()
    db.close()


def report(model, reds, outdir, limit):
    E = model["entries"]
    n = len(E)
    lemmas = [e for e in E if not e["expr"]]
    pct = lambda k, es=lemmas: 100.0 * sum(1 for e in es if k(e)) / max(1, len(es))  # default: lemma entries only
    heads = set(model["heads"]) | set(model["redirects"])
    toks = ok = 0
    for e in E:
        for s in e["senses"]:
            for t in [t for t, _ in s["ex"]] + [s["en"]]:
                for w in re.findall(r"[a-z][a-z'-]*", t.lower()):
                    toks += 1
                    ok += w in heads
    sense_n = sum(len(e["senses"]) for e in E)
    sense_ex = sum(1 for e in E for s in e["senses"] if s["ex"])
    need = outdir / "needs_examples.jsonl"
    with open(need, "w", encoding="utf-8") as f:
        for e in E:
            for i, s in enumerate(e["senses"]):
                if not s["ex"]:
                    f.write(dumps({"word": e["word"], "pos": e["pos"], "sense": i, "gloss": s["en"]}) + "\n")
    fa_words = {(w, p) for w, p, *_ in model["fa"]["cands"]} | {(e["word"], e["pos"]) for e in E if any(s.get("fa") for s in e["senses"])}
    size = lambda d: sum(f.stat().st_size for f in Path(d).glob("*.json"))
    lines = [f"limit {limit}", f"entries {n} (lemmas {len(lemmas)}, expression entries {n - len(lemmas)}), redirect forms {len(model['redirects'])}",
             f"(percentages are over lemma entries unless marked ALL)", f"IPA ALL {pct(lambda e: e['ipa'], E):.1f}%, lemmas {pct(lambda e: e['ipa']):.1f}% (kaikki {pct(lambda e: e['ipa_src'] == 'kaikki'):.1f}, cmudict {pct(lambda e: e['ipa_src'] == 'cmudict'):.1f}, UK {pct(lambda e: e['ipa_uk']):.1f})",
             f"synonyms {pct(lambda e: any(s['syn'] for s in e['senses'])):.1f}%  antonyms {pct(lambda e: any(s['ant'] for s in e['senses'])):.1f}%",
             f"family links {pct(lambda e: e['family']):.1f}%  expressions {pct(lambda e: e['expressions']):.1f}%  forms {pct(lambda e: e['forms']):.1f}%",
             f"examples: lemma entries with >=1 {pct(lambda e: any(s['ex'] for s in e['senses'])):.1f}%, ALL entries {pct(lambda e: any(s['ex'] for s in e['senses']), E):.1f}%, senses with >=1 {100.0 * sense_ex / max(1, sense_n):.1f}% (needs_examples.jsonl {sense_n - sense_ex} senses)",
             f"example/definition tokens resolving to a headword or redirect {100.0 * ok / max(1, toks):.1f}% of {toks}",
             f"Persian: lemma entries with candidates or passed fa {100.0 * len([e for e in lemmas if (e['word'], e['pos']) in fa_words]) / max(1, len(lemmas)):.1f}%, senses with passed fa {sum(1 for r in model['fa']['senses'] if r[6] == 'passed')} of {sense_n}",
             f"freq bands {[sum(1 for e in E if e['freq'] == b) for b in range(6)]}",
             f"pack size v2 {size(outdir / 'v2') / 1e6:.1f} MB, learner {size(outdir / 'learner/v1') / 1e6:.1f} MB, sqlite {(outdir / 'en_work.sqlite').stat().st_size / 1e6:.1f} MB"]
    text = "\n".join(lines)
    (outdir / "report.txt").write_text(text + "\n", encoding="utf-8")
    print(text)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--limit", type=int, default=30000)
    ap.add_argument("--max-expr", type=int, default=8)
    ap.add_argument("--reextract", action="store_true")
    ap.add_argument("--out", default=str(OUT))
    a = ap.parse_args()
    from wordfreq import top_n_list, zipf_frequency
    ranked = top_n_list("en", 150000)
    if a.reextract or not SLIM.exists():
        extract(set(ranked), set(ranked[:30000]))
    records = [json.loads(l) for l in open(SLIM, encoding="utf-8")]
    cmu, wn = load_cmu(), load_oewn()
    top = ranked[:a.limit * 2]
    shirin = load_shirin(set(top))
    model = assemble(records, ranked, lambda w: zipf_frequency(w, "en") if " " not in w else
                     min(zipf_frequency(t, "en") for t in w.split()), cmu, wn, load_fa_wikt(), shirin, a.limit, a.max_expr)
    outdir = Path(a.out)
    outdir.mkdir(parents=True, exist_ok=True)
    reds = write_packs(model, outdir, int(time.time()))
    write_sqlite(model, reds, outdir / "en_work.sqlite")
    report(model, reds, outdir, a.limit)


if __name__ == "__main__":
    main()
