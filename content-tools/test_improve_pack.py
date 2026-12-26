import unittest

from improve_pack import good_example, patch, plain, usable


def entry():
    return [1, "raro", "adjective", 4, "", "", "", [
        ["rare", "نادر", [], [], [[" ".join(["largo"] * 30), "", ""]], []],
        ["strange", "", [], [], [["Es raro.", "It is odd.", ""]], []],
    ]]


class ImprovePackTest(unittest.TestCase):
    def test_fills_and_moves_a_sense(self):
        e = entry()
        patch(e, {"fa": [["strange", "عجیب"]], "first": "strange"})
        self.assertEqual([s[:2] for s in e[7]], [["strange", "عجیب"], ["rare", "نادر"]])

    def test_translates_the_known_example_without_adding_one(self):
        e = entry()
        patch(e, {"example": ["strange", "Es raro.", "", "عجیب است."]})
        self.assertEqual(e[7][1][4], [["Es raro.", "It is odd.", "عجیب است."]])

    def test_new_example_replaces_unreadably_long_ones(self):
        e = entry()
        patch(e, {"example": ["strange", "¡Qué raro!", "", "چه عجیب!"]})
        self.assertEqual(e[7][0][4], [])
        self.assertEqual(e[7][1][4][0], ["¡Qué raro!", "", "چه عجیب!"])

    def test_never_drops_every_sense_and_ignores_unknown_glosses(self):
        e = entry()
        patch(e, {"drop": ["rare", "strange"], "fa": [["gone", "رفته"]], "first": "gone"})
        self.assertEqual(len(e[7]), 2)
        patch(e, {"drop": ["rare"]})
        self.assertEqual([s[0] for s in e[7]], ["strange"])

    def test_text_rules(self):
        self.assertEqual(plain("За́мок", "ru"), "замок")
        self.assertEqual(plain("Йод", "ru"), "йод")
        self.assertFalse(good_example("Вся власть совѣтамъ!", "ru"))
        self.assertTrue(usable("Ella vive cerca de aquí."))
        self.assertFalse(usable("Tom vive cerca de aquí."))


if __name__ == "__main__":
    unittest.main()
