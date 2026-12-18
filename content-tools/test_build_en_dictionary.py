import json
import unittest
from collections import defaultdict

import build_en_dictionary as B


def rec(w, pos, senses, forms=(), ipa=(), derived=(), syn=(), ant=()):
    return {"w": w, "p": pos, "s": senses, "f": [list(f) for f in forms], "i": [list(i) for i in ipa],
            "d": [[d, ""] for d in derived], "sy": [[x, ""] for x in syn], "an": [[x, ""] for x in ant], "fa": []}


def sense(g, ex=(), fo=(), syn=(), ant=(), tags=()):
    return {"g": g, "tags": list(tags), "ex": list(ex), "fo": list(fo), "alt": [], "syn": list(syn), "ant": list(ant)}


EX = "She would go to the market every single morning."
RECORDS = [
    rec("go", "verb", [sense("To move from one place to another.", [EX], syn=["leave"])],
        forms=[("went", ["past"]), ("gone", ["participle", "past"]), ("going", ["participle", "present"]), ("goes", ["present", "singular", "third-person"])],
        ipa=[("/ɡoʊ/", ["US"]), ("/ɡəʊ/", ["UK"])], derived=["give up", "goer"]),
    rec("went", "verb", [sense("simple past of go", fo=["go"], tags=["form-of"])]),
    rec("child", "noun", [sense("A young human.", ["The child was playing in the garden today."])], forms=[("children", ["plural"])]),
    rec("good", "adj", [sense("Having positive qualities.", ["This is a really good book to read."], ant=["bad"])],
        forms=[("better", ["comparative"]), ("best", ["superlative"])], ipa=[("/ɡʊd/", ["US"])]),
    rec("bad", "adj", [sense("Not good; of poor quality.", ["That was a bad idea from the start."], ant=["good"])]),
    rec("give", "verb", [sense("To transfer possession of something to someone.", ["Please give me the book right now."])],
        forms=[("gave", ["past"])]),
    rec("up", "adv", [sense("Towards a higher place.", ["He looked up at the sky above him."])]),
    rec("give up", "verb", [sense("To stop trying; to surrender.", ["Never give up on your dreams, my friend."])]),
    rec("goer", "noun", [sense("One who goes.")]),
    rec("leave", "verb", [sense("To depart from a place.")]),
    rec("cat", "noun", [sense("A small domesticated feline.")]),
]
ZIPF = {"go": 6.5, "child": 5.2, "good": 6.0, "bad": 5.5, "give": 6.0, "up": 7.0, "leave": 5.5, "cat": 5.0, "goer": 2.0}
RANKED = sorted(ZIPF, key=lambda w: -ZIPF[w])
CMU = {"cat": "K AE1 T".split()}
WN = {"syn": defaultdict(list), "ex": defaultdict(list), "ant": defaultdict(list), "der": defaultdict(set)}
WN["ex"][("cat", "noun")] = [["My cat sleeps on the sofa all day."]]
WN["der"]["go"] = {"goer"}


def model(limit=20):
    z = lambda w: min(ZIPF.get(t, 1.0) for t in w.split())
    return B.assemble(RECORDS, RANKED, z, CMU, WN, {}, {}, limit)


class T(unittest.TestCase):
    def setUp(self):
        self.m = model()
        self.heads = self.m["heads"]

    def targets(self, form):
        return {(l, p) for l, p, _ in self.m["redirects"][form]}

    def test_redirects(self):
        self.assertIn(("go", "verb"), self.targets("went"))
        self.assertIn(("child", "noun"), self.targets("children"))
        self.assertIn(("good", "adjective"), self.targets("better"))

    def test_phrasal_verb(self):
        go = self.heads["give"]
        self.assertIn("give up", go["expressions"])
        self.assertEqual(self.heads["give up"]["pos"], "phrasal verb")

    def test_antonym_resolves(self):
        s = self.heads["good"]["senses"][0]
        self.assertEqual([w for w, _ in s["ant"]], ["bad"])

    def test_unresolved_synonym_dropped(self):
        self.assertEqual([w for w, _ in self.heads["go"]["senses"][0]["syn"]], ["leave"])
        m = B.assemble([RECORDS[0]], RANKED, lambda w: 5.0, CMU, WN, {}, {}, 5)
        self.assertEqual(m["heads"]["go"]["senses"][0]["syn"], [])

    def test_ipa_fallback_cmudict(self):
        e = self.heads["cat"]
        self.assertEqual((e["ipa"], e["ipa_src"]), ("/ˈkæt/", "cmudict"))
        self.assertEqual(self.heads["go"]["ipa_uk"], "/ɡəʊ/")

    def test_family_targets_exist(self):
        for e in self.m["entries"]:
            for w in e["family"]:
                self.assertIn(w, self.heads)
        self.assertIn("goer", self.heads["go"]["family"])
        self.assertIn("go", self.heads["goer"]["family"])

    def test_example_fallback_and_needs(self):
        s = self.heads["cat"]["senses"][0]
        self.assertEqual(s["ex"][0][1], "oewn")
        self.assertEqual(self.heads["leave"]["senses"][0]["ex"], [])

    def test_ipa_conversion(self):
        self.assertEqual(B.cmu_to_ipa("HH AH0 L OW1".split()), "/həˈloʊ/")

    def test_wire_and_shards(self):
        shards, split = B.build_shards([(e["word"], ("e", B.wire_entry(e))) for e in self.m["entries"]] +
                                       [(f, ("r", f, l, p, lab)) for f, l, p, lab in B.merged_redirects(self.m)],
                                       B.v2_payload(self.m))
        self.assertIn("we", shards)
        self.assertEqual(shards["we"]["redirects"]["went"][0][0], self.heads["go"]["id"])
        self.assertEqual(shards["we"]["targets"][str(self.heads["go"]["id"])], ["go", "verb"])
