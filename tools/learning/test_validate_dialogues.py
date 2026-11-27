import copy
import json
import unittest

from validate_dialogues import DEFAULT, validate_bundle


class ValidateDialoguesTest(unittest.TestCase):
    def setUp(self):
        self.bundle = json.loads(DEFAULT.read_text(encoding="utf-8"))

    def test_bundled_lessons_are_valid(self):
        validate_bundle(self.bundle)

    def test_rejects_evidence_outside_stimulus(self):
        bad = copy.deepcopy(self.bundle)
        bad["lessons"][0]["questions"][0]["exercise"]["evidence"] = "absent"
        with self.assertRaises(ValueError):
            validate_bundle(bad)

    def test_rejects_missing_distractor_feedback(self):
        bad = copy.deepcopy(self.bundle)
        bad["lessons"][0]["questions"][0]["exercise"]["distractorFeedback"] = {}
        with self.assertRaises(ValueError):
            validate_bundle(bad)

    def test_rejects_duplicate_lesson_id(self):
        bad = copy.deepcopy(self.bundle)
        bad["lessons"].append(copy.deepcopy(bad["lessons"][0]))
        with self.assertRaises(ValueError):
            validate_bundle(bad)


if __name__ == "__main__":
    unittest.main()
