#!/usr/bin/env python3
"""Build a compact pack of native-language definitions from a Wiktionary edition.

French: python3 tools/build_monolingual_pack.py FR.jsonl OUT_DIR
Spanish/German, limited to our own headwords:
  python3 tools/build_monolingual_pack.py ES.jsonl.gz OUT_DIR --lang es --headwords ../zabankhan-dict/es/v2
"""
import argparse
import gzip
import html
import json
import re
import unicodedata
from collections import defaultdict
from pathlib import Path

POS = {"noun", "verb", "adj", "adjective", "adv", "adverb", "pron", "pronoun", "prep", "preposition", "conj", "conjunction", "intj", "interjection", "det", "article", "num", "numeral", "phrase", "prep_phrase", "particle", "prefix", "suffix", "abbrev", "abbreviation"}
POS_LABEL = {"adj": "adjective", "adv": "adverb", "pron": "pronoun", "prep": "preposition", "conj": "conjunction", "intj": "interjection", "det": "article", "num": "numeral", "prep_phrase": "phrase", "abbrev": "abbreviation"}
META_TAGS = {"form-of", "alt-of", "table-tags", "no-gloss", "placeholder", "unrecognized-form"}
MAX_SENSES, MAX_CHARS, MAX_EXAMPLE_CHARS = 5, 240, 180


def plain(value):
    value = html.unescape(str(value or ""))
    value = re.sub(r"<[^>]+>", " ", value)
    value = re.sub(r"\[\[(?:[^]|]*\|)?([^]]+)\]\]", r"\1", value)
    value = re.sub(r"\[([^ ]+) ([^]]+)\]", r"\2", value)
    value = re.sub(r"'''?([^']+)'''?", r"\1", value)
    value = re.sub(r"\{\{[^{}]*\}\}", " ", value)
    return " ".join(value.replace("\u00a0", " ").split()).strip(" ;,–—")


def norm(word):
    text = word.lower().replace("’", "'").translate(str.maketrans({"œ": "oe", "æ": "ae", "ø": "o", "ł": "l", "þ": "th"}))
    text = unicodedata.normalize("NFD", text)
    return "".join(c for c in text if unicodedata.category(c) != "Mn")


def shard_key(word):
    first = norm(word).split(" ", 1)[0][:2]
    return "".join(c if "a" <= c <= "z" else "_" for c in first).ljust(2, "_")


def labels(entry):
    out = []
    for tag in entry:
        text = plain(tag).replace("_", " ")
        if text and text not in out:
            out.append(text)
    return out[:5]


def extract(path):
    grouped = {}
    opener = gzip.open if str(path).endswith(".gz") else open
    with opener(path, "rt", encoding="utf-8") as source:
        for line in source:
            row = json.loads(line)
            pos = row.get("pos", "")
            if row.get("lang_code") != "fr" or pos not in POS:
                continue
            word = plain(row.get("word", "")).replace("’", "'")
            if not word:
                continue
            key = (norm(word), POS_LABEL.get(pos, pos))
            item = grouped.setdefault(key, {"word": word, "pos": POS_LABEL.get(pos, pos), "gender": "", "senses": []})
            for template in row.get("head_templates") or []:
                args = template.get("args") or {}
                gender = args.get("1") or args.get("g")
                if gender in {"m", "f", "mf", "m-p", "f-p"}:
                    item["gender"] = gender.split("-")[0]
                    break
            for sense in row.get("senses") or []:
                tags = labels(sense.get("tags") or [])
                if sense.get("form_of") or sense.get("alt_of") or META_TAGS.intersection(sense.get("tags") or []):
                    continue
                definition = next((plain(g) for g in sense.get("glosses") or [] if plain(g)), "")
                if not definition or len(definition) > MAX_CHARS or definition.endswith(":"):
                    continue
                example = ""
                for ex in sense.get("examples") or []:
                    example = plain(ex.get("text", ""))
                    if example and len(example) <= MAX_EXAMPLE_CHARS:
                        break
                    example = ""
                record = {"definition": definition, "tags": tags, "example": example}
                if record not in item["senses"] and len(item["senses"]) < MAX_SENSES:
                    item["senses"].append(record)
    return grouped


EDITION = {
    "es": ("Spanish Wiktionary (Wikcionario)", "https://es.wiktionary.org/"),
    "de": ("German Wiktionary", "https://de.wiktionary.org/"),
}
HEADWORD_POS = {**POS_LABEL, "name": "proper noun"}
GENDER = {"masculine": "m", "feminine": "f", "neuter": "n"}
KEPT_TAGS = {"transitive", "intransitive", "reflexive", "pronominal", "impersonal", "auxiliary", "colloquial", "informal", "slang", "vulgar",
             "derogatory", "figuratively", "figurative", "formal", "dated", "outdated", "archaic", "obsolete", "rare", "regional", "uncountable"}
TAG_NAME = {"colloquial": "informal", "figuratively": "figurative", "outdated": "dated", "archaic": "dated", "obsolete": "dated"}
MAX_HEADWORD_SENSES = 8


def headwords(directory):
    """(word, pos) pairs of a published v2 pack; the app joins definitions on exactly these."""
    found = set()
    for path in Path(directory).glob("*.json"):
        if path.name == "index.json" or path.name.startswith("reverse-"):
            continue
        found.update((row[1], row[2]) for row in json.loads(path.read_text(encoding="utf-8"))["entries"])
    return found


def tidy(text):
    """Drop sense numbers of the source page ("ciudad₁", "unter [2] beschriebenen"): ours are numbered differently."""
    text = re.sub(r"[₀-₉]+", "", text)
    text = re.sub(r"\bunter \[[^]]*\] (?:beschrieben|genannt|erwähnt|aufgeführt)\w* ", "", text)
    return " ".join(re.sub(r"\s*\[\d[^]]*\]", "", text).split())


def pick_example(examples):
    texts = [re.sub(r"^\([^)]{1,20}\) ", "", tidy(plain(ex.get("text", "")))) for ex in examples or []]
    texts = [text for text in texts if text and len(text) <= MAX_EXAMPLE_CHARS]
    # Everyday sentences first; literary quotations only when nothing else exists.
    return next((text for text in texts if text[0] not in "„«“\""), texts[0] if texts else "")


def matching_headwords(word, pos, wanted, lang):
    """Our entries for a source row. The editions label phrases differently, and German lists adverbs under adjectives."""
    if " " in word:
        return wanted.get(word, set())
    found = {pos} & wanted.get(word, set())
    if lang == "de" and pos == "adjective" and "adverb" in wanted.get(word, set()):
        found.add("adverb")
    return found


def extract_headwords(path, lang, pairs):
    wanted = defaultdict(set)
    for word, pos in pairs:
        wanted[word].add(pos)
    grouped = {}
    opener = gzip.open if str(path).endswith(".gz") else open
    with opener(path, "rt", encoding="utf-8") as source:
        for line in source:
            row = json.loads(line)
            if row.get("lang_code") != lang:
                continue
            word, own = row.get("word", "").replace("’", "'"), HEADWORD_POS.get(row.get("pos"), row.get("pos"))
            matches = matching_headwords(word, own, wanted, lang)
            if not matches:
                continue
            row_tags = set(row.get("tags") or [])
            genders = [code for tag, code in GENDER.items() if tag in row_tags]
            for sense in row.get("senses") or []:
                raw = set(sense.get("tags") or [])
                if sense.get("form_of") or sense.get("alt_of") or META_TAGS & raw:
                    continue
                glosses = [plain(g) for g in sense.get("glosses") or []]
                definition = tidy(glosses[-1]) if glosses else ""
                if len(definition) < 3 or len(definition) > MAX_CHARS or definition.endswith(":"):
                    continue
                kept = sorted({TAG_NAME.get(tag, tag) for tag in raw | (row_tags & {"transitive", "intransitive", "reflexive", "pronominal"}) if tag in KEPT_TAGS})
                example = pick_example(sense.get("examples"))
                for pos in sorted(matches):
                    # An adjective row only fills in for an adverb that has no row of its own.
                    item = grouped.setdefault((word, pos), {}).setdefault(own == pos, {"genders": set(), "senses": []})
                    item["genders"].update(genders)
                    item["senses"].append((genders, {"definition": definition, "tags": list(kept), "example": example}))
    out = {}
    for (word, pos), rows in grouped.items():
        item = rows.get(True) or rows[False]
        senses, seen = [], set()
        for genders, record in item["senses"]:
            if record["definition"] in seen:
                continue
            seen.add(record["definition"])
            if len(item["genders"]) > 1:  # el/la capital, der/das Band: the gender decides the meaning
                record["tags"] = [tag for tag, code in GENDER.items() if code in genders] + record["tags"]
            senses.append(record)
        gender = next(iter(item["genders"])) if len(item["genders"]) == 1 else ""
        out[word, pos] = {"word": word, "pos": pos, "gender": gender, "senses": senses[:MAX_HEADWORD_SENSES]}
    return out


def build(source, output, lang="fr", headword_dir=None, version=1):
    if lang == "fr":
        entries, sources = extract(source), "French Wiktionnaire via Kaikki Wiktextract (CC BY-SA 4.0)"
    else:
        name, url = EDITION[lang]
        entries, sources = extract_headwords(source, lang, headwords(headword_dir)), f"{name} via Kaikki Wiktextract (CC BY-SA 4.0, {url})"
    output = Path(output)
    output.mkdir(parents=True, exist_ok=True)
    shards = defaultdict(list)
    for (word, _), entry in sorted(entries.items()):
        if entry["senses"]:
            shard = shard_key(entry["word"])
            shards[shard].append(entry)
    for shard, rows in shards.items():
        (output / f"{shard}.json").write_text(json.dumps({"entries": rows}, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
    index = {"lang": lang, "format": 1, "version": version, "entries": sum(map(len, shards.values())), "shards": sorted(shards),
             "sources": sources,
             "license": "https://creativecommons.org/licenses/by-sa/4.0/"}
    (output / "index.json").write_text(json.dumps(index, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
    size = sum(p.stat().st_size for p in output.glob("*.json"))
    print(f"{index['entries']} entries, {len(shards)} shards, {size:,} bytes JSON ({size / 1024 / 1024:.1f} MiB); gzip estimate {size * 0.28 / 1024 / 1024:.1f} MiB")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("jsonl", help="Wiktionary extraction JSONL(.gz) from kaikki.org")
    parser.add_argument("output", help="directory for index.json and two-character JSON shards")
    parser.add_argument("--lang", default="fr", choices=["fr", *EDITION])
    parser.add_argument("--headwords", help="our published v2 pack; required for es and de")
    parser.add_argument("--version", type=int, default=1, help="raise it when republishing, so apps refresh")
    args = parser.parse_args()
    if args.lang != "fr" and not args.headwords:
        parser.error("--headwords is required for es and de")
    build(args.jsonl, args.output, args.lang, args.headwords, args.version)
