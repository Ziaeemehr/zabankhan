#!/usr/bin/env python3
"""Build the Italian v2 dictionary from a local English Wiktionary JSONL dump."""
import argparse
from collections import Counter, defaultdict
import json
from math import log10
from pathlib import Path
import re

from build_de_dictionary import (
    HERE, TOKENS, add_row_relations, apply_manual_persian, assemble, check_lookups,
    clean_form, export, export_persian, gloss, list_value, pack_sense, persian_candidates,
    person, proper_topic, records, spelling, write_work_db,
)
from build_en_dictionary import BAD_FORM_TAGS, POS as BASE_POS, TAG_MAP, band, merged_redirects

OUT = HERE / "out/it"
DUMP = Path.home() / "git/zabankhan-dict-src/kaikki.org-dictionary-Italian.jsonl.gz"
SOURCES = ("English Wiktionary via Kaikki Italian dictionary (CC BY-SA 4.0; "
           "https://kaikki.org/dictionary/Italian/; entry revisions at "
           "https://en.wiktionary.org/wiki/<headword>#Italian)")
POS = BASE_POS | {"article": "article", "name": "proper noun", "adv_phrase": "phrase"}
QUERIES = """casa case acqua amico amica l'amico un'amica dell'acqua uomo uomini uovo uova dito
città perché è e te tè andare vado andato fare fatto dimmi farlo alzarsi chiamarsi bello bel begli
buono professoressa ancora pesca essere avere stare ciao grazie prego alzo""".split()
CORE = set(QUERIES) | set("""
a ad al alla anche andiamoci almeno allora alzare altro anno bar bene buon che chi ci cioè come
contro così cosa da dà dal de del della dell' dentro di dire dove dov'è due ed ella entrare
erano esco fa finire fuori gli grande ho i il in io l' la là le lei leggere li lì lo loro lui
ma mai mangiare me meglio meno mi molto ne né nel nella niente no noi non nuovo o od ogni oggi
ora parlare per più poco poi potere prima principi proprio qua quale quando quanto quasi quello
quest' questo qui sapere scrivere se sé sempre senza sì si siamo sono sopra sotto su sugli sul
suo ti tra tre tu tutto un un' una uno uscire va va' vede vedere venire vi voi volta volere
com'è c'è
""".split())
BAD = {"obsolete", "archaic", "misspelling", "proscribed", "historical"}
MARKED = {"dated", "rare", "uncommon", "nonstandard", "dialectal", "regional", "literary", "Traditional"}
FORM_BAD = (BAD_FORM_TAGS - {"rare", "alternative", "dialectal", "nonstandard", "error-unknown-tag"}) | BAD | {
    "canonical", "standard", "diminutive", "augmentative", "includes-article", "error-lua-exec",
}
SENSE_TAGS = TAG_MAP | {tag: tag for tag in ("reflexive", "pronominal", "impersonal", "auxiliary")}
TENSES = ("present", "imperfect", "past_historic", "future", "conditional", "present_perfect",
          "subjunctive_present", "subjunctive_imperfect", "imperative")
AUX_PRESENT = {"avere": ("ho", "hai", "ha", "abbiamo", "avete", "hanno"),
               "essere": ("sono", "sei", "è", "siamo", "siete", "sono")}
ACCENTS = str.maketrans("àáèéìíòóùú", "aaeeiioouu")
NO_FINAL_ACCENT = set("hà dò fò fà stà và sò vò sà stò hò tù nù sù sò pò nè quà quì".split())
LOANS = set("ampère crème crêpe décolleté démodé éclair écru élite maître naïf prêt-à-porter rétro soirée".split())
LOAN_PATTERN = re.compile(r"[\w'-]+")
SINGLE = re.compile(r"[^\W\d_]+(?:[-'][^\W\d_]+)*'?", re.UNICODE)
LETTERS = re.compile(r"[^Ā-ʯ]*")  # no transliterations such as ǧihād: the app's shard keys do not fold them
FORM_TEXT = re.compile(r"[^\W\d_][^\W\d_ '-]*(?:[ '-]+[^\W\d_]+)*'?", re.UNICODE)
COMPOUND = re.compile(r"^compound of (?:the infinitive (\S+)|[^,]+, the .+? form of ([^ ,]+),?) with ")
GENDER_CODES = {"m": "m", "f": "f", "mf": "mf", "mfbysense": "mf", "mf-equivalent": "mf"}
ELIDED = {"l'": "apocopic form of il/lo, la: the", "un'": "feminine indefinite article before a vowel",
          "quest'": "this (before a vowel)"}
EXPRESSION_GLUE = set("a al con da del di e gli il in la le lo o per se si su un una".split())


def orthography(value):
    def normalize(match):
        token = match[0]
        if token.lower() in LOANS:
            return token
        if token.lower() in NO_FINAL_ACCENT:
            return token.translate(ACCENTS)
        return token[:-1].translate(ACCENTS) + token[-1]

    return LOAN_PATTERN.sub(normalize, spelling(value))


def read_records(path):
    for row in records(path, lang="it", pos=POS):
        raw = spelling(row["word"])
        # Proper names and explicit borrowings retain their written diacritics.
        templates = {t["name"] for t in row.get("etymology_templates", [])}
        word = raw if row["pos"] == "name" or templates & {"bor", "bor+", "ubor", "lbor"} else orthography(raw)
        if word and LETTERS.fullmatch(word):
            yield row | {"word": word}


def tags_of(row, sense):
    return set(row.get("tags", [])) | set(sense.get("tags", []))


def current(tags, text):
    return not tags & BAD and not text.lower().startswith(("(obsolete)", "(archaic)"))


def definite_form(text):
    return re.fullmatch(r"(?:preconsonantal |prevocalic )?(?:masculine |feminine )?"
                        r"(?:singular |plural )?form of ([^ ]+)", text)


def senses_of(row):
    pos = row["pos"]
    word = row["word"]
    for sense in row.get("senses", []):
        tags, text = tags_of(row, sense), gloss(sense)
        if not text or not current(tags, text) or tags & {"no-gloss", "compound-of"}:
            continue
        if pos == "name" and not proper_topic(sense):
            continue
        if pos == "verb" and "verb form" in {t.get("args", {}).get("2") for t in row.get("head_templates", [])}:
            continue
        if definite_form(text):
            continue
        if pos == "contraction":
            yield sense
        elif word in ELIDED and pos in {"article", "det"}:
            yield sense | {"glosses": [ELIDED[word]]}
        elif text.startswith(("female equivalent of ", "male equivalent of ")) and pos == "noun":
            yield sense
        elif "reflexive" in tags and pos == "verb" and word.endswith("rsi"):
            yield sense
        elif not (tags & {"alt-of", "form-of"} or sense.get("form_of") or sense.get("alt_of")):
            yield sense


def tense_of(tags):
    if tags & {"infinitive", "participle", "gerund", "negative"}:
        return ""
    if "imperative" in tags:
        return "imperative"
    if "subjunctive" in tags:
        return next(("subjunctive_" + t for t in ("present", "imperfect") if t in tags), "")
    if "historic" in tags or "past-historic" in tags:
        return "past_historic"
    return next((t for t in ("present", "imperfect", "future", "conditional") if t in tags), "")


def form_label(tags):
    if tense := tense_of(tags):
        slot = person(tags)
        return tense if slot is None else f"{tense}.{slot % 3 + 1}{'s' if slot < 3 else 'p'}"
    if "participle" in tags:
        return "pp" if "past" in tags else "ppr"
    for tag in ("gerund", "apocopic", "reflexive", "superlative", "comparative", "infinitive"):
        if tag in tags:
            return tag
    return ".".join(short for tag, short in (("feminine", "f"), ("plural", "pl")) if tag in tags) or "form"


def explicit_links(row, pos):
    for sense in row.get("senses", []):
        tags, text = tags_of(row, sense), gloss(sense)
        if not current(tags, text):
            continue
        if "compound-of" in tags and (match := COMPOUND.match(text)):
            yield (orthography(match[1] or match[2]), "verb"), "clitic"
        if pos == "adjective" and (match := definite_form(text)):
            yield (orthography(match[1]), pos), "form"
        for field in ("form_of", "alt_of"):
            if field == "alt_of" and pos == "contraction":
                continue
            for item in sense.get(field, []):
                word = re.sub(r" [mf](?: sg| pl)?$", "", item["word"])
                target_pos = "verb" if pos == "adjective" and "participle" in tags else pos
                yield (orthography(word), target_pos), "alt" if field == "alt_of" else form_label(tags)


def attested_forms(row):
    pos, word = row["pos"], row["word"]
    for item in row.get("forms", []):
        bad_tags = FORM_BAD
        tags = set(item.get("tags", []))
        # The bello table marks ordinary gender/number cells as unrecognized.
        if pos == "adj" and tags & {"masculine", "feminine"} and tags & {"singular", "plural"}:
            bad_tags = FORM_BAD - {"error-unrecognized-form"}
        if not (parsed := clean_form(item, bad_tags=bad_tags)):
            continue
        raw, tags = parsed
        # Old spellings of ho/hai/ha/hanno; folded, "ànno" would send "anno" (year) to avere.
        if pos == "verb" and raw in {"ò", "ài", "à", "ànno"}:
            continue
        if pos != "verb" and (raw.casefold() == word.casefold() or raw in LOANS):
            form = raw
        else:
            form = orthography(raw)
        # Shared article/possessive tables on form pages do not give lemma redirects.
        if pos in {"article", "det", "pron", "num", "contraction"} and not tags & {"alternative", "apocopic"}:
            continue
        if (FORM_TEXT.fullmatch(form) and (" " not in word or " " in form)
                and not (pos != "verb" and " " not in word and " " in form)):
            yield form, tags


def add_perfect(forms, word, auxiliaries):
    if not auxiliaries:
        return
    forms["auxiliary"] = ["both" if len(auxiliaries) == 2 else auxiliaries[0]]
    for slot, present in enumerate(forms["present"]):
        if not present and not any(forms[t][slot] for t in TENSES if t != "present_perfect"):
            continue
        clitic = present.rpartition(" ")[0] if " " not in word else ""
        if present.startswith("c'è"):
            clitic = "ci"
        for auxiliary in auxiliaries:
            prefix = f"{clitic} " if clitic else ""
            aux = AUX_PRESENT[auxiliary][slot]
            if prefix == "ci " and aux == "è":
                prefix, aux = "c'", "è"
            for pp in forms.get("past_participle", []):
                # Wiktionary lists alzatosi as a standalone participle. In a
                # compound tense its clitic stands before the auxiliary.
                if clitic and pp.endswith(("tosi", "sosi")):
                    pp = pp[:-2]
                elif clitic and word.endswith("rsi") and pp.endswith("si"):
                    pp = pp[:-2]
                if auxiliary == "essere" and slot >= 3 and pp.endswith("o"):
                    pp = pp[:-1] + "i"
                perfect = f"{prefix}{aux} {pp}"
                forms["present_perfect"][slot] = forms["present_perfect"][slot] or perfect


def extract_forms(rows, word, pos, gender):
    forms, redirects = {}, defaultdict(set)
    cells = {tense: {} for tense in TENSES}
    nonfinite = defaultdict(list)
    auxiliaries = []
    for row in rows:
        noun = pos in {"noun", "proper noun"}
        if noun and any("invariable" in tags_of(row, s) for s in senses_of(row)):
            list_value(forms, "plural", word)
        for form, tags in attested_forms(row):
            if "auxiliary" in tags:
                if form in AUX_PRESENT and form not in auxiliaries:
                    auxiliaries.append(form)
                continue
            # "mi alzo" is found through "alzo": every clitic phrase would land in one oversized shard.
            key = form.rpartition(" ")[2].removeprefix("c'") if " " not in word else form
            if key != word:
                redirects[key].add(form_label(tags))
            if noun or pos == "adjective":
                if "plural" in tags:
                    if pos != "adjective" or "feminine" not in tags or "masculine" in tags:
                        list_value(forms, "plural", form)
                    if "feminine" in tags and (pos == "adjective" or gender != "f"):
                        list_value(forms, "plural_feminine", form)
                elif tags & {"feminine", "feminine-counterpart"} and form != word:
                    list_value(forms, "feminine", form)
                if pos == "adjective":
                    for degree in ("comparative", "superlative"):
                        if degree in tags:
                            list_value(forms, degree, form)
            if pos != "verb":
                continue
            quality = len(tags & MARKED)
            if "gerund" in tags:
                nonfinite["gerund"].append((quality, form))
            if {"past", "participle"} <= tags and not tags & {"feminine", "plural"}:
                nonfinite["past_participle"].append((quality, form))
            t, slot = tense_of(tags), person(tags)
            if t and slot is not None and (slot not in cells[t] or quality < cells[t][slot][0]):
                cells[t][slot] = (quality, form)
    if pos == "verb":
        for key, variants in nonfinite.items():
            best = min(rank for rank, _ in variants)
            for rank, form in variants:
                if rank == best:
                    list_value(forms, key, form)
        for tense, people in cells.items():
            forms[tense] = [people.get(i, (0, ""))[1] for i in range(6)]
        add_perfect(forms, word, auxiliaries)
    return forms, redirects


def make_homograph(word, pos, rows, eid, score):
    ranked = sorted(((row, sense) for row in rows for sense in senses_of(row)),
                    key=lambda pair: (bool(tags_of(*pair) & MARKED), bool(tags_of(*pair) & {"figurative", "figuratively"})))
    ipa = next((s["ipa"] for row in rows for s in row.get("sounds", []) if s.get("ipa")
                and not set(s.get("tags", [])) & (BAD | MARKED)), "")
    senses, genders, seen = [], set(), set()
    for row in rows:
        for template in row.get("head_templates", []):
            if template["name"] in {"it-noun", "it-proper noun"}:
                genders.update(GENDER_CODES.get(template["args"].get("1", "").removesuffix("-p"), ""))
    for row, sense in ranked:
        tags, en = tags_of(row, sense), gloss(sense)
        genders.update(tag[0] for tag in ("masculine", "feminine") if tag in tags)
        if en not in seen:
            seen.add(en)
            senses.append(pack_sense(sense, en, sorted({SENSE_TAGS[t] for t in tags if t in SENSE_TAGS})))
    gender = "".join(g for g in "mf" if g in genders) if pos in {"noun", "proper noun"} else ""
    forms, redirects = extract_forms(rows, word, pos, gender)
    entry = {"id": eid, "word": word, "pos": pos, "frequency": score, "ipa": ipa, "gender": gender,
             "forms": forms, "expressions": [], "senses": senses, "candidates": persian_candidates(rows)}
    add_row_relations(entry, rows)
    return entry, redirects


def make_entry(word, pos, rows, eid, score):
    groups = defaultdict(list)
    for row in rows:
        groups[row.get("etymology_number")].append(row)
    variants, redirects = [], defaultdict(set)
    for group in groups.values():
        entry, forms = make_homograph(word, pos, group, eid, score)
        variants.append(entry)
        for form, labels in forms.items():
            redirects[form].update(labels)
    if len(variants) == 1:
        return variants[0], redirects
    combined = variants[0] | {
        "senses": [sense for entry in variants for sense in entry["senses"]],
        "candidates": set().union(*(entry["candidates"] for entry in variants)),
        "gender": "".join(g for g in "mf" if any(g in entry["gender"] for entry in variants)),
        "homographs": variants,
    }
    return combined, redirects


def rank_dump(path, limit, proxy):
    if not proxy:
        from wordfreq import iter_wordlist, zipf_frequency
        frequency = {w: zipf_frequency(w, "it") for w in iter_wordlist("it")}
        source = "wordfreq 3.1.1 Italian"
    else:
        source = "Kaikki Italian example token counts (frequency proxy)"
    heads, evidence, edges = set(), Counter(), defaultdict(set)
    examples, seen_examples, inflections = Counter(), set(), defaultdict(set)
    for row in read_records(path):
        w, p = row["word"], POS[row["pos"]]
        key = w, p
        for target, label in explicit_links(row, p):
            if target != key:
                edges[key].add((target, label))
        valid = list(senses_of(row))
        if not valid:
            continue
        heads.add(key)
        if SINGLE.fullmatch(w):
            evidence[key] += len(valid)
            for form, tags in attested_forms(row):
                # The auxiliary cell names avere/essere; it says nothing about this verb.
                if form != w and "auxiliary" not in tags and (proxy or form in CORE or frequency.get(form.lower(), 0)):
                    inflections[key].add(form)
        if proxy:
            for sense in valid:
                for example in sense.get("examples", []):
                    example = spelling(example.get("text", ""))
                    if example and example not in seen_examples:
                        seen_examples.add(example)
                        examples.update(TOKENS.findall(example.lower()))
    if proxy:
        frequency = {w: 1 + log10(n) for w, n in examples.items()}

    def roots(key, trail=frozenset()):
        if key in heads:
            return {key}
        if key in trail:
            return set()
        return {root for target, _ in edges.get(key, ()) for root in roots(target, trail | {key})}

    score = defaultdict(float, {key: frequency.get(key[0].lower(), 0) for key in evidence})
    required = {w for w, _ in evidence if w in CORE}
    for key, forms in inflections.items():
        score[key] = max(score[key], max(frequency.get(f.lower(), 0) for f in forms))
        if forms & CORE:
            required.add(key[0])
    for (form, _), links in edges.items():
        n = frequency.get(form.lower(), 0)
        if n or form in CORE:
            for target, _ in links:
                for key in roots(target) & evidence.keys():
                    score[key] = max(score[key], n)
                    if form in CORE:
                        required.add(key[0])
    ranks = {}
    for key, count in evidence.items():
        w = key[0]
        rank = (-score[key], -frequency.get(w.lower(), 0), -count, w)
        if w not in ranks or rank < ranks[w]:
            ranks[w] = rank
    chosen = set(sorted(required, key=ranks.get)[:limit])
    chosen.update(sorted(ranks.keys() - chosen, key=ranks.get)[:limit - len(chosen)])
    return chosen, score, roots, edges, source, len(chosen & required), frequency


def lookups(pack, queries):
    """Look words up as the app does: when the spelling itself is unknown, drop an elided article."""
    for query, hits in check_lookups(pack, queries, prefer_exact=True):
        bare = spelling(query).rpartition("'")[2]
        if not hits and bare:
            hits = next(check_lookups(pack, [bare], prefer_exact=True))[1]
        yield query, hits


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dump", type=Path, default=DUMP)
    parser.add_argument("--out", type=Path, default=OUT)
    parser.add_argument("--limit", type=int, default=25_000)
    parser.add_argument("--frequency-proxy", action="store_true")
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--with-persian", action="store_true")
    action.add_argument("--lookup", nargs="+")
    a = parser.parse_args()
    if a.lookup:
        hits = list(lookups(a.out / "v2", a.lookup))
        for query, results in hits:
            print(f"{query}: {', '.join(f'{word} [{pos}]' for word, pos in results) or 'MISS'}")
        return not all(results for _, results in hits)
    db = a.out / "it_work.sqlite"
    if a.with_persian:
        apply_manual_persian(db, HERE / "data/it-fa-manual.tsv")
        index, sizes = export_persian(a.out, lang="it", sources=SOURCES)
        print(f"Exported {index['persian']:,} Persian senses in {len(sizes)} shards")
        return 0
    if a.limit < 1:
        parser.error("--limit must be positive")
    a.out.mkdir(parents=True, exist_ok=True)
    print("Ranking Italian headwords and resolving inflections…", flush=True)
    chosen, score, roots, edges, source, required, frequency = rank_dump(a.dump, a.limit, a.frequency_proxy)
    print(f"{source}; {len(chosen):,} selected spellings ({required:,} required)", flush=True)

    def common_records(path):
        for row in read_records(path):
            word = row["word"]
            if " " not in word or a.frequency_proxy or min(
                (frequency.get(t, 0) for t in TOKENS.findall(word.lower()) if t not in EXPRESSION_GLUE),
                default=9,
            ) >= (4.2 if row["pos"] in {"noun", "name"} else 3.5):
                yield row

    model = assemble(a.dump, chosen, score, roots, edges, read_records=common_records,
                     select_senses=senses_of, entry_for=make_entry, pos=POS, typing=None)
    entries = model["entries"]
    for entry in entries:
        x = entry["frequency"]
        entry["freq"] = band(x) if not a.frequency_proxy else band(x + 2.5) if x else 0
    redirects = [r for r in merged_redirects(model) if LETTERS.fullmatch(r[0])]
    rank = {(e["word"], e["pos"]): e["id"] for e in entries}
    redirects.sort(key=lambda r: (r[0], rank[r[1:3]]))
    counts = write_work_db(db, model, SOURCES)

    # Keep one stable sense sequence per spelling/POS in SQLite. On the wire
    # each etymology gets its own ID, forms and pronunciation.
    wire_entries = []
    next_id = len(entries) + 1
    for entry in entries:
        for i, variant in enumerate(entry.get("homographs", [entry])):
            wire_entries.append(variant | {"id": next_id if i else entry["id"], "freq": entry["freq"],
                                           "expressions": entry["expressions"]})
            next_id += bool(i)
    index, sizes = export(a.out, {"entries": wire_entries}, redirects, source, lang="it", sources=SOURCES)
    missing = [w for w, hits in lookups(a.out / "v2", sorted(CORE)) if not hits]
    report = {
        "frequency": source, "headwords": len(chosen), "required_headwords": required,
        "expressions": len({e["word"] for e in entries if " " in e["word"]}),
        "entries": index["entries"], "senses": sum(counts.values()), "work_status": counts,
        "persian_exported": index["persian"], "persian_candidates": sum(len(e["candidates"]) for e in entries),
        "redirect_forms": len(model["redirects"]), "redirect_targets": len(redirects),
        "shards": len(sizes), "shard_bytes": sum(sizes.values()),
        "index_bytes": (a.out / "v2/index.json").stat().st_size,
        "largest_shard": max(sizes.items(), key=lambda item: item[1], default=None),
        "sqlite_bytes": db.stat().st_size, "missing_common_words": missing,
        "nouns_without_gender": sum(e["pos"] == "noun" and not e["gender"] for e in wire_entries),
    }
    raw = json.dumps(report, ensure_ascii=False, indent=2)
    (a.out / "report.json").write_text(raw + "\n", encoding="utf-8")
    print(raw)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
