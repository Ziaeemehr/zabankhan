import gzip
import json
from pathlib import Path
import sqlite3
import subprocess
import sys
import tempfile
import unittest

import build_es_dictionary as es
from build_de_dictionary import check_lookups, shard_key
from select_en_persian import selected_words, sense_payload


def sense(en, *tags, target=None, field="form_of"):
    result = {"glosses": [en], "tags": list(tags)}
    if target:
        result[field] = [{"word": target}]
    return result


def form(word, *tags):
    return {"form": word, "tags": list(tags)}


def row(word, pos, senses, forms=(), **fields):
    return {"word": word, "pos": pos, "lang_code": "es", "senses": senses,
            "forms": list(forms), **fields}


ROWS = [
    row("agua", "noun", [sense("pop", "Guatemala", "feminine"), sense("water", "feminine"),
                         sense("river", "archaic", "feminine"), sense("rain", "feminine"),
                         sense("body of water", "feminine"), sense("urine", "slang", "feminine"),
                         sense("infusion", "Latin-America", "feminine")],
        [form("aguas", "plural")]),
    row("casa", "noun", [sense("house", "feminine")], [form("casas", "plural")],
        derived=[{"word": "en casa"}]),
    row("en casa", "phrase", [sense("at home")]),
    row("mar", "noun", [sense("sea")], [form("mares", "plural")],
        head_templates=[{"name": "es-noun", "args": {"1": "mfequiv"}}]),
    row("año", "noun", [sense("year", "masculine")]),
    row("ano", "noun", [sense("anus", "masculine")]),
    row("profesor", "noun", [sense("teacher", "masculine")],
        [form("profesores", "plural"), form("profesora", "feminine"),
         form("profesoras", "feminine", "plural")]),
    row("guapo", "adj", [sense("handsome")],
        [form("guapa", "feminine"), form("guapas", "feminine", "plural"),
         form("guapísimo", "superlative")]),
    row("bueno", "adj", [sense("good")], [form("buen", "alternative", "apocopic")]),
    row("grande", "adj", [sense("big")]),
    row("gran", "adj", [sense("short form of grande", "alt-of", "apocopic",
                             target="grande", field="alt_of")]),
    row("obsoleto", "noun", [sense("old meaning", "obsolete")]),
    row("hablar", "verb", [sense("to speak")], [
        form("hablar", "infinitive"), form("hablando", "gerund"), form("hablándose", "gerund"),
        form("hablado", "past", "participle"), form("hablada", "past", "participle", "feminine"),
        form("hablo", "present", "singular", "first-person"),
        form("hablás", "present", "singular", "second-person", "vos-form"),
        form("hablas", "present", "singular", "second-person"),
        form("hablé", "preterite", "singular", "first-person"),
        form("hablara", "subjunctive", "imperfect", "singular", "first-person"),
        form("hablase", "subjunctive", "imperfect", "imperfect-se", "singular", "first-person"),
        form("hable", "imperative", "singular", "third-person"),
        form("hables", "imperative", "negative", "singular", "second-person"),
        form("habla", "imperative", "singular", "second-person"),
    ]),
    row("ir", "verb", [sense("to go")]),
    row("ser", "verb", [sense("to be")],
        [form("fue", "preterite", "third-person", "singular")]),
    row("fue", "verb", [sense("preterite of ir", "form-of", target="ir")]),
    row("irse", "verb", [sense("infinitive of ir combined with se", "form-of", "infinitive",
                              "reflexive", target="ir")]),
    row("decir", "verb", [sense("to say")]),
    row("dímelo", "verb", [sense("clitic imperative", "form-of", "imperative",
                                 target="decir combined with indirect object me and direct object lo")]),
    row("venir", "verb", [sense("to come")], [form("vino", "preterite", "singular", "third-person")]),
    row("vino", "noun", [sense("wine", "masculine")]),
]


class SpanishBuildTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.out = Path(tmp.name)
        source = self.out / "fixture.jsonl.gz"
        with gzip.open(source, "wt", encoding="utf-8") as stream:
            for record in ROWS:
                stream.write(json.dumps(record) + "\n")
        subprocess.run([sys.executable, es.__file__, "--dump", source, "--out", self.out,
                        "--frequency-proxy"], capture_output=True, check=True)
        self.pack = self.out / "v2"
        self.index = json.loads((self.pack / "index.json").read_text())
        self.entries = {(e[1], e[2]): e for key in self.index["shards"]
                        for e in json.loads((self.pack / f"{key}.json").read_text())["entries"]}

    def test_abbreviations_that_give_a_meaning_are_entries(self):
        def kept(word, pos, text, tags):
            return [es.gloss(s) for s in es.senses_of({"word": word, "pos": pos, "senses": [
                {"glosses": [text], "tags": tags, "alt_of": [{"word": "x"}]}]})]
        short = ["abbreviation", "alt-of", "clipping"]
        self.assertEqual(kept("moto", "noun", "clipping of motocicleta; motorcycle", short), ["clipping of motocicleta; motorcycle"])
        self.assertEqual(kept("buen", "adj", "apocopic form of bueno", ["abbreviation", "alt-of", "apocopic"]), [])
        self.assertEqual(kept("su", "det", "apocopic form of suyo", ["abbreviation", "alt-of", "apocopic"]),
                         ["his, her, its, their; your (formal)"])

    def test_known_wrong_genders_are_fixed(self):
        for word, gender in (("moto", "f"), ("estación de metro", "f"), ("trabajo emocional", "m")):
            self.assertEqual(es.GENDER_FIXES[word], gender)

    def test_rare_expressions_are_dropped(self):
        frequency = {"menú": 4.6, "día": 5.9, "dar": 5.6, "vueltas": 4.3, "chacal": 3.0, "dorado": 4.2}
        self.assertTrue(es.common_expression("menú del día", "noun", frequency))
        self.assertTrue(es.common_expression("dar vueltas", "verb", frequency))
        self.assertFalse(es.common_expression("chacal dorado", "noun", frequency))

    def test_senses_gender_and_expressions(self):
        agua = self.entries["agua", "noun"]
        self.assertEqual(agua[5], "f")
        self.assertEqual(agua[8]["plural"], ["aguas"])
        self.assertEqual([(s[0], s[2]) for s in agua[7]], [
            ("water", []), ("rain", []), ("body of water", []), ("urine", ["slang"]),
            ("pop", ["Guatemala"]), ("infusion", ["Latin America"]),
        ])
        self.assertEqual(self.entries["mar", "noun"][5], "mf")
        self.assertEqual(self.entries["profesor", "noun"][8],
                         {"plural": ["profesores"], "feminine": ["profesora"]})
        self.assertIn("en casa", self.entries["casa", "noun"][9])
        self.assertNotIn(("obsoleto", "noun"), self.entries)

    def test_forms_and_lookup(self):
        self.assertEqual(self.index["lang"], "es")
        self.assertEqual(shard_key("ñu"), "nu")
        forms = self.entries["hablar", "verb"][8]
        self.assertEqual(forms["gerund"], ["hablando"])
        self.assertEqual(forms["past_participle"], ["hablado"])
        self.assertTrue(all(len(forms[t]) == 6 for t in es.TENSES))
        self.assertEqual(forms["present"], ["hablo", "hablas", "", "", "", ""])
        self.assertEqual(forms["present_perfect"][:3], ["he hablado", "has hablado", "ha hablado"])
        self.assertEqual(forms["imperative"], ["", "habla", "hable", "", "", ""])
        self.assertEqual(forms["subjunctive_imperfect"][0], "hablara")
        self.assertEqual(forms["subjunctive_imperfect_se"][0], "hablase")
        words = "casas profesora Profesoras guapas guapísimo buen gran hablás hablé hablándose hables dímelo irse fue vino año ano"
        hits = dict(check_lookups(self.pack, words.split()))
        for surface, head, pos in [
            ("casas", "casa", "noun"), ("profesora", "profesor", "noun"), ("Profesoras", "profesor", "noun"),
            ("guapas", "guapo", "adjective"), ("guapísimo", "guapo", "adjective"),
            ("buen", "bueno", "adjective"), ("gran", "grande", "adjective"),
            ("hablás", "hablar", "verb"), ("hablé", "hablar", "verb"), ("hablándose", "hablar", "verb"),
            ("hables", "hablar", "verb"), ("dímelo", "decir", "verb"), ("irse", "ir", "verb"),
            ("vino", "vino", "noun"), ("año", "año", "noun"), ("ano", "ano", "noun"),
        ]:
            self.assertEqual(hits[surface][0], (head, pos))
        self.assertEqual(set(hits["fue"]), {("ser", "verb"), ("ir", "verb")})
        self.assertIn(("venir", "verb"), hits["vino"])

    def test_persian_payload_and_overlay(self):
        self.assertEqual(sense_payload("es", ("agua", "noun", 0, "water", "f"), "0")["article"], "el (f)")
        self.assertEqual(sense_payload("es", ("abeja", "noun", 0, "bee", "f"), "0")["article"], "la")
        self.assertEqual(sense_payload("es", ("casa", "noun", 0, "house", "f"), "0")["article"], "la")
        self.assertEqual(sense_payload("es", ("mar", "noun", 0, "sea", "mf"), "0")["article"], "el/la")
        db_path = self.out / "es_work.sqlite"
        with sqlite3.connect(db_path) as db:
            self.assertIn("en casa", selected_words(db, "es", None))
            count, = db.execute("SELECT COUNT(*) FROM sense_fa").fetchone()
            dry = subprocess.run([sys.executable, es.HERE / "select_en_persian.py", "--lang", "es",
                                  "--db", db_path, "--dry-run"], capture_output=True, check=True, text=True)
            self.assertIn(f", {count} senses", dry.stdout)
            db.execute("UPDATE sense_fa SET fa='آب',source='luna',status='passed' WHERE word='agua' AND sense=0")
            db.execute("UPDATE sense_fa SET fa='خانه',status='uncertain' WHERE word='casa'")
        index, _ = es.export_persian(self.out, lang="es", sources=es.SOURCES)
        self.assertEqual(index["lang"], "es")
        self.assertEqual(index["persian"], 1)
        shard = json.loads((self.pack / "ag.json").read_text())
        agua = next(e for e in shard["entries"] if e[1] == "agua")
        self.assertEqual(agua[7][0][1], "آب")

    def test_persian_meanings_reject_other_alphabets(self):
        from select_en_persian import valid
        self.assertTrue(valid("به\u200cدست آوردن، رسیدن"))
        for bad in ("достигать، прибывать", "رسیدن (reach)", "،", None):
            self.assertFalse(valid(bad))


if __name__ == "__main__":
    unittest.main()
