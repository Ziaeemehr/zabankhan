#!/usr/bin/env python3
"""Build a Spanish v2 dictionary from English Wiktionary JSONL."""
import argparse
from collections import Counter, defaultdict
from functools import partial
import json
from math import log10
from pathlib import Path
import re

from build_de_dictionary import (
    HERE, TOKENS, add_row_relations, apply_manual_persian, assemble, check_lookups, clean_form, export, export_persian,
    gloss, list_value, pack_sense, persian_candidates, person, proper_topic, records, spelling,
    write_work_db,
)
from build_en_dictionary import BAD_FORM_TAGS, POS as BASE_POS, TAG_MAP, band, merged_redirects

OUT = HERE / "out/es"
DUMP = Path.home() / "git/zabankhan-dict-src/kaikki.org-dictionary-Spanish.jsonl.gz"
SOURCES = ("English Wiktionary via Kaikki Spanish dictionary (CC BY-SA 4.0; "
           "https://kaikki.org/dictionary/Spanish/; entry revisions at "
           "https://en.wiktionary.org/wiki/<headword>#Spanish)")
POS = BASE_POS | {"article": "article", "name": "proper noun", "adv_phrase": "phrase"}
read_records = partial(records, lang="es", pos=POS)
QUERIES = "casa casas agua profesora fue hablé dímelo levantarse niño año ano ser estar por para vino como guapísimo buen gran".split()
CORE = set(QUERIES) | set("""
a al algo alguien allí allá aquí antes ahora ayer bien bajo cada casi cerca cómo cosa contra cuando
cuándo cuánto cual cuál de del desde desear decir dejar después día donde dónde dos durante él el
ella ellos en encima entre ese este eso esto fácil fuera grande gracias guapo gustar hablar haber
hacer hasta hola hoy ir irse junto la las le lejos les llamar llegar lo los luego luz mal mañana
mano más mayor me mejor menos mientras mismo mi mucho mujer muy nada nadie ni niña no nombre nos
nosotros nunca o ojo os otro padre pan parecer parte país pasar pedir pensar peor pequeño pero
persona poco poder poner porque porqué profesor pues qué que querer quien quién saber salir se
según sí si siempre sin sino sobre sol solo su también tan tanto tarde te tener ti tiempo todo
tomar trabajar traer tres tú tu moto bici último un una uno usar usted ustedes valer vamos venir ver vez
vida vivir vosotros vos y ya yo
""".split())
# Wiktionary gives these nouns the wrong gender; for moto a rare second noun would turn "la moto" into "el/la moto".
GENDER_FIXES = {word: gender for gender, words in {
    "m": ("trabajo emocional|salón de la fama|núcleo familiar|paro de mano|paro de manos|paseo de comida|auto bomba|"
          "cuatro cuartos|once metros|potencial de acción|tincho"),
    "f": ("moto|moto de agua|ciudad hermana|sal de mesa|sala de lectura|boca de incendio|nueva canción|"
          "planificación familiar|zona de amigos|galería de tiro|libertad de asociación|cuota de mercado|fruta china|"
          "pista de hielo|estación de metro|estación de radio|baja médica|lanza larga|moto de nieve|van|demo|volea|"
          "autopartes|pole|recortada"),
}.items() for word in words.split("|")}
BAD = {"obsolete", "archaic", "misspelling", "proscribed", "historical"}
FORM_BAD = (BAD_FORM_TAGS - {"rare", "alternative", "dialectal", "nonstandard"}) | BAD | {
    "canonical", "standard", "diminutive", "augmentative", "includes-article", "error-lua-exec",
}
MARKED = {"dated", "rare", "uncommon", "nonstandard", "dialectal", "regional", "vulgar", "slang"}
SENSE_TAGS = TAG_MAP | {tag: tag for tag in ("reflexive", "impersonal", "auxiliary")}
REGIONS = set("""
Spain Mexico Argentina Peru Colombia Chile Uruguay Paraguay Venezuela Ecuador Bolivia Brazil
Cuba Puerto-Rico Dominican-Republic Costa-Rica Honduras El-Salvador Guatemala Nicaragua Panama
Belize Philippines Equatorial-Guinea United-States New-Mexico Latin-America Central-America
South-America Caribbean Rioplatense Southern-Cone Andalusia Canary-Islands Asturias Galicia
Catalonia Aragon Murcia Valencia Navarre Basque-Country Castile León Extremadura Cantabria
""".split())
TENSES = ("present", "preterite", "imperfect", "future", "conditional", "present_perfect",
          "subjunctive_present", "subjunctive_imperfect", "subjunctive_imperfect_se", "imperative")
HABER_PRESENT = ("he", "has", "ha", "hemos", "habéis", "han")


def tags_of(row, sense):
    return set(row.get("tags", [])) | set(sense.get("tags", []))


def is_current(tags, sense):
    return not tags & BAD and not gloss(sense).lower().startswith(("(obsolete)", "(archaic)"))


def explains_itself(row, tags, text):
    """A form row that also gives the meaning ("clipping of motocicleta; motorcycle") is an entry, not only a redirect."""
    if row["pos"] == "pron":
        return bool(re.search(r"[:;]\s*\S", text))
    return "abbreviation" in tags and bool(re.search(r"[:;,]\s*\S", text))


def senses_of(row):
    for sense in row.get("senses", []):
        tags = tags_of(row, sense)
        if not is_current(tags, sense) or "no-gloss" in tags or not gloss(sense):
            continue
        if row["pos"] == "name" and not proper_topic(sense):
            continue
        is_form = tags & {"form-of", "alt-of"} or sense.get("form_of") or sense.get("alt_of")
        if (row["word"], row["pos"]) == ("su", "det") and "apocopic" in tags:
            yield sense | {"glosses": ["his, her, its, their; your (formal)"]}
        elif not is_form or row["pos"] == "contraction" or explains_itself(row, tags, gloss(sense)):
            yield sense


def regions_of(item, tags):
    explicit = {tag.replace("-", " ") for tag in tags & REGIONS}
    if explicit:
        return explicit
    # Wiktionary adds regional categories for labels outside the common tag set.
    return {name.removesuffix(" Spanish") for c in item.get("categories", [])
            if (name := c["name"]).endswith(" Spanish") and not name.startswith("Spanish ")}


def sense_order(row, sense):
    tags = tags_of(row, sense)
    regions = regions_of(sense, tags)
    return (bool(regions and not regions & {"Spain", "Peninsular"}),
            bool(tags & MARKED), bool(tags & {"figuratively", "figurative"}))


def tense_of(tags):
    if "imperative" in tags:
        return "imperative"
    if tags & {"infinitive", "gerund", "participle"}:
        return ""
    if "subjunctive" in tags:
        if "imperfect-se" in tags:
            return "subjunctive_imperfect_se"
        return next(("subjunctive_" + t for t in ("present", "imperfect", "future") if t in tags), "")
    return next((t for t in TENSES[:5] if t in tags), "")


def form_label(tags):
    tense = tense_of(tags)
    if tense:
        slot = person(tags)
        code = tense if slot is None else f"{tense}.{slot % 3 + 1}{'s' if slot < 3 else 'p'}"
        if tags & {"vos-form", "with-vos"}:
            code += ".vos"
        if "combined-form" in tags:
            code += ".clitic"
        return code
    if "participle" in tags:
        return "pp"
    if "infinitive" in tags:
        return "inf.refl" if "reflexive" in tags else "inf"
    for tag in ("apocopic", "gerund", "superlative", "comparative", "alternative"):
        if tag in tags:
            return tag
    return ".".join(short for tag, short in (("feminine", "f"), ("plural", "pl"))
                    if tag in tags) or "form"


def explicit_links(row, pos):
    for sense in row.get("senses", []):
        tags = tags_of(row, sense)
        if not is_current(tags, sense):
            continue
        for field in ("form_of", "alt_of"):
            if field == "alt_of" and pos == "contraction":
                continue
            for item in sense.get(field, []):
                word = spelling(item["word"])
                # Some enclitic rows put the full target description in form_of.
                if pos == "verb":
                    word = word.partition(" combined with ")[0]
                target_pos = "verb" if pos == "adjective" and "participle" in tags else pos
                yield (word, target_pos), "alt" if field == "alt_of" else form_label(tags)


def attested_forms(row):
    for item in row.get("forms", []):
        parsed = clean_form(item, bad_tags=FORM_BAD)
        if (parsed and not parsed[0].startswith("before a noun ")
                and (" " not in row["word"] or " " in parsed[0])):
            yield parsed


def extract_forms(rows, word, pos, gender):
    forms, redirects = {}, defaultdict(set)
    cells = {tense: {} for tense in TENSES}
    participles, gerunds = [], []
    for row in rows:
        for form, tags in attested_forms(row):
            if form != word:
                redirects[form].add(form_label(tags))
            if pos in {"noun", "proper noun", "adjective"}:
                if "plural" in tags and not (gender == "m" and "feminine" in tags):
                    list_value(forms, "plural", form)
                if tags & {"feminine", "feminine-counterpart"} and "plural" not in tags and form != word:
                    list_value(forms, "feminine", form)
                if pos == "adjective":
                    for degree in ("comparative", "superlative"):
                        if degree in tags:
                            list_value(forms, degree, form)
            if pos != "verb" or "combined-form" in tags or " " in form:
                continue
            if {"past", "participle"} <= tags and not tags & {"feminine", "plural"}:
                participles.append(((False, len(tags & MARKED)), form))
            if "gerund" in tags and person(tags) is None:
                gerunds.append(((form.endswith("se"), len(tags & MARKED)), form))
            tense, slot = tense_of(tags), person(tags)
            if tense not in cells or slot is None or tags & {"vos-form", "with-vos", "negative"}:
                continue
            # The dump puts the plain paradigm first. Prefer Spain over other
            # regional variants, and keep source order on ties.
            quality = (bool(tags & (REGIONS - {"Spain"})) and "Spain" not in tags, len(tags & MARKED))
            if slot not in cells[tense] or quality < cells[tense][slot][0]:
                cells[tense][slot] = quality, form
    if pos == "verb":
        for key, variants in (("gerund", gerunds), ("past_participle", participles)):
            if variants:
                best = min(rank for rank, _ in variants)
                for rank, form in variants:
                    if rank == best:
                        list_value(forms, key, form)
        for tense, people in cells.items():
            forms[tense] = [people[i][1] if i in people else "" for i in range(6)]
        for i, aux in enumerate(HABER_PRESENT):
            if not any(forms[t][i] for t in TENSES if t != "present_perfect"):
                continue  # preserve defective and impersonal paradigms
            for participle in forms.get("past_participle", []):
                perfect = f"{aux} {participle}"
                if not forms["present_perfect"][i]:
                    forms["present_perfect"][i] = perfect
                redirects[perfect].add("present_perfect")
    return forms, redirects


def make_entry(word, pos, rows, eid, score):
    ranked = sorted(((row, sense) for row in rows for sense in senses_of(row)),
                    key=lambda pair: sense_order(*pair))
    ipa = ""
    sounds = [sound for row in rows for sound in row.get("sounds", []) if sound.get("ipa")
              and not set(sound.get("tags", [])) & BAD]
    if sounds:
        ipa = min(sounds, key=lambda s: ("Spain" not in s.get("tags", []),
                                        bool(set(s.get("tags", [])) & REGIONS)))["ipa"]
    senses, genders, seen = [], set(), set()
    if pos in {"noun", "proper noun"}:
        for row in rows:
            for template in row.get("head_templates", []):
                if template["name"] == "es-noun":
                    code = template["args"].get("1", "").removesuffix("-p")
                    genders.update({"masculine", "feminine"} if code in {"mf", "mfequiv"}
                                   else {"masculine"} if code == "m" else {"feminine"} if code == "f" else set())
    for row, sense in ranked:
        tags = tags_of(row, sense)
        genders.update(tags & {"masculine", "feminine"})
        regions = regions_of(sense, tags)
        en = gloss(sense)
        key = en, frozenset(regions)
        if key not in seen:
            seen.add(key)
            senses.append(pack_sense(sense, en, sorted(regions | {SENSE_TAGS[t] for t in tags if t in SENSE_TAGS})))
    gender = "".join(g[0] for g in ("masculine", "feminine") if g in genders) if pos in {
        "noun", "proper noun"} else ""
    if pos == "noun":
        gender = GENDER_FIXES.get(word, gender)
    forms, redirects = extract_forms(rows, word, pos, gender)
    entry = {"id": eid, "word": word, "pos": pos, "frequency": score, "ipa": ipa, "gender": gender,
             "forms": forms, "expressions": [], "senses": senses, "candidates": persian_candidates(rows)}
    add_row_relations(entry, rows)
    return entry, redirects


def word_frequency(proxy):
    if not proxy:
        try:
            from wordfreq import iter_wordlist, zipf_frequency
        except ImportError:
            pass
        else:
            return {w: zipf_frequency(w, "es") for w in iter_wordlist("es")}, "wordfreq 3.1.1 Spanish"
    return {}, "Kaikki Spanish example token counts (frequency proxy)"


def rank_dump(path, limit, proxy=False):
    frequency, source = word_frequency(proxy)
    use_proxy = not source.startswith("wordfreq")
    evidence, examples = Counter(), Counter()
    seen_examples, heads = set(), set()
    edges = defaultdict(set)
    for row in read_records(path):
        w, p = spelling(row["word"]), POS[row["pos"]]
        key = w, p
        for target, label in explicit_links(row, p):
            if target != key:
                edges[key].add((target, label))
        valid = list(senses_of(row))
        if not valid:
            continue
        heads.add(key)
        if TOKENS.fullmatch(w):
            evidence[key] += len(valid)
        if use_proxy:
            for s in valid:
                for ex in s.get("examples", []):
                    t = spelling(ex.get("text", ""))
                    if t and t not in seen_examples:
                        seen_examples.add(t)
                        examples.update(TOKENS.findall(t.lower()))
    if use_proxy:
        frequency = {w: 1 + log10(n) for w, n in examples.items()}

    def roots(key, trail=frozenset()):
        if key in trail:
            return set()
        if key in heads:
            return {key}
        return {root for target, _ in edges.get(key, ()) for root in roots(target, trail | {key})}

    score = defaultdict(float, {k: frequency.get(k[0].lower(), 0) for k in evidence})
    required = {w for w, _ in evidence if w in CORE}
    for key in edges:
        w, _ = key
        n = frequency.get(w.lower(), 0)
        if n or w in CORE:
            for root in roots(key) | {r for target, _ in edges[key] for r in roots(target)}:
                if root in evidence:
                    score[root] = max(score[root], n)
                    if w in CORE:
                        required.add(root[0])

    # The conjugation tables attest forms that have no separate Wiktionary page.
    # Scan them after collecting counts to avoid storing every unused form.
    for row in read_records(path):
        w, p = spelling(row["word"]), POS[row["pos"]]
        key = w, p
        if key not in evidence or not row.get("forms") or not any(senses_of(row)):
            continue
        for form, tags in attested_forms(row):
            if " " not in form:
                score[key] = max(score[key], frequency.get(form.lower(), 0))
            if form in CORE:
                required.add(w)

    ranks = {}
    for key in evidence:
        w, _ = key
        rank = (-score[key], -frequency.get(w.lower(), 0), -evidence[key], w)
        if w not in ranks or rank < ranks[w]:
            ranks[w] = rank
    chosen = set(required)
    chosen.update(sorted(ranks.keys() - chosen, key=ranks.get)[:max(0, limit - len(chosen))])
    return chosen, score, roots, edges, source, len(required)


EXPRESSION_GLUE = set("de la el los las un una a en y o con por para que se no su al del lo es sin".split())


def common_expression(word, pos, frequency):
    """Every content word must be common. Noun terms get a stricter limit, which drops technical ones ("chacal dorado")."""
    weakest = min((frequency.get(t, 0) for t in TOKENS.findall(word.lower()) if t not in EXPRESSION_GLUE), default=9)
    return weakest >= (4.2 if pos in ("noun", "proper noun") else 3.5)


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
        hits = dict(check_lookups(a.out / "v2", a.lookup))
        for query, results in hits.items():
            print(f"{query}: {', '.join(f'{word} [{pos}]' for word, pos in results) or 'MISS'}")
        return not all(hits.values())
    if a.with_persian:
        apply_manual_persian(a.out / "es_work.sqlite", HERE / "data/es-fa-manual.tsv")
        index, sizes = export_persian(a.out, lang="es", sources=SOURCES)
        print(f"Exported {index['persian']:,} Persian senses in {len(sizes)} shards")
        return 0
    if a.limit < 1:
        parser.error("--limit must be positive")
    a.out.mkdir(parents=True, exist_ok=True)
    print("Ranking Spanish headwords and resolving inflections…", flush=True)
    chosen, score, roots, edges, source, required = rank_dump(a.dump, a.limit, a.frequency_proxy)
    print(f"{source}; {len(chosen):,} selected spellings ({required:,} required)", flush=True)
    records = read_records
    if source.startswith("wordfreq"):
        frequency, _ = word_frequency(False)

        def records(path):
            return (r for r in read_records(path)
                    if " " not in spelling(r["word"]) or common_expression(spelling(r["word"]), POS[r["pos"]], frequency))
    model = assemble(a.dump, chosen, score, roots, edges, read_records=records,
                     select_senses=senses_of, entry_for=make_entry, pos=POS, typing=None)
    entries = model["entries"]
    for entry in entries:
        x = entry["frequency"]
        entry["freq"] = band(x) if source.startswith("wordfreq") else band(x + 2.5) if x else 0
    redirects = merged_redirects(model)
    rank = {(e["word"], e["pos"]): e["id"] for e in entries}
    redirects.sort(key=lambda r: (r[0], rank[r[1:3]]))
    db = a.out / "es_work.sqlite"
    counts = write_work_db(db, model, SOURCES)
    index, sizes = export(a.out, model, redirects, source, lang="es", sources=SOURCES)
    missing = [w for w, hits in check_lookups(a.out / "v2", sorted(CORE)) if not hits]
    report = {
        "frequency": source, "headwords": len(chosen), "required_headwords": required,
        "expressions": len({e["word"] for e in entries if " " in e["word"]}),
        "entries": len(entries), "senses": sum(counts.values()), "work_status": counts,
        "persian_exported": index["persian"], "persian_candidates": sum(len(e["candidates"]) for e in entries),
        "redirect_forms": len(model["redirects"]), "redirect_targets": len(redirects),
        "shards": len(sizes), "shard_bytes": sum(sizes.values()),
        "index_bytes": (a.out / "v2/index.json").stat().st_size,
        "largest_shard": max(sizes.items(), key=lambda item: item[1]),
        "sqlite_bytes": db.stat().st_size, "missing_common_words": missing,
        "nouns_without_gender": sum(e["pos"] == "noun" and not e["gender"] for e in entries),
    }
    raw = json.dumps(report, ensure_ascii=False, indent=2)
    (a.out / "report.json").write_text(raw + "\n", encoding="utf-8")
    print(raw)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
