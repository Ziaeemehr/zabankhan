import gzip
import json
from pathlib import Path
import sqlite3
import subprocess
import sys
import tempfile
import unittest

from build_de_dictionary import shard_key
from test_build_es_dictionary import form, row, sense


def italian_row(*args, **kwargs):
    return row(*args, **kwargs) | {"lang_code": "it"}


ROWS = [
    italian_row("acqua", "noun", [sense("water", "feminine")], [form("acque", "plural")]),
    italian_row("città", "noun", [sense("city", "feminine", "invariable")]),
    italian_row("uovo", "noun", [sense("egg", "masculine")], [form("uova", "feminine", "plural")]),
    italian_row("professore", "noun", [sense("teacher", "masculine")], [form("professoressa", "feminine")]),
    italian_row("pesca", "noun", [sense("peach", "feminine")], [form("pesche", "plural")],
                etymology_number=1, sounds=[{"ipa": "/ˈpɛs.ka/"}]),
    italian_row("pesca", "noun", [sense("fishing", "feminine")], [form("pesche", "plural")],
                etymology_number=2, sounds=[{"ipa": "/ˈpes.ka/"}]),
    italian_row("parlàre", "verb", [sense("to speak")], [
        form("avére", "auxiliary"), form("parlàndo", "gerund"), form("parlàto", "participle", "past"),
        form("pàrlo", "present", "singular", "first-person"),
        form("parlò", "historic", "past", "singular", "third-person"),
    ]),
    italian_row("alzarsi", "verb", [sense("to stand up")], [
        form("èssere", "auxiliary"), form("alzàtosi", "participle", "past"),
        form("mi àlzo", "present", "singular", "first-person"),
        form("ci alziàmo", "present", "plural", "first-person"),
        form("alziàmoci", "imperative", "plural", "first-person"),
    ]),
    italian_row("dire", "verb", [sense("to say")]),
    italian_row("dimmi", "verb", [sense("compound of di', the second-person singular imperative form of dire, with mi", "compound-of")]),
    italian_row("e", "conj", [sense("and")]),
    italian_row("essere", "verb", [sense("to be")], [form("è", "present", "singular", "third-person")]),
]


class ItalianBuildTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        tmp = tempfile.TemporaryDirectory()
        cls.addClassCleanup(tmp.cleanup)
        cls.out = Path(tmp.name)
        source = cls.out / "fixture.jsonl.gz"
        with gzip.open(source, "wt", encoding="utf-8") as stream:
            for record in ROWS:
                stream.write(json.dumps(record) + "\n")
        cls.builder = Path(__file__).with_name("build_it_dictionary.py")
        subprocess.run([sys.executable, cls.builder, "--dump", source, "--out", cls.out,
                        "--frequency-proxy"], check=True, stdout=subprocess.DEVNULL)
        cls.pack = cls.out / "v2"

    def entries(self, word):
        shard = json.loads((self.pack / f"{shard_key(word)}.json").read_text())
        return [entry for entry in shard["entries"] if entry[1] == word]

    def test_monosyllables_lose_the_table_accent(self):
        from build_it_dictionary import orthography
        self.assertEqual([orthography(w) for w in ("hà", "stà", "dà", "è", "parlàre")], ["ha", "sta", "dà", "è", "parlare"])

    def test_normal_spelling_and_noun_forms(self):
        self.assertEqual(self.entries("parlàre"), [])
        self.assertEqual(self.entries("città")[0][8]["plural"], ["città"])
        egg = self.entries("uovo")[0]
        self.assertEqual((egg[5], egg[8]["plural"], egg[8]["plural_feminine"]), ("m", ["uova"], ["uova"]))
        self.assertEqual(self.entries("professore")[0][8]["feminine"], ["professoressa"])

    def test_verb_paradigms(self):
        from build_it_dictionary import TENSES
        forms = self.entries("parlare")[0][8]
        self.assertTrue(all(len(forms[t]) == 6 for t in TENSES))
        self.assertEqual(forms["past_historic"][2], "parlò")
        self.assertEqual(forms["present_perfect"][0], "ho parlato")
        self.assertEqual(forms["gerund"], ["parlando"])
        reflexive = self.entries("alzarsi")[0][8]
        self.assertEqual(reflexive["present_perfect"], ["mi sono alzato", "", "", "ci siamo alzati", "", ""])
        self.assertEqual(reflexive["imperative"][3], "alziamoci")

    def test_lookup_elision_clitics_and_accents(self):
        from build_it_dictionary import lookups
        queries = ["dell’acqua", "alzo", "dimmi", "è", "e"]
        self.assertEqual(dict(lookups(self.pack, queries)), {
            "dell’acqua": [("acqua", "noun")], "alzo": [("alzarsi", "verb")],
            "dimmi": [("dire", "verb")], "è": [("essere", "verb")], "e": [("e", "conjunction")],
        })

    def test_homographs_and_overlay(self):
        from build_de_dictionary import export_persian
        from build_it_dictionary import SOURCES, lookups
        peaches, fishing = self.entries("pesca")
        self.assertNotEqual(peaches[0], fishing[0])
        self.assertNotEqual(peaches[4], fishing[4])
        self.assertEqual(len(dict(lookups(self.pack, ["pesche"]))["pesche"]), 2)
        with sqlite3.connect(self.out / "it_work.sqlite") as db:
            db.execute("UPDATE sense_fa SET fa='ماهیگیری',status='passed' WHERE gloss='fishing'")
        export_persian(self.out, lang="it", sources=SOURCES)
        self.assertEqual([e[7][0][1] for e in self.entries("pesca")], ["", "ماهیگیری"])
        self.assertEqual(len(dict(lookups(self.pack, ["pesche"]))["pesche"]), 2)

    def test_persian_payload_and_dry_run(self):
        from select_en_persian import sense_payload
        for word, gender, article in [("acqua", "f", "l' (f)"), ("studente", "m", "lo"),
                                      ("bar", "m", "il"), ("uovo", "m", "l' (m)")]:
            self.assertEqual(sense_payload("it", (word, "noun", 0, "test", gender), "0")["article"], article)
        for script, expected in [("select", " senses"), ("judge", "eligible passed Luna senses")]:
            result = subprocess.run([sys.executable, self.builder.with_name(f"{script}_en_persian.py"),
                                     "--lang", "it", "--db", self.out / "it_work.sqlite", "--dry-run"],
                                    capture_output=True, check=True, text=True)
            self.assertIn(expected, result.stdout)
