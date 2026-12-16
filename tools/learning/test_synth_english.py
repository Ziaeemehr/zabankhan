import unittest

from synth_english import problems


def normalize(text):
    return "".join(c for c in text.lower() if c.isalnum() or c == " ")


class ProblemsTest(unittest.TestCase):
    def test_clean_clip_passes(self):
        self.assertEqual([], problems("I am fine, thanks.", "I am fine thanks", 2.0, 0.6, normalize))

    def test_wrong_words_long_tail_and_silence_fail(self):
        self.assertEqual(3, len(problems("I am fine.", "I am fine and then some", 9.0, 0.01, normalize)))


if __name__ == "__main__":
    unittest.main()
