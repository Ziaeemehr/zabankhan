#!/usr/bin/env python3
"""Build a case-preserving German v2 dictionary from English Wiktionary JSONL."""
import argparse
from collections import Counter, defaultdict
from contextlib import closing
import gzip
import json
from math import log10
from pathlib import Path
import re
import sqlite3
from tempfile import TemporaryDirectory
import time
import unicodedata

from assemble_en_pack import load_fa
from build_en_dictionary import (
    BAD_FORM_TAGS, POS as EN_POS, TAG_MAP, band, build_shards, clean_fa, dumps,
    merged_redirects, v2_payload,
)

HERE = Path(__file__).resolve().parent
OUT = HERE / "out/de"
DUMP = Path.home() / "git/zabankhan-dict-src/kaikki.org-dictionary-German.jsonl.gz"
DRAFTS = Path.home() / "git/zl-wt-german/drafts/de/grammar"
SOURCES = ("English Wiktionary via Kaikki German dictionary (CC BY-SA 4.0; "
           "https://kaikki.org/dictionary/German/; entry revisions at "
           "https://en.wiktionary.org/wiki/<headword>#German)")
POS = EN_POS | {"article": "article", "name": "proper noun", "postp": "postposition",
                "circumpos": "circumposition"}
FUNCTION = {"article", "pronoun", "preposition", "postposition", "circumposition",
            "conjunction", "particle", "contraction"}
CORE = set("Haus Häuser ging aufgestanden anzurufen besser den Straße Strasse Mädchen schönen Äpfel isst Essen essen Sie sie sein haben werden können müssen sollen wollen dürfen mögen".split())
LEARNER_CORE = frozenset((HERE / "data/de-learner-core.txt").read_text(encoding="utf-8").split())
BAD = {"obsolete", "archaic", "dialectal", "Swiss-German", "misspelling", "proscribed"}
AGENT_GLOSS = re.compile(r"^agent noun of [^;,:]+[;,:]\s*")
FORM_BAD = (BAD_FORM_TAGS - {"rare", "alternative"}) | BAD | {"error-lua-exec", "auxiliary", "diminutive",
            "augmentative", "feminine-counterpart", "masculine-counterpart"}
TOKENS = re.compile(r"[^\W\d_]+(?:[-'][^\W\d_]+)*", re.UNICODE)
TYPING = str.maketrans({"ä": "ae", "ö": "oe", "ü": "ue", "ß": "ss",
                       "Ä": "Ae", "Ö": "Oe", "Ü": "Ue", "ẞ": "SS"})
# The v2 Kotlin reader folds this explicit accent set, and retains ß.
ACCENTS = str.maketrans({c: run[0] for run in (
    "aàáâãäåāăąǎ", "cçćĉċč", "dď", "eèéêëēĕėęě", "gĝğġģ", "hĥ", "iìíîïĩīĭįǐ",
    "jĵ", "kķ", "lĺļľ", "nñńņň", "oòóôõöōŏőǒ", "rŕŗř", "sśŝşš", "tţť",
    "uùúûüũūŭůűųǔ", "wŵẁẃẅ", "yýÿŷ", "zźżž") for c in run[1:]})
GENDERS = {"masculine": "m", "feminine": "f", "neuter": "n", "plural-only": "p"}
PERSON = ("first-person", "second-person", "third-person")
CASES = ("nominative", "accusative", "dative", "genitive")
TENSES = {"present": "present", "preterite": "preterite", "perfect": "perfect",
          "pluperfect": "pluperfect", "future-i": "future", "future-ii": "future_ii"}


def spelling(value):
    return unicodedata.normalize("NFC", " ".join(value.replace("’", "'").split()))


def app_normalize(value):
    # Russian: ё is typed as е, while й stays й even when it arrives decomposed.
    value = value.lower().replace("и\u0306", "й").replace("ё", "е")
    return " ".join("".join(c for c in value.translate(ACCENTS).replace("’", "'")
                            if unicodedata.category(c) not in {"Mn", "Mc", "Me"}).split())


# Shard file names stay ASCII; the app maps Cyrillic the same way.
CYRILLIC = str.maketrans("абвгдежзийклмнопрстуфхцчшщъыьэюя",
                         "abvgdejziyklmnoprstufhcqww_y_eua")


def shard_key(value, width=2):
    token = app_normalize(value).partition(" ")[0].translate(CYRILLIC)
    # Kotlin take() counts UTF-16 code units.
    ascii_key = "".join(c if "a" <= c <= "z" else "_" * (1 + (ord(c) > 0xffff)) for c in token)
    return ascii_key[:width].ljust(width, "_")


def records(path, *, lang="de", pos=POS):
    with gzip.open(path, "rb") as stream:
        for i, line in enumerate(stream, 1):
            try:
                entry = json.loads(line)
            except ValueError as exc:
                raise ValueError(f"{path}:{i}: invalid JSON") from exc
            if entry.get("lang_code") == lang and entry.get("pos") in pos and entry.get("word"):
                yield entry


def gloss(sense):
    return AGENT_GLOSS.sub("", " ".join(sense.get("glosses", [])).strip())


def sense_tags(sense):
    tags = set(sense.get("tags", []))
    # Two declension heads (März: strong, and an obsolete weak one) mark the whole sense obsolete.
    return tags - {"obsolete"} if {"strong", "weak"} <= tags else tags


def is_agent(sense):
    """'agent noun of fahren; driver' is a word of its own, not a form of fahren."""
    return "agent" in sense.get("tags", []) and bool(AGENT_GLOSS.match(" ".join(sense.get("glosses", []))))


def has_own_meaning(record, sense):
    """Marked as a form of another word but a learner's main sense: legen (causative of liegen: to lay) or
    mir (dative of ich: me). Plain inflection rows ("accusative of X") stay links only."""
    if sense.get("alt_of"):
        return False
    return ("causative" in sense.get("tags", []) or record["pos"] == "pron"
            and bool(re.match(r"(?!inflection)[^:;]* of [^:;]*[:;]\s*\S", gloss(sense), re.IGNORECASE)))


def proper_topic(sense):
    for category in sense.get("categories", []):
        name = category["name"]
        if (name in {"Countries", "Languages", "Demonyms", "Nationalities"}
                or name.startswith(("Countries in ", "Languages of ", "Demonyms for "))
                or "Countries" in category.get("parents", [])):
            return True
    return False


def senses_of(record):
    senses = record.get("senses", [])
    entry_tags = set(record.get("tags", []))
    allowed_name = (record["word"] in LEARNER_CORE or any(proper_topic(s) for s in senses)
                    or proper_topic(record))
    for sense in senses:
        tags = entry_tags | sense_tags(sense)
        if (record["pos"] == "name" or "proper-noun" in tags) and not allowed_name:
            continue
        # A contraction gloss explains both constituents; alt_of lists only the first.
        is_contraction = record["pos"] == "contraction" and "contraction" in tags
        is_form = (tags & {"form-of", "alt-of"} or sense.get("form_of") or sense.get("alt_of")) and not is_agent(sense) and not has_own_meaning(record, sense)
        if gloss(sense).startswith("(obsolete)"):  # not always tagged, e.g. ihn
            continue
        if not tags & (BAD | {"no-gloss"}) and (is_contraction or not is_form) and gloss(sense):
            yield sense


def explicit_links(record):
    for sense in record.get("senses", []):
        tags = sense_tags(sense)
        if not tags & BAD and not is_agent(sense):
            for field in (("form_of",) if record["pos"] == "contraction" else ("form_of", "alt_of")):
                for target in sense.get(field, []):
                    yield spelling(target["word"]), "alt" if field == "alt_of" else label(tags)


def person(tags):
    for i, name in enumerate(PERSON):
        if name in tags:
            if "singular" in tags:
                return i
            if "plural" in tags:
                return i + 3
    return None


def tense(tags):
    for tag in ("subjunctive-i", "subjunctive-ii", "imperative"):
        if tag in tags:
            return tag.replace("-", "_")
    for tag, key in TENSES.items():
        if tag in tags:
            return ("subjunctive_" if "subjunctive" in tags else "") + key
    if "past" in tags:
        return "subjunctive_ii" if "subjunctive" in tags else "preterite"
    return ""


def label(tags):
    if "participle" in tags:
        return "pp" if "past" in tags else "ppr" if "present" in tags else "form"
    for tag, result in (("alternative", "alt"), ("infinitive-zu", "inf.zu"),
                        ("infinitive", "inf"), ("comparative", "comp"),
                        ("superlative", "sup")):
        if tag in tags:
            return result
    t = tense(tags)
    slot = person(tags)
    if t:
        code = {"present": "ind.pres", "preterite": "ind.past", "imperative": "imp",
                "subjunctive_i": "subj.i", "subjunctive_ii": "subj.ii"}.get(t, t)
        return code + (("." + str(slot % 3 + 1) + ("s" if slot < 3 else "p"))
                       if slot is not None else "")
    return ".".join(code for tag, code in (
        ("nominative", "nom"), ("accusative", "acc"), ("dative", "dat"), ("genitive", "gen"),
        ("masculine", "m"), ("feminine", "f"), ("neuter", "n"),
        ("singular", "sg"), ("plural", "pl")) if tag in tags) or "form"


def clean_form(item, *, bad_tags=FORM_BAD):
    form = spelling(item.get("form", ""))
    tags = set(item.get("tags", []))
    if (form and form[0].isalpha() and not tags & bad_tags
            and not any(c in form for c in "\n,;<>[]{}()/")):
        return form, tags
    return None


def list_value(forms, key, value):
    values = forms.setdefault(key, [])
    if value not in values:
        values.append(value)


def extract_forms(rows, word, pos):
    forms, redirects = {}, defaultdict(set)
    cells = defaultdict(dict)
    separable = False
    for row in rows:
        for item in row.get("forms", []):
            tags = set(item.get("tags", []))
            raw = item.get("form", "")
            if pos == "verb" and "auxiliary" in tags and not tags & BAD:
                # The head template can also spell this out as "haben or sein".
                for aux in re.findall(r"\b(?:haben|sein)\b", raw):
                    list_value(forms, "auxiliary", aux)
            parsed = clean_form(item)
            if not parsed:
                continue
            form, tags = parsed
            # Wiktionary embeds the entire personal-pronoun paradigm on each
            # pronoun page. Explicit form-of rows identify the real targets.
            if pos == "pronoun" and item.get("source") == "declension" and "personal" in tags:
                continue
            if pos in {"noun", "proper noun"}:
                if "includes-article" not in tags:
                    if "genitive" in tags and "plural" not in tags and "with-article" not in tags:
                        list_value(forms, "genitive", form)
                    if "plural" in tags and (not (tags & set(CASES)) or "nominative" in tags):
                        list_value(forms, "plural", form)
            if pos in {"adjective", "adverb"} and not item.get("source"):
                for degree in ("comparative", "superlative"):
                    if degree in tags:
                        list_value(forms, degree, form)
            if pos == "verb":
                if "infinitive" in tags and "multiword-construction" not in tags:
                    list_value(forms, "zu_infinitive" if "infinitive-zu" in tags else "infinitive", form)
                if "participle" in tags and "multiword-construction" not in tags:
                    if "past" in tags:
                        list_value(forms, "past_participle", form)
                    if "present" in tags:
                        list_value(forms, "present_participle", form)
                t, slot = tense(tags), person(tags)
                if (t in {"present", "preterite"} and " " in form
                        and not tags & {"multiword-construction", "subordinate-clause", "participle", "infinitive"}):
                    particle = form.split()[-1]
                    separable |= particle != "sich" and word.split()[-1].startswith(particle)
                if t and slot is not None and not tags & {"participle", "infinitive"}:
                    if t == "present" and slot == 2 and "subordinate-clause" not in tags:
                        list_value(forms, "third_person", form)
                    if t == "preterite" and slot == 2 and "subordinate-clause" not in tags:
                        list_value(forms, "past", form)
                    if "subordinate-clause" in tags:
                        t += "_subordinate"
                    # Prefer an unmarked form and preserve source order on ties.
                    score = len(tags & {"rare", "uncommon", "nonstandard", "dated", "regional"})
                    if slot not in cells[t] or score < cells[t][slot][0]:
                        cells[t][slot] = (score, form)
                elif t == "preterite" and not item.get("source") and not tags & {"participle", "infinitive"}:
                    list_value(forms, "past", form)
            if form != word:
                redirects[form].add(label(tags))
    if pos == "verb":
        forms.setdefault("infinitive", [word])
        if separable or "third_person" in forms:
            forms["separable"] = ["true" if separable else "false"]
        # Without a declension/conjugation table, the source only attests the
        # listed principal parts. Empty person cells carry no inferred forms.
        for t, people in sorted(cells.items()):
            forms[t] = [people.get(i, (0, ""))[1] for i in range(6)]
    return forms, redirects


def grammar_words(root):
    def collect(value):
        if isinstance(value, str):
            # Persian prose can contain inline and unmarked German examples.
            yield from (w for w in TOKENS.findall(value)
                        if all("LATIN" in unicodedata.name(c, "") for c in w if c.isalpha()))
        elif isinstance(value, list):
            for item in value:
                yield from collect(item)
        elif isinstance(value, dict):
            for key, item in value.items():
                if key == "notes" and isinstance(item, list) and all(isinstance(v, str) for v in item):
                    continue  # index slugs, rather than note bodies
                if key not in {"id", "level", "section", "branch", "type", "kind", "group",
                               "related", "parts", "files", "shards", "source", "url",
                               "titleFa", "aliasesFa", "fa", "highlights"}:
                    yield from collect(item)

    words = set()
    for path in sorted(root.rglob("*")):
        if path.suffix in {".json", ".jsonl"}:
            raw = path.read_text(encoding="utf-8")
            values = [json.loads(raw)] if path.suffix == ".json" else map(json.loads, raw.splitlines())
            for value in values:
                words.update(spelling(w) for w in collect(value))
        elif path.suffix in {".md", ".txt"}:
            words.update(spelling(w) for w in collect(path.read_text(encoding="utf-8")))
    return words


def rank_dump(path, draft_words, limit, proxy=False):
    candidates = set()
    edges, expression_names = defaultdict(set), set()
    example_counts, evidence = Counter(), Counter()
    seen_examples = set()
    for row in records(path):
        w, p = spelling(row["word"]), POS[row["pos"]]
        key = w, p
        valid = list(senses_of(row))
        for target, code in explicit_links(row):
            if w != target:
                target_pos = "verb" if p == "adjective" and code in {"pp", "ppr"} else p
                edges[key].add(((target, target_pos), code))
        if not valid:
            continue
        if " " in w:
            expression_names.add(w)
        else:
            candidates.add(key)
            evidence[key] += len(valid)
            # Some forms occur only in headword tables, without their own page.
            for f in row.get("forms", []):
                if (" " not in f.get("form", "") and not set(f.get("tags", [])) & FORM_BAD
                        and not (p == "pronoun" and "personal" in f.get("tags", []))
                        and (form := clean_form(f)) and form[0] != w):
                    edges[(form[0], p)].add((key, label(form[1])))
        for s in valid:
            for ex in s.get("examples", []):
                t = ex.get("text", "").strip()
                if t and t not in seen_examples:
                    seen_examples.add(t)
                    example_counts.update(TOKENS.findall(t))

    # A few grammatical paradigms use different POS labels on the lemma and
    # form pages (e.g. adjective viele → determiner/pronoun viel).
    for key, links in edges.items():
        if key[1] != "adjective":
            continue
        rewired = set()
        for target, code in links:
            if target not in candidates and target not in edges and target[1] == "adjective":
                rewired.update(((target[0], pos), code) for pos in ("article", "pronoun")
                               if (target[0], pos) in candidates)
        links.update(rewired)
    head_keys = candidates | {(w, p) for (w, p) in edges if w in expression_names}
    # Keep POS and case in the graph even when the frequency corpus folds case.
    def roots(key, trail=frozenset()):
        if key in trail:
            return set()
        direct = {key} if key in head_keys else set()
        for target, code in edges.get(key, ()):
            if target not in trail:
                if target in head_keys:
                    direct.add(target)
                else:
                    direct.update(roots(target, trail | {key}))
        return direct

    try:
        if proxy:
            raise ImportError
        from wordfreq import iter_wordlist, zipf_frequency
        frequency = {w: zipf_frequency(w, "de") for w in iter_wordlist("de")}
        source = "wordfreq 3.1.1 German"
    except ImportError:
        # Count attested tokens before mapping their inflections to the lemma.
        # Sense breadth breaks zero-count ties without favoring dump order.
        frequency = {w: 1 + log10(n) for w, n in example_counts.items()}
        source = "Kaikki German example token counts (frequency proxy)"
    score = defaultdict(float)
    backlink_count = Counter()
    for key in candidates:
        score[key] = frequency.get(key[0], frequency.get(key[0].lower(), 0))
    for key in edges:
        n = frequency.get(key[0], frequency.get(key[0].lower(), 0))
        for target in roots(key):
            if target in candidates:
                score[target] = max(score[target], n)
                backlink_count[target] += 1

    by_surface = defaultdict(set)
    for key in candidates | edges.keys():
        if " " not in key[0]:
            by_surface[key[0]].add(key)
    by_lower = defaultdict(set)
    for w in by_surface:
        by_lower[w.lower()].add(w)
    mandatory = {w for w, p in candidates if p in FUNCTION}
    unresolved = set()
    for w in sorted(CORE | LEARNER_CORE | draft_words):
        spellings = {w} if w in by_surface else by_lower.get(w.lower(), set())
        if not spellings and w.lower() in by_surface:
            spellings = {w.lower()}
        if not spellings:
            spellings = {w}
        targets = {root[0] for form in spellings for variant in (form, form.translate(TYPING))
                   for key in by_surface[variant] for root in roots(key) if root in candidates}
        if not targets:
            # One-way keyboard variants are resolved in the export.
            unresolved.add(w)
        mandatory.update(targets)

    def ranking(key):
        w, p = key
        return (-score[key], -evidence[key], -backlink_count[key], w.lower(), w, p)

    ranks = {}
    for key in sorted(candidates, key=ranking):
        ranks.setdefault(key[0], ranking(key))
    # Select case-sensitive homographs together so lowercased frequency scores
    # never silently replace the noun or the formal pronoun.
    chosen = {other for w in mandatory for other in by_lower[w.lower()] if other in ranks}
    for w in sorted(ranks.keys() - chosen, key=ranks.get):
        if len(chosen) >= limit:
            break
        group = (by_lower[w.lower()] & ranks.keys()) - chosen
        if len(chosen) + len(group) <= limit:
            chosen.update(group)
    return chosen, score, roots, edges, source, unresolved, len(mandatory)


# Wiktionary gives these nouns the wrong gender.
GENDER_FIXES = {word: gender for gender, words in {
    "m": "Fake|Pep",
    "f": "Elektrik",
    "n": "Netzteil|Referendariat|Cabriolet|Outing|Hindi|Gotisch|Simplex|Herz aus Eis|Herz aus Gold",
}.items() for word in words.split("|")}
ARTICLE_WORDS = set("der die das den dem des ein eine einen einem eines einer".split())


def without_article_forms(redirects, entries):
    """Drop "die braunen" when "braunen" reaches the same entry: the apps strip a leading article themselves."""
    bare = {tuple(r[:3]) for r in redirects} | {(e["word"], e["word"], e["pos"]) for e in entries}

    def redundant(form, word, pos):
        first, _, rest = form.partition(" ")
        return first.lower() in ARTICLE_WORDS and (rest, word, pos) in bare

    return [r for r in redirects if not redundant(*r[:3])]


def linked_words(items):
    return [spelling(item["word"]) for item in items if item.get("word")]


def pack_sense(sense, en, tags):
    examples = []
    for ex in sense.get("examples", []):
        t = ex.get("text", "").strip()
        if t and [t, ex.get("english", ""), ""] not in examples:
            examples.append([t, ex.get("english", ""), ""])
        if len(examples) == 2:
            break
    return {"en": en, "tags": tags, "syn": linked_words(sense.get("synonyms", [])),
            "ant": linked_words(sense.get("antonyms", [])), "examples": examples}


def persian_candidates(rows):
    return {(clean_fa(t["word"]), t.get("sense", "")) for row in rows
            for t in row.get("translations", [])
            if t.get("code") in {"fa", "fa-ira", "pes"} and t.get("word")}


def add_row_relations(entry, rows):
    for row in rows:
        for field, key in (("synonyms", "syn"), ("antonyms", "ant")):
            for relation in row.get(field, []):
                hint = relation.get("sense", "").casefold().strip()
                matches = [s for s in entry["senses"] if hint and hint in s["en"].casefold()]
                if not hint and len(entry["senses"]) == 1:
                    matches = entry["senses"]
                if len(matches) == 1 and relation.get("word"):
                    matches[0][key].append(spelling(relation["word"]))


def make_entry(word, pos, rows, eid, score):
    forms, redirects = extract_forms(rows, word, pos)
    entry = {"id": eid, "word": word, "pos": pos, "frequency": score, "ipa": "", "gender": "",
             "forms": forms, "expressions": [], "senses": [], "candidates": persian_candidates(rows)}
    seen = set()
    genders = set()
    for row in rows:
        if not entry["ipa"]:
            entry["ipa"] = next((s["ipa"] for s in row.get("sounds", []) if s.get("ipa")
                                 and not set(s.get("tags", [])) & BAD), "")
        for sense in senses_of(row):
            en = gloss(sense)
            if en in seen or len(entry["senses"]) == 5:
                continue
            seen.add(en)
            tags = set(sense.get("tags", [])) | set(row.get("tags", []))
            if tags & {"plural-only", "plural"} and not tags & (GENDERS.keys() - {"plural-only"}):
                genders.add("p")
            genders.update(GENDERS[tag] for tag in GENDERS.keys() & tags)
            entry["senses"].append(pack_sense(sense, en, sorted({TAG_MAP[t] for t in tags if t in TAG_MAP})))
    add_row_relations(entry, rows)
    if pos in {"noun", "proper noun"}:
        entry["gender"] = "/".join(c for c in "mfnp" if c in genders)
        if pos == "noun":
            entry["gender"] = GENDER_FIXES.get(word, entry["gender"])
    return entry, redirects


def assemble(path, chosen, score, roots, edges, *, read_records=records, select_senses=senses_of,
             entry_for=make_entry, pos=POS, typing=TYPING):
    rows = defaultdict(list)
    for row in read_records(path):
        w = spelling(row["word"])
        if (w in chosen or " " in w) and list(select_senses(row)):
            rows[(w, pos[row["pos"]])].append(row)

    phrase_words = {w for w, _ in rows if " " in w}
    phrases_by_token = defaultdict(set)
    for phrase in phrase_words:
        for t in TOKENS.findall(phrase):
            if t in chosen:
                phrases_by_token[t].add(phrase)

    links = {}
    selected_phrases = set()
    for (w, p), group in rows.items():
        if w not in chosen:
            continue
        explicit = {phrase for row in group for field in ("derived", "related", "idioms", "phrases")
                    for phrase in linked_words(row.get(field, [])) if phrase in phrase_words}
        def phrase_rank(phrase):
            return (phrase not in explicit, len(phrase.split()), phrase.lower(), phrase)
        choices = explicit | (phrases_by_token[w] if len(w) >= 3 and p not in FUNCTION else set())
        links[w, p] = sorted(choices, key=phrase_rank)[:8]
        selected_phrases.update(links[w, p])

    keys = [k for k in rows if k[0] in chosen or k[0] in selected_phrases]
    keys.sort(key=lambda k: (-score[k], k[0].lower(), *k))
    entries, redirects = {}, defaultdict(set)
    for key in keys:
        w, p = key
        e, forms = entry_for(w, p, rows[key], len(entries) + 1, score[key])
        e["expressions"] = links.get(key, [])
        entries[key] = e
        for form, labels in forms.items():
            redirects[form].update((w, p, code) for code in labels)
    for (form, p), targets in edges.items():
        for target, code in targets:
            for w, target_pos in ({target} if target in entries else roots(target)):
                if (w, target_pos) in entries and form != w:
                    redirects[form].add((w, target_pos, code))

    # A one-way alias is enough for each attested word or form. It does not
    # create a new lemma, or guess which 'ss' spellings could have meant 'ß'.
    if typing:
        for word, p in keys:
            alias = word.translate(typing)
            if alias != word:
                redirects[alias].add((word, p, "alt"))
        for form, targets in list(redirects.items()):
            alias = form.translate(typing)
            if alias != form:
                redirects[alias].update(targets)
    heads = {w for w, p in keys}
    resolvable = heads | redirects.keys()
    for e in entries.values():
        for s in e["senses"]:
            for key in ("syn", "ant"):
                s[key] = list(dict.fromkeys(w for w in s[key] if w in resolvable and w != e["word"]))
    return {"entries": list(entries.values()), "redirects": redirects}


def write_work_db(path, model, sources):
    with sqlite3.connect(path, timeout=120) as db:
        db.execute("PRAGMA journal_mode=WAL")
        db.executescript("""
CREATE TABLE IF NOT EXISTS entry(
  id INTEGER PRIMARY KEY, word TEXT NOT NULL, pos TEXT NOT NULL, freq INTEGER NOT NULL,
  frequency REAL NOT NULL, gender TEXT NOT NULL, UNIQUE(word,pos));
CREATE TABLE IF NOT EXISTS fa_cand(
  word TEXT NOT NULL, pos TEXT NOT NULL, source TEXT NOT NULL, fa TEXT NOT NULL, sense_hint TEXT NOT NULL);
CREATE INDEX IF NOT EXISTS fa_cand_word ON fa_cand(word,pos);
CREATE TABLE IF NOT EXISTS sense_fa(
  word TEXT NOT NULL, pos TEXT NOT NULL, sense INTEGER NOT NULL, gloss TEXT NOT NULL, fa TEXT, source TEXT,
  status TEXT NOT NULL, PRIMARY KEY(word,pos,sense));
CREATE TABLE IF NOT EXISTS meta(key TEXT PRIMARY KEY, value TEXT NOT NULL);
""")
        db.execute("BEGIN IMMEDIATE")
        db.execute("CREATE TEMP TABLE current_sense AS SELECT word,pos,sense FROM sense_fa WHERE 0")
        for table in ("entry", "fa_cand"):
            db.execute(f"DELETE FROM {table}")
        for e in model["entries"]:
            w, p = e["word"], e["pos"]
            db.execute("INSERT INTO entry VALUES(?,?,?,?,?,?)",
                       (e["id"], w, p, e["freq"], e["frequency"], e["gender"]))
            db.executemany("INSERT INTO fa_cand VALUES(?,?,'wiktionary',?,?)",
                           ((w, p, fa, hint) for fa, hint in sorted(e["candidates"]) if fa))
            for i, sense in enumerate(e["senses"]):
                db.execute("INSERT INTO current_sense VALUES(?,?,?)", (w, p, i))
                db.execute("""INSERT INTO sense_fa VALUES(?,?,?,?,NULL,NULL,'todo')
                    ON CONFLICT(word,pos,sense) DO UPDATE SET
                    gloss=excluded.gloss, fa=NULL, source=NULL, status='todo'
                    WHERE sense_fa.gloss <> excluded.gloss""", (w, p, i, sense["en"]))
        db.execute("CREATE INDEX current_key ON current_sense(word,pos,sense)")
        db.execute("""DELETE FROM sense_fa WHERE NOT EXISTS (
            SELECT 1 FROM current_sense c WHERE c.word=sense_fa.word
            AND c.pos=sense_fa.pos AND c.sense=sense_fa.sense)""")
        db.execute("INSERT OR REPLACE INTO meta VALUES('sources',?)", (sources,))
        counts = dict(db.execute("SELECT status,count(*) FROM sense_fa GROUP BY status"))
    db.close()
    return counts


def export(out, model, reds, source, *, lang="de", sources=SOURCES):
    wires = []
    for e in model["entries"]:
        senses = [[s["en"], "", s["tags"], s["syn"], s["examples"], s["ant"]] for s in e["senses"]]
        wires.append([e["id"], e["word"], e["pos"], e["freq"], e["ipa"], e["gender"], "",
                      senses, e["forms"], e["expressions"], [], []])
    return publish(out, wires, reds, source, lang=lang, sources=sources)


def publish(out, wires, reds, source, *, lang="de", sources=SOURCES):
    items = [(e[1], ("e", e)) for e in wires]
    items.extend((r[0], ("r", *r)) for r in reds)
    model = {"entries": [{"id": e[0], "word": e[1], "pos": e[2]} for e in wires]}
    shards, split = build_shards(items, v2_payload(model), key_for=shard_key)
    index = {"lang": lang, "format": 2, "version": time.time_ns() // 1_000_000,
             "entries": len(wires), "persian": sum(bool(s[1]) for e in wires for s in e[7]),
             "shards": sorted(shards), "split": split, "sources": sources,
             "credits": sources, "frequency_source": source}
    with TemporaryDirectory(dir=out) as tmp:
        stage = Path(tmp) / "v2"
        stage.mkdir()
        sizes = {}
        for key, shard in shards.items():
            data = dumps(shard).encode()
            if len(data) >= 999_999:
                raise ValueError(f"{key}: indivisible shard is {len(data):,} bytes")
            sizes[key] = len(data)
            (stage / f"{key}.json").write_bytes(data)
        (stage / "index.json").write_text(dumps(index), encoding="utf-8")
        dest = out / "v2"
        prior = Path(tmp) / "prior"
        if dest.exists():
            dest.rename(prior)
        try:
            stage.rename(dest)
        except OSError:
            if prior.exists():
                prior.rename(dest)
            raise
    return index, sizes


def apply_manual_persian(db_path, path=HERE / "data/de-fa-manual.tsv"):
    """Hand-written meanings of core words (word, pos, English gloss, Persian); they win over the model's."""
    rows = [line.split("\t") for line in path.read_text(encoding="utf-8").splitlines() if line]
    with closing(sqlite3.connect(db_path)) as db, db:
        for word, pos, gloss_text, fa in rows:
            db.execute("UPDATE sense_fa SET fa=?, source='manual', status='passed' WHERE word=? AND pos=? AND gloss=?",
                       (fa, word, pos, gloss_text))


def export_persian(out, *, lang="de", sources=SOURCES):
    db_path = out / f"{lang}_work.sqlite"
    if not db_path.is_file():
        raise FileNotFoundError(db_path)
    approved = load_fa(db_path)
    pack = out / "v2"
    index = json.loads((pack / "index.json").read_text(encoding="utf-8"))
    wires, redirects = [], {}
    sense_offsets = defaultdict(int)
    for key in index["shards"]:
        shard = json.loads((pack / f"{key}.json").read_text(encoding="utf-8"))
        for e in shard["entries"]:
            pair = e[1], e[2]
            translations = approved.get(pair, {})
            for i, sense in enumerate(e[7], start=sense_offsets[pair]):
                gloss, fa = translations.get(i, ("", ""))
                sense[1] = fa if gloss == sense[0] else ""
            sense_offsets[pair] += len(e[7])
            wires.append(e)
        for word, links in shard["redirects"].items():
            for eid, code in links:
                redirects[(word, *shard["targets"][str(eid)], shard["form_labels"][code])] = None
    return publish(out, wires, redirects, index["frequency_source"], lang=lang, sources=sources)


def check_lookups(out, queries, *, prefer_exact=False):
    index = json.loads((out / "index.json").read_text(encoding="utf-8"))

    cached_shards = {}

    def read_shard(word):
        width = 2
        while (key := shard_key(word, width)) in index["split"]:
            width += 1
        if key not in index["shards"]:
            return {}
        if key not in cached_shards:
            cached_shards[key] = json.loads((out / f"{key}.json").read_text(encoding="utf-8"))
        return cached_shards[key]

    for query in queries:
        typed = spelling(query).lower()
        shard = read_shard(query)
        norm = app_normalize(query)
        direct = [e for e in shard.get("entries", []) if app_normalize(e[1]) == norm]
        direct.sort(key=lambda e: (e[1].lower() != query.lower(), -e[3], -len(e[7])))
        matching = [(form, records) for form, records in shard.get("redirects", {}).items()
                    if app_normalize(form) == norm]
        exact_forms = [m for m in matching if m[0].lower() == typed]
        if prefer_exact:
            exact_heads = [e for e in direct if e[1].lower() == typed]
            if exact_heads or exact_forms:
                direct, matching = exact_heads, exact_forms
        else:
            matching = exact_forms or matching
        targets = {e[0]: (e[1], e[2]) for e in direct}
        for form, records in matching:
            for eid, code in records:
                word, pos = shard["targets"][str(eid)]
                assert any(e[:3] == [eid, word, pos] for e in read_shard(word).get("entries", []))
                targets[eid] = word, pos
        yield query, list(targets.values())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dump", type=Path, default=DUMP)
    parser.add_argument("--drafts", type=Path, default=DRAFTS)
    parser.add_argument("--out", type=Path, default=OUT)
    parser.add_argument("--limit", type=int, default=25_000)
    parser.add_argument("--frequency-proxy", action="store_true")
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--with-persian", action="store_true", help="overlay matching passed rows onto the existing v2 pack")
    action.add_argument("--lookup", nargs="+", help="check an existing v2 build")
    a = parser.parse_args()
    if a.lookup:
        missed = []
        for query, hits in check_lookups(a.out / "v2", a.lookup):
            print(f"{query}: {', '.join(f'{word} [{pos}]' for word, pos in hits) or 'MISS'}")
            if not hits:
                missed.append(query)
        return bool(missed)
    if a.with_persian:
        apply_manual_persian(a.out / "de_work.sqlite")
        index, sizes = export_persian(a.out)
        print(f"Exported {index['persian']:,} Persian senses in {len(sizes)} shards")
        return 0
    if a.limit < 1:
        parser.error("--limit must be positive")
    a.out.mkdir(parents=True, exist_ok=True)
    words = grammar_words(a.drafts)
    print("Ranking German headwords and resolving draft vocabulary…", flush=True)
    chosen, score, roots, edges, source, unresolved, forced = rank_dump(a.dump, words, a.limit, a.frequency_proxy)
    print(f"{source}; {len(chosen):,} selected spellings ({forced:,} required)", flush=True)
    model = assemble(a.dump, chosen, score, roots, edges)
    for e in model["entries"]:
        x = e["frequency"]
        e["freq"] = band(x) if source.startswith("wordfreq") else (
            band(x + 2.5) if x else 0)
    reds = without_article_forms(merged_redirects(model), model["entries"])
    # The reader uses redirect order after exact headword matches.
    rank = {(e["word"], e["pos"]): e["id"] for e in model["entries"]}
    reds.sort(key=lambda r: (r[0], rank[r[1:3]]))
    db_path = a.out / "de_work.sqlite"
    counts = write_work_db(db_path, model, SOURCES)
    index, sizes = export(a.out, model, reds, source)
    entries = model["entries"]
    for query, hits in check_lookups(a.out / "v2", sorted(unresolved)):
        if hits:
            unresolved.remove(query)
    report = {
        "frequency": source, "headwords": len(chosen), "required_headwords": forced,
        "expressions": len({e["word"] for e in entries if " " in e["word"]}),
        "entries": len(entries), "senses": sum(counts.values()), "work_status": counts,
        "persian_exported": index["persian"], "persian_candidates": sum(len(e["candidates"]) for e in entries),
        "redirect_forms": len(model["redirects"]), "redirect_targets": len(reds),
        "shards": len(sizes), "shard_bytes": sum(sizes.values()), "largest_shard": max(sizes.items(), key=lambda p: p[1]),
        "sqlite_bytes": db_path.stat().st_size,
        "entries_without_ipa": sum(not e["ipa"] for e in entries),
        "senses_without_examples": sum(not s["examples"] for e in entries for s in e["senses"]),
        "draft_tokens": len(words), "unresolved_draft_or_core_tokens": sorted(unresolved),
        "missing_forms": {f"{p}:{key}": sum(not e["forms"].get(key) for e in entries if e["pos"] == p)
                          for p, fields in {
                              "noun": ("genitive", "plural"),
                              "adjective": ("comparative", "superlative"),
                              "verb": ("third_person", "past", "past_participle", "auxiliary", "present"),
                          }.items() for key in fields},
        "nouns_without_gender": sum(e["pos"] == "noun" and not e["gender"] for e in entries),
    }
    raw = json.dumps(report, ensure_ascii=False, indent=2)
    (a.out / "report.json").write_text(raw + "\n", encoding="utf-8")
    print(raw)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
