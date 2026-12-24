import gzip
import json
from pathlib import Path
import sqlite3
import tempfile
import unittest

import build_de_dictionary as de
from build_en_dictionary import merged_redirects
from select_en_persian import selected_words, sense_payload


def sense(en, *tags, **fields):
    return {"glosses": [en], "tags": list(tags), **fields}


def form(word, *tags, source=""):
    return {"form": word, "tags": list(tags), "source": source}


def row(word, pos, senses, forms=(), **fields):
    return {"word": word, "pos": pos, "lang_code": "de", "senses": senses,
            "forms": list(forms), **fields}


ROWS = [
    row("Haus", "noun", [sense("house", "neuter", examples=[{"text": "Ein Haus.", "english": "A house."}]),
                        sense("hall", "obsolete")],
        [form("Häuser", "plural"), form("Hauses", "genitive"),
         form("Häuschen", "diminutive", "neuter")],
        translations=[{"code": "fa", "word": "خانه", "sense": "house"}]),
    row("Häusern", "noun", [sense("dative plural of Häuser", "form-of", "dative", "plural",
                                  form_of=[{"word": "Häuser"}])]),
    row("Straße", "noun", [sense("street", "feminine")]),
    row("Mädchen", "noun", [sense("girl", "neuter")], [form("Mädchen", "plural")]),
    row("Essen", "noun", [sense("food", "neuter")]),
    row("essen", "verb", [sense("to eat")], [form("isst", "present", "singular", "third-person")]),
    row("Sie", "pron", [sense("polite you")]),
    row("sie", "pron", [sense("she"), sense("they")]),
    row("schön", "adj", [sense("beautiful")],
        [form("schönen", "strong", "accusative", "singular", "masculine", source="declension")]),
    row("anrufen", "verb", [sense("to call")],
        [form("ruft an", "present", "third-person", "singular"),
         form("rief an", "past"), form("angerufen", "participle", "past"),
         form("haben", "auxiliary"), form("anzurufen", "infinitive", "infinitive-zu"),
         form("ruft an", "present", "indicative", "third-person", "singular", source="conjugation"),
         form("anruft", "present", "indicative", "third-person", "singular", "subordinate-clause",
              source="conjugation")]),
    row("zum", "contraction", [sense("contraction of zu + dem", "alt-of", "contraction",
                                     alt_of=[{"word": "zu"}])]),
    row("Rostock", "name", [sense("Rostock", "proper-noun",
                                 categories=[{"name": "Cities in Germany", "parents": ["Cities"]}])]),
    row("Deutschland", "name", [sense("Germany", "proper-noun",
                                      categories=[{"name": "Countries in Europe", "parents": ["Countries"]}])]),
]


class GermanBuildTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.out = Path(tmp.name)
        source = self.out / "test.jsonl.gz"
        with gzip.open(source, "wt", encoding="utf-8") as stream:
            for record in ROWS:
                stream.write(json.dumps(record) + "\n")
        chosen, score, roots, edges, source_name, unresolved, forced = de.rank_dump(
            source, {"Deutschland", "Häusern", "Rostock", "zum"}, 20, proxy=True)
        self.assertIn("Rostock", unresolved)
        self.model = de.assemble(source, chosen, score, roots, edges)
        self.entries = {(e["word"], e["pos"]): e for e in self.model["entries"]}
        for e in self.entries.values():
            e["freq"] = 0

    def test_gender_and_plural(self):
        house = self.entries["Haus", "noun"]
        self.assertEqual(house["gender"], "n")
        self.assertEqual(house["forms"]["plural"], ["Häuser"])
        self.assertEqual(house["forms"]["genitive"], ["Hauses"])
        self.assertEqual([s["en"] for s in house["senses"]], ["house"])
        self.assertEqual(house["senses"][0]["examples"], [["Ein Haus.", "A house.", ""]])
        self.assertNotIn("Häuschen", self.model["redirects"])
        self.assertIn(("Haus", "noun", "pl"), self.model["redirects"]["Häuser"])
        self.assertIn(("Haus", "noun", "dat.pl"), self.model["redirects"]["Häusern"])
        self.assertIn(("Deutschland", "proper noun"), self.entries)
        self.assertNotIn(("Rostock", "proper noun"), self.entries)

    def test_separable_and_adjective(self):
        forms = self.entries["anrufen", "verb"]["forms"]
        self.assertEqual(forms["separable"], ["true"])
        self.assertEqual(forms["third_person"], ["ruft an"])
        self.assertEqual(forms["past"], ["rief an"])
        self.assertEqual(forms["past_participle"], ["angerufen"])
        self.assertEqual(forms["auxiliary"], ["haben"])
        self.assertEqual(forms["present"][2], "ruft an")
        self.assertEqual(forms["present_subordinate"][2], "anruft")
        self.assertIn(("anrufen", "verb", "inf.zu"), self.model["redirects"]["anzurufen"])
        self.assertTrue(any(r[:2] == ("schön", "adjective") for r in self.model["redirects"]["schönen"]))
        self.assertEqual(self.entries["essen", "verb"]["forms"]["separable"], ["false"])

    def test_pack_spelling_and_homographs(self):
        self.assertEqual(de.shard_key("Äpfel"), "ap")
        self.assertEqual(de.shard_key("Öl"), "ol")
        self.assertEqual(de.shard_key("über"), "ub")
        self.assertEqual(de.shard_key("äß"), "a_")
        self.assertEqual(de.app_normalize("Straße"), "straße")
        self.assertEqual(de.app_normalize("Strasse"), "strasse")
        index, sizes = de.export(self.out, self.model, merged_redirects(self.model), "fixture")
        hits = dict(de.check_lookups(self.out / "v2", ["Häuser", "Strasse", "Hauser", "Haeuser", "essen", "Sie"]))
        self.assertEqual(hits["Häuser"], [("Haus", "noun")])
        self.assertEqual(hits["Hauser"], [("Haus", "noun")])
        self.assertEqual(hits["Haeuser"], [("Haus", "noun")])
        self.assertEqual(hits["Strasse"], [("Straße", "noun")])
        self.assertEqual(set(hits["essen"]), {("Essen", "noun"), ("essen", "verb")})
        self.assertEqual(set(hits["Sie"]), {("Sie", "pronoun"), ("sie", "pronoun")})
        self.assertEqual(self.entries["zum", "contraction"]["senses"][0]["en"], "contraction of zu + dem")
        self.assertEqual(index["persian"], 0)

    def test_persian_handoff_and_rebuild(self):
        db_path = self.out / "de_work.sqlite"
        counts = de.write_work_db(db_path, self.model, "fixture")
        self.assertGreater(counts["todo"], 0)
        with sqlite3.connect(db_path) as db:
            self.assertEqual(db.execute("SELECT word,pos,source,fa,sense_hint FROM fa_cand").fetchall(),
                             [("Haus", "noun", "wiktionary", "خانه", "house")])
            self.assertIn("Sie", selected_words(db, "de", None))
            db.execute("UPDATE sense_fa SET fa='خانه', status='passed', source='luna' WHERE word='Haus'")
        counts = de.write_work_db(db_path, self.model, "fixture")
        self.assertEqual(counts["passed"], 1)
        de.export(self.out, self.model, merged_redirects(self.model), "fixture")
        index, _ = de.export_persian(self.out)
        self.assertEqual(index["persian"], 1)
        shard = json.loads((self.out / "v2/ha.json").read_text(encoding="utf-8"))
        haus = next(e for e in shard["entries"] if e[1] == "Haus")
        self.assertEqual(haus[7][0][1], "خانه")
        payload = sense_payload("de", ("Haus", "noun", 0, "house", "n"), "0")
        self.assertEqual((payload["word"], payload["article"], payload["pos"], payload["en"]),
                         ("Haus", "das", "noun", "house"))
        self.entries["Haus", "noun"]["senses"][0]["en"] = "building"
        self.assertNotIn("passed", de.write_work_db(db_path, self.model, "fixture"))


class SenseFilterTest(unittest.TestCase):
    def test_current_words_survive_noisy_source_tags(self):
        maerz = row("März", "noun", [sense("March", "masculine", "obsolete", "strong", "weak")])
        gruppe = row("Gruppe", "noun", [sense("group", "error-lua-exec", "feminine")])
        fahrer = row("Fahrer", "noun", [sense("agent noun of fahren; driver (person)", "agent", "form-of",
                                               form_of=[{"word": "fahren"}])])
        self.assertEqual(["March"], [de.gloss(s) for s in de.senses_of(maerz)])
        self.assertEqual(["group"], [de.gloss(s) for s in de.senses_of(gruppe)])
        self.assertEqual(["driver (person)"], [de.gloss(s) for s in de.senses_of(fahrer)])
        self.assertEqual([], list(de.explicit_links(fahrer)))
        self.assertEqual([], list(de.senses_of(row("Alt", "noun", [sense("x", "obsolete")]))))

    def test_core_meanings_marked_as_forms_are_kept(self):
        kept = [("legen", "verb", "causative of liegen: to lay", ("form-of", "causative")),
                ("mir", "pron", "dative of ich: me, to me", ("form-of", "personal"))]
        links_only = [("sein", "pron", "genitive of er", ("form-of",)),
                      ("alle", "pron", "inflection of all: nominative plural", ("form-of",)),
                      ("ihn", "pron", "(obsolete) dative of sie; them", ("personal",))]
        for word, pos, text, tags in kept:
            self.assertEqual([text], [de.gloss(s) for s in de.senses_of(row(word, pos, [sense(text, *tags)]))])
        for word, pos, text, tags in links_only:
            self.assertEqual([], list(de.senses_of(row(word, pos, [sense(text, *tags)]))))

    def test_article_forms_are_dropped_only_when_the_bare_form_reaches_the_entry(self):
        entries = [{"word": "braun", "pos": "adjective"}]
        kept = ("braunen", "braun", "adjective", "acc.pl")
        only = ("die Toten", "Toter", "noun", "pl")
        self.assertEqual([kept, only], de.without_article_forms(
            [kept, ("die braunen", "braun", "adjective", "acc.pl"), only], entries))


if __name__ == "__main__":
    unittest.main()
