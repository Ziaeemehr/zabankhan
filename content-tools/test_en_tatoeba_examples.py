import csv, unittest
from pathlib import Path
import en_tatoeba_examples as m

W = m.build_wanted({("go", "verb"), ("mouse", "noun"), ("run", "verb")})
FM = {"went": [("go", "verb")], "mice": [("mouse", "noun")], "running": [("run", "verb")]}


class T(unittest.TestCase):
    def test_inflected(self):
        self.assertIn(("go", "verb"), m.match_keys("Yesterday we went to the old market.", FM, W))
        self.assertTrue(m.match_keys("Two mice ran into the small kitchen.", FM, W))

    def test_whole_token_only(self):
        self.assertFalse(m.match_keys("The government will run soon enough.".replace("run", "walk"), FM, W))
        self.assertFalse(m.match_keys("Tom said the goal was gone already.", FM, W))

    def test_exact_flag_and_names(self):
        self.assertTrue(m.match_keys("They go home at noon every day.", FM, W)[("go", "verb")][1])
        self.assertFalse(m.match_keys("We saw Run yesterday at the market.", FM, W))

    def test_length_filter(self):
        self.assertFalse(m.sentence_ok("I went home."))
        self.assertFalse(m.sentence_ok("We went to the market and bought many fresh vegetables for dinner tonight, then walked home."))
        self.assertTrue(m.sentence_ok("We went to the market and bought fresh vegetables."))
        self.assertFalse(m.sentence_ok("What the fuck is going on in here today?"))

    def test_staged_reference_entries(self):
        p = Path(__file__).parent / "out/en/examples/staged.tsv"
        if not p.exists(): self.skipTest("staged.tsv not built")
        import sqlite3
        db = sqlite3.connect(Path(__file__).parent / "out/en/examples/work_examples.sqlite")
        for r in list(csv.DictReader(open(p), delimiter="\t"))[:3000]:
            n = db.execute("select count(*) from sense s join entry e on e.id=s.entry_id where e.word=? and e.pos=? and s.position=?", (r["word"], r["pos"], int(r["sense"]))).fetchone()[0]
            self.assertEqual(n, 1, r)

    def test_staged_rows_land_in_shards(self):
        p = Path(__file__).parent / "out/en/examples/staged.tsv"
        if not p.exists(): self.skipTest("staged.tsv not built")
        ex = Path(__file__).parent / "out/en/examples"
        staged = list(csv.DictReader(open(p), delimiter="\t"))
        for name, wire in (("v2", True), ("learner/v1", False)):
            have = m.shard_coverage(ex / name, wire)[4]
            ent = {(w, p) for w, p, _ in have}  # learner shards cap senses: entry-level
            lost = [r for r in staged if ((r["word"], r["pos"], int(r["sense"])) not in have if wire else (r["word"], r["pos"]) not in ent)]
            self.assertEqual(lost, [], name)


if __name__ == "__main__":
    unittest.main()
