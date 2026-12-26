#!/usr/bin/env python3
"""Build the Russian v2 dictionary from a local English Wiktionary JSONL dump."""
import argparse
from collections import Counter, defaultdict
import json
from math import log10
from pathlib import Path
import re

from build_de_dictionary import (
    HERE, TOKENS, add_row_relations, apply_manual_persian, assemble, check_lookups,
    export, export_persian, gloss, pack_sense, persian_candidates, person, proper_topic,
    records, spelling, write_work_db,
)
from build_en_dictionary import POS as BASE_POS, TAG_MAP, band, merged_redirects

OUT = HERE / "out/ru"
DUMP = Path.home() / "git/zabankhan-dict-src/kaikki.org-dictionary-Russian.jsonl.gz"
SOURCES = ("English Wiktionary via Kaikki Russian dictionary (CC BY-SA 4.0; "
           "https://kaikki.org/dictionary/Russian/; entry revisions at "
           "https://en.wiktionary.org/wiki/<headword>#Russian)")
# Russian has no articles: "det" rows (этот, весь) merge with the pronoun rows.
POS = BASE_POS | {"det": "pronoun", "name": "proper noun", "adv_phrase": "phrase"}
QUERIES = """стол столы столами читать читаю прочитал прочитать идти иду шёл шел шла ходить ехать
человек люди людей ребёнок дети время времени друг друзья хороший хорошая лучше большой новый новую
новые мой моя моего этот эта этого он его ему она её ней они их мне меня себя что чего кто кого один
два двух замок мука ещё еще всё все елка ёлка спасибо здравствуйте пожалуйста привет заниматься
занимаюсь смотреть посмотри купить куплю говорить сказать скажи быть буду был есть нет можно нужно
день дня дней в на с к о из-за что-то кто-то во-первых""".split()
BAD = {"obsolete", "archaic", "misspelling", "proscribed", "historical"}
MARKED = {"dated", "rare", "uncommon", "nonstandard", "dialectal", "regional", "literary", "poetic", "vulgar"}
BAD_FORM = {"obsolete", "archaic", "dated", "misspelling", "proscribed", "alternative", "pronunciation-spelling",
            "romanization", "table-tags", "class", "inflection-template"}
SENSE_TAGS = TAG_MAP | {tag: tag for tag in ("reflexive", "impersonal")}
# Senses kept per homograph; verbs such as идти list dozens.
MAX_SENSES = 8
EXPRESSION_GLUE = set("а без бы в во да до же за и из к ко ли на не ни но о об от по под при с со у".split())
STRESS = str.maketrans("", "", "\u0300\u0301")
VOWELS = set("аеёиоуыэюя")
FOOTNOTE = re.compile(r"\([^)]*\)|[\^*¹²³⁴⁵△†]")
FORM_TEXT = re.compile(r"[а-яё\u0300\u0301]+(?:[ -]+[а-яё\u0300\u0301]+)*-?", re.IGNORECASE)
WORD = re.compile(r"-?[а-яё]+(?:[ ,-]+[а-яё]+)*[!?]?", re.IGNORECASE)
OLD = re.compile(r"[ѣіѳѵ]|ъ(?![а-яё\u0300\u0301])", re.IGNORECASE)
RARE_FORMS = {"обо́его"}  # listed before the everyday обо́их
CASES = ("nominative", "genitive", "dative", "accusative", "instrumental", "prepositional")
GENDERS = ("masculine", "neuter", "feminine")
CASE_CODES = {"instrumental": "ins", "prepositional": "prep"}
# Wiktionary repeats one table of all persons on every personal pronoun page.
# word: (nominative..prepositional, other forms)
PERSONAL = {
    "я": ("я меня́ мне меня́ мной мне", "мно́ю"),
    "ты": ("ты тебя́ тебе́ тебя́ тобо́й тебе́", "тобо́ю"),
    "он": ("он его́ ему́ его́ им нём", "него́ нему́ ним"),
    "оно": ("оно́ его́ ему́ его́ им нём", "него́ нему́ ним"),
    "она": ("она́ её ей её ей ней", "неё ней е́ю не́ю"),
    "мы": ("мы нас нам нас на́ми нас", ""),
    "вы": ("вы вас вам вас ва́ми вас", ""),
    "они": ("они́ их им их и́ми них", "них ним ни́ми"),
    "себя": ("- себя́ себе́ себя́ собо́й себе́", "собо́ю"),
}


def plain(value):
    """Headword and redirect spelling: no stress marks."""
    return spelling(value).translate(STRESS)


def fold(value):
    return plain(value).lower().replace("ё", "е")


def mark(value):
    """A form as stored in the pack: monosyllables carry no stress mark."""
    def one(match):
        token = match[0]
        return token.translate(STRESS) if sum(c in VOWELS for c in token.lower()) < 2 else token
    return re.sub(r"[^ -]+", one, value)


def clean(value):
    value = spelling(FOOTNOTE.sub("", value or ""))
    if not FORM_TEXT.fullmatch(value) or OLD.search(value):
        return ""
    return mark(value)


def head_of(row):
    return next((t.get("expansion", "") for t in row.get("head_templates", [])), "")


def head_info(row):
    """The grammar codes after the transliteration: 'стол • (stol) m inan (genitive …)' -> 'm inan'."""
    match = re.search(r" • \((?:[^()]|\([^()]*\))*\)([^()]*)", head_of(row))
    return match[1] if match else ""


def stressed_of(row, word):
    values = [f.get("form", "") for f in row.get("forms", []) if "canonical" in f.get("tags", [])]
    values.append(head_of(row).partition(" •")[0])
    for value in values:
        value = clean(value)
        if value and plain(value) == word and ("\u0301" in value or "ё" in value and sum(c in VOWELS for c in value) > 1):
            return value
    return ""


def table(row):
    """Current-orthography declension/conjugation cells."""
    for item in row.get("forms", []):
        tags = set(item.get("tags", []))
        if item.get("source") in {"declension", "conjugation", "inflection"} and not tags & BAD_FORM:
            if (form := clean(item.get("form", ""))) and form not in RARE_FORMS:
                yield form, tags


def read_records(path):
    for row in records(path, lang="ru", pos=POS):
        word = plain(row["word"])
        # Capitalised adjectives are possessives of first names (Колин).
        if not WORD.fullmatch(word) or OLD.search(word) or row["pos"] == "adj" and word[0].isupper() and "-" not in word:
            continue
        row = row | {"word": word}
        for field in ("derived", "related", "synonyms", "antonyms"):
            if field in row:
                row[field] = [x | {"word": plain(x["word"])} for x in row[field] if x.get("word")]
        for sense in row.get("senses", []):
            for field in ("synonyms", "antonyms"):
                if field in sense:
                    sense[field] = [x | {"word": plain(x["word"])} for x in sense[field] if x.get("word")]
        # весь: the only declension table of the pronoun sits on the adverb row.
        if word == "весь" and row["pos"] == "adv" and any(table(row)):
            row |= {"pos": "pron", "senses": [{"glosses": ["all, whole, entire"]}]}
        # Predicatives (можно, стыдно) are listed as adjectives that never inflect.
        if row["pos"] == "adj" and row.get("senses") and all("impersonal" in s.get("tags", []) for s in row["senses"]):
            row |= {"pos": "adv"}
        yield row


def tags_of(row, sense):
    return set(row.get("tags", [])) | set(sense.get("tags", []))


# Inflected-form pages without a form_of link: стал "began to", читаем "read (first-person …)".
INFINITIVE = re.compile(r"(?:ть|ти|чь)(?:ся|сь)?$")
PARTICIPLE_OF = re.compile(r"participle of ([а-яё\u0300\u0301]+)", re.IGNORECASE)


def senses_of(row):
    if row["pos"] == "verb" and " " not in row["word"] and not INFINITIVE.search(row["word"]):
        return
    for sense in row.get("senses", []):
        tags, text = tags_of(row, sense), gloss(sense)
        if not text or tags & BAD or "no-gloss" in tags or {"dated", "rare"} <= tags:
            continue
        if text.lower().startswith(("(obsolete)", "(archaic)")):
            continue
        if row["pos"] == "name" and not proper_topic(sense):
            continue
        form_of = tags & {"alt-of", "form-of"} or sense.get("form_of") or sense.get("alt_of")
        reflexive = row["pos"] == "verb" and row["word"].endswith(("ся", "сь")) and "passive" in tags
        if (not form_of or reflexive and "participle" not in tags
                or text.startswith(("female equivalent of ", "male equivalent of ")) and row["pos"] == "noun"):
            yield sense


def form_label(tags):
    number = "pl" if "plural" in tags else "sg" if "singular" in tags else ""
    gender = next((g[0] for g in GENDERS if g in tags), "")
    if "adverbial" in tags:
        return "gerund"
    if "participle" in tags:
        return "pp" if "past" in tags else "ppr" if "present" in tags else "part"
    for tag, code in (("comparative", "comp"), ("superlative", "sup"), ("infinitive", "inf")):
        if tag in tags:
            return code
    if "short-form" in tags:
        return "short." + ("pl" if number == "pl" else gender or "form")
    slot = person(tags)
    ending = "" if slot is None else f".{slot % 3 + 1}{'s' if slot < 3 else 'p'}"
    if "imperative" in tags:
        return "imp" + ending
    if "present" in tags or "future" in tags:
        return ("ind.pres" if "present" in tags else "ind.fut") + ending
    if "past" in tags:
        return "ind.past." + ("pl" if number == "pl" else gender or "form")
    case = next((CASE_CODES.get(c, c[:3]) for c in ("vocative", *CASES) if c in tags), "")
    if case:
        return ".".join(x for x in (case, "pl" if number == "pl" else gender or number) if x)
    return "form"


def explicit_links(row, pos):
    for sense in row.get("senses", []):
        tags = tags_of(row, sense)
        if tags & BAD:
            continue
        if row["pos"] == "verb" and not sense.get("form_of") and (match := PARTICIPLE_OF.search(gloss(sense))):
            yield (plain(match[1]), "verb"), "part"
        for field in ("form_of", "alt_of"):
            for item in sense.get(field, []):
                word = plain(item["word"])
                target = "verb" if "participle" in tags else pos
                yield (word, target), "alt" if field == "alt_of" else form_label(tags)


def is_participle(row):
    return row["pos"] == "verb" and any("participle" in tags_of(row, s) for s in row.get("senses", []))


def one_word(form, word):
    """Multi-word forms of a single word (бу́ду чита́ть) give no redirects."""
    return " " in word or " " not in form


def noun_info(rows):
    """gender, animacy, indeclinable from the head lines."""
    genders, animacy, indeclinable = set(), [], False
    for row in rows:
        info = head_info(row)
        codes = info.split()
        indeclinable |= "indeclinable" in head_of(row)
        for code, name in (("anim", "animate"), ("inan", "inanimate")):
            if code in codes and name not in animacy:
                animacy.append(name)
        # "pl" marks pluralia tantum, which have no gender to show.
        if "pl" not in codes:
            genders.update(c for c in codes if c in {"m", "f", "n", "mf"})
    if "mf" in genders or {"m", "f"} <= genders:
        gender = "mf"
    else:
        gender = next((g for g in "mfn" if g in genders), "")
    return gender, animacy[:1], indeclinable


def decline(rows, pos):
    """Case cells: [m, n, f, pl] for adjective tables, [sg, pl] for nouns, [form] otherwise."""
    cells = [(form, tags) for row in rows for form, tags in table(row)]
    cased = [(form, tags) for form, tags in cells
             if tags & set(CASES) and not tags & {"short-form", "vocative", "partitive", "locative"}]
    if not cased:
        return {}
    noun = pos in {"noun", "proper noun"}
    plural = sum("plural" in t for _, t in cased)
    # два has genders but no plural, сколько only a plural: both are one column.
    adjective = not noun and plural and any(t & set(GENDERS) for _, t in cased)
    width = 4 if adjective else 2 if noun or 0 < plural < len(cased) else 1
    out = {}
    for case in CASES:
        values = [""] * width
        for form, tags in cased:
            if case not in tags or (not noun and case == "accusative"
                                    and "animate" in tags and "inanimate" not in tags):
                continue
            if width == 4:
                slots = [i for i, g in enumerate(GENDERS) if g in tags] + ([3] if "plural" in tags else [])
            else:
                slots = [1 if width == 2 and "plural" in tags else 0]
            for slot in slots:
                values[slot] = values[slot] or form
        out[case] = values
    return out


def conjugate(rows):
    out, cells = {}, defaultdict(dict)
    lists = defaultdict(list)
    for row in rows:
        for form, tags in table(row):
            if "participle" in tags:
                lists["gerund" if "adverbial" in tags else "participles"].append(form)
            elif "infinitive" in tags:
                continue
            elif "imperative" in tags:
                cells["imperative"].setdefault(int("plural" in tags), form)
            elif "past" in tags:
                slot = 3 if "plural" in tags else next((i for g, i in (("masculine", 0), ("feminine", 1), ("neuter", 2)) if g in tags), None)
                if slot is not None:
                    cells["past"].setdefault(slot, form)
            elif tags & {"present", "future"} and person(tags) is not None:
                cells["present" if "present" in tags else "future"].setdefault(person(tags), form)
    for name, size in (("present", 6), ("future", 6), ("past", 4), ("imperative", 2)):
        if cells[name]:
            out[name] = [cells[name].get(i, "") for i in range(size)]
    out |= {name: list(dict.fromkeys(values)) for name, values in lists.items()}
    aspects, partners = set(), []
    for row in rows:
        info = head_info(row)
        aspects.update(name for code, name in (("impf", "imperfective"), ("pf", "perfective")) if code in info.split())
        for item in row.get("forms", []):
            tags = set(item.get("tags", []))
            if not item.get("source") and "canonical" not in tags and tags & {"imperfective", "perfective"}:
                if form := clean(item["form"]):
                    partners.append(form)
    if aspects:
        out["aspect"] = ["both" if len(aspects) == 2 else aspects.pop()]
    if partners:
        out["aspect_partner"] = list(dict.fromkeys(partners))
    return out


def extract_forms(rows, word, pos):
    """(forms, redirects, gender) of one homograph."""
    redirects = defaultdict(set)

    def redirect(form, label):
        key = plain(form)
        # е/ё and stress variants of the headword already resolve through normalization.
        if key != "-" and one_word(key, word) and fold(key) != fold(word):
            redirects[key].add(label)

    forms, gender = {}, ""
    stressed = next(filter(None, (stressed_of(row, word) for row in rows)), "")
    if stressed:
        forms["stressed"] = [stressed]
    personal = pos == "pronoun" and word in PERSONAL
    if pos in {"noun", "proper noun"}:
        gender, animacy, indeclinable = noun_info(rows)
        if animacy:
            forms["animacy"] = animacy
        if indeclinable:
            forms["indeclinable"] = ["indeclinable"]
        else:
            forms |= decline(rows, pos)
    elif personal:
        cases, others = PERSONAL[word]
        for case, form in zip(CASES, cases.split()):
            forms[case] = [form.replace("-", "")]
            redirect(form, CASE_CODES.get(case, case[:3]))
        for form in others.split():
            redirect(form, "form")
    elif pos == "verb":
        forms |= conjugate(rows)
    elif pos in {"adjective", "pronoun", "numeral"}:
        forms |= decline(rows, pos)
    if not personal:
        for row in rows:
            for form, tags in table(row):
                redirect(form, form_label(tags))
    if pos == "adjective":
        shorts = {}
        for row in rows:
            for form, tags in table(row):
                if "short-form" in tags:
                    slot = 3 if "plural" in tags else next((i for g, i in (("masculine", 0), ("neuter", 1), ("feminine", 2)) if g in tags), None)
                    if slot is not None:
                        shorts.setdefault(slot, form)
            for item in row.get("forms", []):
                tags = set(item.get("tags", []))
                for degree in ("comparative", "superlative"):
                    if degree in tags and not tags & BAD_FORM and (form := clean(item["form"])):
                        if form not in forms.setdefault(degree, []):
                            forms[degree].append(form)
                        redirect(form, form_label({degree}))
        if shorts:
            forms["short_forms"] = [shorts.get(i, "") for i in range(4)]
    return forms, redirects, gender


def make_homograph(word, pos, rows, eid, score):
    ranked = sorted(((row, sense) for row in rows for sense in senses_of(row)),
                    key=lambda pair: (bool(tags_of(*pair) & MARKED), bool(tags_of(*pair) & {"figuratively"})))
    ipa = next((s["ipa"] for row in rows for s in row.get("sounds", []) if s.get("ipa")
                and not set(s.get("tags", [])) & (BAD | MARKED)), "")
    senses, seen = [], set()
    for row, sense in ranked:
        tags, en = tags_of(row, sense), gloss(sense)
        if en not in seen and len(senses) < MAX_SENSES:
            seen.add(en)
            senses.append(pack_sense(sense, en, sorted({SENSE_TAGS[t] for t in tags if t in SENSE_TAGS})))
    forms, redirects, gender = extract_forms(rows, word, pos)
    entry = {"id": eid, "word": word, "pos": pos, "frequency": score, "ipa": ipa, "gender": gender,
             "forms": forms, "expressions": [], "senses": senses, "candidates": persian_candidates(rows)}
    add_row_relations(entry, rows)
    for sense in entry["senses"]:
        sense["syn"], sense["ant"] = [plain(w) for w in sense["syn"]], [plain(w) for w in sense["ant"]]
    return entry, redirects


def make_entry(word, pos, rows, eid, score):
    groups = defaultdict(list)
    for row in rows:
        groups[row.get("etymology_number"), stressed_of(row, word)].append(row)
    # A row without a stress mark (этот as determiner and pronoun) joins its etymology's other rows.
    for number, stressed in list(groups):
        twins = [key for key in groups if key[0] == number and key[1]]
        if not stressed and twins:
            groups[twins[0]] += groups.pop((number, stressed))
    variants, redirects = [], defaultdict(set)
    for group in groups.values():
        entry, forms = make_homograph(word, pos, group, eid, score)
        variants.append(entry)
        for form, labels in forms.items():
            redirects[form].update(labels)
    if len(variants) == 1:
        return variants[0], redirects
    genders = {v["gender"] for v in variants if v["gender"]}
    combined = variants[0] | {
        "senses": [sense for entry in variants for sense in entry["senses"]],
        "candidates": set().union(*(entry["candidates"] for entry in variants)),
        "gender": genders.pop() if len(genders) == 1 else variants[0]["gender"],
        "homographs": variants,
    }
    return combined, redirects


def assign(lemmas, frequency):
    """Sum each lemma's form frequencies; a shared form counts for one lemma only.

    lemmas: {word: set of folded forms}. The owner is the lemma spelled like the form,
    otherwise the one whose unshared forms are the most frequent.
    """
    owners = defaultdict(list)
    for word, forms in lemmas.items():
        for form in forms:
            owners[form].append(word)
    unshared = Counter()
    for form, words in owners.items():
        if len(words) == 1:
            unshared[words[0]] += frequency.get(form, 0)
    score = defaultdict(float)
    for form, words in owners.items():
        score[max(words, key=lambda w: (fold(w) == form, unshared[w], w))] += frequency.get(form, 0)
    return score, owners


def rank_dump(path, limit, frequency, estimate=lambda form: 0):
    heads, forms, edges = set(), defaultdict(set), defaultdict(set)
    aliases = defaultdict(set)  # (word, pos) -> attested spellings that redirect to it
    for row in read_records(path):
        word, pos = row["word"], POS[row["pos"]]
        key = word, pos
        links = [(t, label) for t, label in explicit_links(row, pos) if t != key]
        edges[key].update(links)
        if any(senses_of(row)):
            heads.add(key)
            forms[key].add(fold(word))
            if pos != "pronoun" or word not in PERSONAL:
                forms[key].update(fold(f) for f, _ in table(row) if one_word(f, word))
            else:
                forms[key].update(fold(f) for f in " ".join(PERSONAL[word]).split() if f != "-")
        elif links and is_participle(row):
            # The participle's own declension (прочи́танного) redirects to the verb too.
            for form, tags in table(row):
                surface = plain(form)
                if one_word(surface, word) and surface != word:
                    for target, label in links:
                        edges[surface, pos].add((target, label))
    edges = {key: links for key, links in edges.items() if links}

    def roots(key, trail=frozenset()):
        if key in heads:
            return {key}
        if key in trail:
            return set()
        return set().union(*(roots(target, trail | {key}) for target, _ in edges.get(key, ())))

    for (surface, pos), links in edges.items():
        for target, _ in links:
            for key in roots(target):
                aliases[key].add(fold(surface))
    lemmas = defaultdict(set)
    for key in heads:
        if " " not in key[0]:
            lemmas[key[0]] |= forms[key] | aliases[key]
    # wordfreq lists no hyphenated words (из-за, что-то, во-первых); estimate them from their parts.
    for form in set().union(*lemmas.values()):
        if "-" in form and form not in frequency:
            frequency[form] = estimate(form)
    total, owners = assign(lemmas, frequency)
    required = {w for query in QUERIES for w in owners.get(fold(query), ())}

    def ranking(word):
        return word not in required, -total[word], -frequency.get(fold(word), 0), word

    chosen = set(sorted(lemmas, key=ranking)[:limit])
    score = defaultdict(float, {key: total[key[0]] for key in heads if key[0] in total})
    return chosen, score, roots, edges, len(chosen & required)


def lookups(pack, queries):
    return check_lookups(pack, queries)


def build(dump, out, limit, frequency, source, estimate=lambda form: 0):
    out.mkdir(parents=True, exist_ok=True)
    print("Ranking Russian lemmas and resolving inflections…", flush=True)
    chosen, score, roots, edges, required = rank_dump(dump, limit, frequency, estimate)
    print(f"{source}; {len(chosen):,} selected spellings ({required:,} required)", flush=True)

    def common_records(path):
        for row in read_records(path):
            if " " not in row["word"] or min(
                (frequency.get(fold(t), 0) for t in TOKENS.findall(row["word"])
                 if t.lower() not in EXPRESSION_GLUE), default=1,
            ) >= 10 ** ((4.2 if row["pos"] in {"noun", "name"} else 3.5) - 9):
                yield row

    model = assemble(dump, chosen, score, roots, edges, read_records=common_records,
                     select_senses=senses_of, entry_for=make_entry, pos=POS, typing=None)
    entries = model["entries"]
    for entry in entries:
        x = entry["frequency"]
        entry["freq"] = band(log10(x) + 9) if x else 0
    redirects = [r for r in merged_redirects(model) if WORD.fullmatch(r[0]) and fold(r[0]) != fold(r[1])]
    rank = {(e["word"], e["pos"]): e["id"] for e in entries}
    redirects.sort(key=lambda r: (r[0], rank[r[1:3]]))
    db = out / "ru_work.sqlite"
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
    index, sizes = export(out, {"entries": wire_entries}, redirects, source, lang="ru", sources=SOURCES)
    missing = [w for w, hits in lookups(out / "v2", QUERIES) if not hits]
    report = {
        "frequency": source, "headwords": len(chosen), "required_headwords": required,
        "expressions": len({e["word"] for e in entries if " " in e["word"]}),
        "entries": index["entries"], "by_pos": dict(Counter(e["pos"] for e in wire_entries).most_common()),
        "senses": sum(counts.values()), "work_status": counts,
        "persian_exported": index["persian"], "persian_candidates": sum(len(e["candidates"]) for e in entries),
        "redirect_forms": len({r[0] for r in redirects}), "redirect_targets": len(redirects),
        "shards": len(sizes), "shard_bytes": sum(sizes.values()),
        "index_bytes": (out / "v2/index.json").stat().st_size,
        "largest_shard": max(sizes.items(), key=lambda item: item[1], default=None),
        "sqlite_bytes": db.stat().st_size, "missing_common_words": missing,
        "nouns_without_gender": sum(e["pos"] == "noun" and not e["gender"] for e in wire_entries),
    }
    raw = json.dumps(report, ensure_ascii=False, indent=2)
    (out / "report.json").write_text(raw + "\n", encoding="utf-8")
    print(raw)
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dump", type=Path, default=DUMP)
    parser.add_argument("--out", type=Path, default=OUT)
    parser.add_argument("--limit", type=int, default=25_000)
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--with-persian", action="store_true")
    action.add_argument("--lookup", nargs="+")
    a = parser.parse_args()
    if a.lookup:
        hits = list(lookups(a.out / "v2", a.lookup))
        for query, results in hits:
            print(f"{query}: {', '.join(f'{word} [{pos}]' for word, pos in results) or 'MISS'}")
        return not all(results for _, results in hits)
    if a.with_persian:
        apply_manual_persian(a.out / "ru_work.sqlite", HERE / "data/ru-fa-manual.tsv")
        index, sizes = export_persian(a.out, lang="ru", sources=SOURCES)
        print(f"Exported {index['persian']:,} Persian senses in {len(sizes)} shards")
        return 0
    if a.limit < 1:
        parser.error("--limit must be positive")
    from wordfreq import get_frequency_dict, word_frequency
    frequency = Counter()
    for word, value in get_frequency_dict("ru", "large").items():
        frequency[fold(word)] += value
    build(a.dump, a.out, a.limit, frequency, "wordfreq 3.1.1 Russian (large), summed over each lemma's forms",
          lambda form: word_frequency(form, "ru"))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
