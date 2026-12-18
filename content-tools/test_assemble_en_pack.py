import json, sqlite3, tempfile, unittest
from collections import Counter
from pathlib import Path
import assemble_en_pack as A


def ent(i, word, glosses, fam, ex):
    return [i, word, "noun", 1, "", "", "", [[g, "", [], [], [[x, "", ""]] if x else [], []] for g, x in zip(glosses, ex)], {}, [], [], fam, ""]


def write(d, entries):
    d.mkdir(parents=True)
    (d / "ab.json").write_text(json.dumps({"entries": entries, "redirects": {}, "targets": {}, "form_labels": []}))
    (d / "index.json").write_text(json.dumps({"lang": "en", "format": 2, "entries": len(entries), "persian": 0, "sources": "x", "shards": ["ab"]}))


class T(unittest.TestCase):
    def test_merge(self):
        with tempfile.TemporaryDirectory() as t:
            t = Path(t)
            write(t / "base", [ent(1, "cat", ["a", "b"], [], ["", ""]), ent(2, "dog", ["a"], [], [""])])
            write(t / "fam", [ent(1, "cat", ["a", "b"], ["kitten"], ["", ""]), ent(2, "dog", ["a"], ["pup"], [""])])
            write(t / "ex", [ent(1, "cat", ["a", "b"], [], ["It sat.", ""]), ent(2, "dog", ["a", "zz"], [], ["x", "y"])])
            fa = {("cat", "noun"): {0: ("a", "گربه"), 5: ("q", "بد")}, ("dog", "noun"): {0: ("other", "سگ")}}
            st = A.assemble("v2", True, t / "base", t / "fam", t / "ex", fa, t / "out")
            out = json.loads((t / "out/ab.json").read_text())["entries"]
            cat, dog = out
            self.assertEqual(cat[7][0][1], "گربه")
            self.assertEqual(cat[7][1][1], "")
            self.assertEqual(cat[11], ["kitten"])
            self.assertEqual(cat[7][0][4], [["It sat.", "", ""]])
            self.assertEqual(dog[7][0][1], "")  # gloss mismatch skipped
            self.assertEqual(dog[7][0][4], [])  # sense count mismatch skipped
            self.assertEqual(dog[11], ["pup"])
            self.assertEqual((st["fa_senses"], st["fa_bad_index"], st["fa_gloss_mismatch"], st["examples_sense_mismatch"]), (1, 1, 1, 1))
            self.assertEqual(json.loads((t / "out/index.json").read_text())["persian"], 1)


if __name__ == "__main__":
    unittest.main()
