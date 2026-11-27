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

    def extended(self):
        bundle = copy.deepcopy(self.bundle)
        lesson = bundle["lessons"][0]
        turn = next(t["french"] for t in lesson["turns"] if len(t["french"].split(" ")) >= 3
                    and t["french"].split(" ")[::-1] != t["french"].split(" "))
        word = turn.split(" ")[0]
        base = copy.deepcopy(lesson["questions"][0]["exercise"])
        base.update(id="x.blank", stimulus=turn.replace(word, "___", 1), evidence="___",
                    options={"a": word, "b": "zzz"}, acceptedOptionIds=["a"], distractorFeedback={"b": "d"})
        lesson["questions"].append({"id": "x.blank", "exercise": base})
        lesson["questions"].append({"id": "x.reorder", "reorder": {
            "id": "x.reorder", "sentence": turn, "tokens": turn.split(" ")[::-1], "prompt": {"fa": "p"}}})
        return bundle

    def test_accepts_fill_in_blank_and_reorder(self):
        validate_bundle(self.extended())

    def test_rejects_bad_blank_and_reorder(self):
        bad = self.extended()
        bad["lessons"][0]["questions"][-2]["exercise"]["options"]["a"] = "not in dialogue"
        with self.assertRaises(ValueError):
            validate_bundle(bad)
        bad = self.extended()
        bad["lessons"][0]["questions"][-1]["reorder"]["tokens"].pop()
        with self.assertRaises(ValueError):
            validate_bundle(bad)

    def test_rejects_duplicate_lesson_id(self):
        bad = copy.deepcopy(self.bundle)
        bad["lessons"].append(copy.deepcopy(bad["lessons"][0]))
        with self.assertRaises(ValueError):
            validate_bundle(bad)


if __name__ == "__main__":
    unittest.main()
