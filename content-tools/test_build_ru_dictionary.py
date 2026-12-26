import gzip
import json
from pathlib import Path
import sqlite3
import subprocess
import sys
import tempfile
import unittest

from build_de_dictionary import app_normalize, shard_key
import build_ru_dictionary as ru
from test_build_es_dictionary import form, row, sense


def russian_row(word, pos, senses, forms=(), head="", **kwargs):
    return row(word, pos, senses, list(forms), head_templates=[{"name": "ru", "expansion": head}], **kwargs) | {
        "lang_code": "ru"}


def cell(text, *tags, source="declension"):
    return form(text, *tags) | {"source": source}


def verb(text, *tags):
    return cell(text, *tags, source="conjugation")


ROWS = [
    russian_row("стол", "noun", [sense("table", "inanimate", "masculine")], [
        cell("сто́л", "nominative", "singular"), cell("столы́", "nominative", "plural"),
        cell("стола́", "genitive", "singular"), cell("стола́ми", "instrumental", "plural"),
        cell("столъ", "nominative", "singular", "dated"),
    ], head="стол • (stol) m inan (genitive стола́)"),
    russian_row("замок", "noun", [sense("castle")], [cell("за́мка", "genitive", "singular")],
                head="за́мок • (zámok) m inan", etymology_number=1),
    russian_row("замок", "noun", [sense("lock")], [cell("замка́", "genitive", "singular")],
                head="замо́к • (zamók) m inan", etymology_number=2),
    russian_row("читать", "verb", [sense("to read")], [
        form("чита́ть", "canonical", "imperfective"), form("прочита́ть", "perfective"),
        verb("чита́ю", "first-person", "present", "singular"),
        verb("бу́ду чита́ть", "first-person", "future", "singular"),
        verb("чита́л", "masculine", "past", "singular"),
        verb("чита́йте", "imperative", "plural", "second-person"),
        verb("чита́вший", "active", "participle", "past"),
    ], head="чита́ть • (čitátʹ) impf (perfective прочита́ть)"),
    russian_row("читавший", "verb", [sense("past active participle of чита́ть", "form-of", "participle",
                                           ) | {"form_of": [{"word": "чита́ть"}]}],
                [cell("чита́вшего", "genitive", "masculine")]),
    russian_row("читаем", "verb", [sense("read (first-person plural of чита́ть)")]),
    russian_row("два", "num", [sense("two")], [
        cell("два", "nominative", "masculine", "neuter"), cell("две", "nominative", "feminine"),
        cell("двух", "genitive"), cell("двух", "accusative", "animate"), cell("два", "accusative", "inanimate"),
    ]),
    russian_row("новый", "adj", [sense("new")], [
        cell("но́вый", "masculine", "nominative"), cell("но́вое", "neuter", "nominative"),
        cell("но́вая", "feminine", "nominative"), cell("но́вые", "nominative", "plural"),
        cell("нов", "masculine", "short-form"), form("нове́е", "comparative"),
    ]),
    russian_row("я", "pron", [sense("I")], [cell("ты", "nominative")]),
    russian_row("ребёнок", "noun", [sense("child")], [cell("де́ти", "nominative", "plural")]),
    russian_row("ребенок", "noun", [sense("alternative spelling of ребёнок", "alt-of")
                                    | {"alt_of": [{"word": "ребёнок"}]}]),
    russian_row("из-за", "prep", [sense("because of")]),
]


class RussianBuildTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        tmp = tempfile.TemporaryDirectory()
        cls.addClassCleanup(tmp.cleanup)
        cls.root = Path(tmp.name)
        dump = cls.root / "dump.jsonl.gz"
        with gzip.open(dump, "wt", encoding="utf-8") as stream:
            stream.write("".join(json.dumps(r, ensure_ascii=False) + "\n" for r in ROWS))
        frequency = {ru.fold(w): 0.001 for w in "стол читать два новый я ребёнок замок".split()}
        ru.build(dump, cls.root, 100, frequency, "test", lambda form: 0.001)
        cls.entries = [e for p in (cls.root / "v2").glob("*.json") if p.name != "index.json"
                       for e in json.loads(p.read_text())["entries"]]

    def forms(self, word):
        return [e[8] for e in self.entries if e[1] == word]

    def hits(self, query):
        return {word for _, found in ru.lookups(self.root / "v2", [query]) for word, _ in found}

    def test_normalization_and_shard_keys(self):
        self.assertEqual(app_normalize("Ёлка"), "елка")
        self.assertEqual(app_normalize("мои\u0306"), "мой")
        self.assertEqual(app_normalize("замо\u0301к"), "замок")
        self.assertEqual([shard_key(w) for w in ("стол", "ёлка", "йод", "объект", "щи", "haus")],
                         ["st", "el", "yo", "ob", "wi", "ha"])
        self.assertEqual(shard_key("объект", 3), "ob_")

    def test_noun_cells_and_homographs(self):
        table = self.forms("стол")[0]
        self.assertEqual(table["nominative"], ["стол", "столы́"])
        self.assertEqual(table["genitive"], ["стола́", ""])
        self.assertEqual(table["animacy"], ["inanimate"])
        self.assertNotIn("stressed", table)
        self.assertEqual(sorted(f["stressed"][0] for f in self.forms("замок")), ["за́мок", "замо́к"])

    def test_verb_adjective_numeral_pronoun(self):
        read = self.forms("читать")[0]
        self.assertEqual(read["aspect"], ["imperfective"])
        self.assertEqual(read["aspect_partner"], ["прочита́ть"])
        self.assertEqual(read["present"][0], "чита́ю")
        self.assertEqual(read["future"][0], "бу́ду чита́ть")
        self.assertEqual(read["past"], ["чита́л", "", "", ""])
        self.assertEqual(read["imperative"], ["", "чита́йте"])
        new = self.forms("новый")[0]
        self.assertEqual(new["nominative"], ["но́вый", "но́вое", "но́вая", "но́вые"])
        self.assertEqual(new["short_forms"], ["нов", "", "", ""])
        self.assertEqual(new["comparative"], ["нове́е"])
        two = self.forms("два")[0]
        self.assertEqual((two["nominative"], two["accusative"]), (["два"], ["два"]))
        self.assertEqual(self.forms("я")[0]["genitive"], ["меня́"])

    def test_redirects(self):
        for query, lemma in (("столами", "стол"), ("читавшего", "читать"), ("читаю", "читать"),
                             ("меня", "я"), ("дети", "ребёнок"), ("ребенок", "ребёнок"), ("из-за", "из-за")):
            self.assertEqual(self.hits(query), {lemma}, query)
        self.assertNotIn("читаем", {e[1] for e in self.entries})

    def test_shared_form_counts_once(self):
        score, owners = ru.assign({"мыть": {"мыть", "мой", "мою"}, "мой": {"мой"}}, {"мой": 5, "мою": 1})
        self.assertEqual((score["мой"], score["мыть"]), (5, 1))

    def test_persian_overlay_and_language_options(self):
        with sqlite3.connect(self.root / "ru_work.sqlite") as db:
            db.execute("UPDATE sense_fa SET fa='میز', status='passed' WHERE word='стол'")
        db.close()
        ru.export_persian(self.root, lang="ru", sources=ru.SOURCES)
        table = [e for p in (self.root / "v2").glob("st.json") for e in json.loads(p.read_text())["entries"]]
        self.assertEqual(table[0][7][0][1], "میز")
        for script in ("select_en_persian.py", "judge_en_persian.py"):
            args = ["--lang", "ru", "--db", str(self.root / "ru_work.sqlite"), "--dry-run"]
            subprocess.run([sys.executable, str(Path(ru.__file__).with_name(script)), *args],
                           check=True, capture_output=True)


if __name__ == "__main__":
    unittest.main()
