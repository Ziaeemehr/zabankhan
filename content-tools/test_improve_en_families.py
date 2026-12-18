"""Run inside content-tools: python3 -m unittest test_improve_en_families.py
Needs out/en/family/family_stage.sqlite (made by improve_en_families.py); the unit tests use synthetic data."""
import json
import sqlite3
import unittest
from pathlib import Path

import improve_en_families as m

STAGE = Path(__file__).resolve().parent / "out/en/family/family_stage.sqlite"


def heads_of(spec):
    return {w: {"pos": set(p.split()), "zipf": z} for w, (p, z) in spec.items()}


class Synthetic(unittest.TestCase):
    H = heads_of({"happy": ("adjective", 5.3), "happiness": ("noun", 4.3), "happily": ("adverb", 4.2),
                  "unhappy": ("adjective", 4.4), "go": ("verb", 6.0), "set": ("verb", 5.5), "ready": ("adjective", 5.4),
                  "togo": ("adjective", 2.0), "going": ("noun", 5.0), "number": ("noun", 5.5), "numb": ("verb", 3.0)})

    def test_affix_and_noise(self):
        fam, kept, neg = m.build_links(self.H, {"go": {"set", "ready", "togo", "going"}}, {"go": {"set", "ready"}}, {})
        self.assertEqual({"happiness", "happily", "unhappy"}, set(fam["happy"]))
        self.assertIn("going", fam["go"])
        self.assertIn(("happy", "unhappy"), neg)
        self.assertNotIn("numb", fam.get("number", []))

    def test_related_needs_stem(self):
        fam, _, _ = m.build_links(self.H, {}, {"go": {"set", "going"}}, {})
        self.assertEqual(["going"], fam["go"])

    def test_symmetric_deterministic(self):
        a = m.build_links(self.H, {"go": {"set"}}, {}, {"happy": {"ready"}})
        b = m.build_links(self.H, {"go": {"set"}}, {}, {"happy": {"ready"}})
        self.assertEqual(a, b)
        for w, ts in a[0].items():
            for t in ts:
                self.assertIn(w, a[0][t])


@unittest.skipUnless(STAGE.exists(), "run improve_en_families.py first")
class Staged(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        db = sqlite3.connect(STAGE)
        cls.fam = {w: json.loads(f) for w, f in db.execute("SELECT word,family FROM family_stage")}
        cls.neg = set(db.execute("SELECT positive,negative FROM negative"))

    def test_go(self):
        for bad in ("set", "ready", "togo"):
            self.assertNotIn(bad, self.fam["go"])

    def test_happy(self):
        for w in ("happiness", "happily", "unhappy"):
            self.assertIn(w, self.fam["happy"])
        self.assertIn(("happy", "unhappy"), self.neg)

    def test_act(self):
        for w in ("action", "active", "actor"):
            self.assertIn(w, self.fam["act"])

    def test_targets_exist_symmetric_capped(self):
        for w, ts in self.fam.items():
            self.assertLessEqual(len(ts), m.CAP)
            for t in ts:
                self.assertIn(t, self.fam, (w, t))
                self.assertIn(w, self.fam[t], (w, t))
                self.assertNotEqual(w, t)


if __name__ == "__main__":
    unittest.main()
