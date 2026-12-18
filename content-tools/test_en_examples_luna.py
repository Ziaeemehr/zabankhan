import unittest
from en_examples_luna import decide, contains_headword, text_ok, patch_entries


class T(unittest.TestCase):
    def test_decide(self):
        self.assertEqual(decide("noun", "noun", set()), ("keep",))
        self.assertEqual(decide("verb", "noun", {"noun"}), ("move", "noun"))
        self.assertEqual(decide("verb", "noun", set()), ("drop",))
        self.assertEqual(decide("verb", "none", {"noun"}), ("drop",))
        self.assertEqual(decide("verb", "unnatural", {"noun"}), ("drop",))

    def test_inflection(self):
        self.assertTrue(contains_headword("She ran home quickly today.", "run", {"ran", "runs"}))
        self.assertFalse(contains_headword("She walked home quickly today.", "run", {"ran"}))
        self.assertTrue(contains_headword("He gave up smoking last year.", "give up", {"gave", "gives"}))
        self.assertFalse(contains_headword("He gave in to the pressure.", "give up", {"gave"}))
        self.assertTrue(text_ok("I usually run to the park every morning.", "run", set()))
        self.assertFalse(text_ok("Run fast.", "run", set()))  # too short

    def test_patch(self):
        wire = [[1, "job", "verb", 0, "", "", "", [["g", "", [], [], [["bad one here", "", ""]], []]]], [2, "job", "noun", 0, "", "", "", [["g", "", [], [], [], []]]]]
        n = patch_entries(wire, True, {("job", "verb", 0): "bad one here"}, {("job", "noun", 0): "good one"})
        self.assertEqual(n, 2)
        self.assertEqual(wire[0][7][0][4], [])
        self.assertEqual(wire[1][7][0][4], [["good one", "", ""]])
        lr = [{"word": "job", "pos": "verb", "senses": [{"ex": "bad"}]}, {"word": "job", "pos": "noun", "senses": [{"ex": ""}]}]
        patch_entries(lr, False, {("job", "verb", 0): "bad"}, {("job", "noun", 0): "good"})
        self.assertEqual((lr[0]["senses"][0]["ex"], lr[1]["senses"][0]["ex"]), ("", "good"))


if __name__ == "__main__":
    unittest.main()
