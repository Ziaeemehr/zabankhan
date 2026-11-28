import copy
import json
import unittest

import tempfile
from pathlib import Path

from validate_dialogues import DEFAULT, FILES, MAX_IMAGE_BYTES, load_bundle, validate_bundle


class ValidateDialoguesTest(unittest.TestCase):
    def setUp(self):
        self.bundle = load_bundle(DEFAULT)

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

    def test_inline_image_must_exist_and_stay_small(self):
        bundle = copy.deepcopy(self.bundle)
        bundle["lessons"][0]["turns"][0]["image"] = "pharmacy"
        validate_bundle(bundle)  # drawables not checked without a folder
        with tempfile.TemporaryDirectory() as folder:
            drawables = Path(folder)
            with self.assertRaises(ValueError):
                validate_bundle(bundle, drawables)
            image = drawables / "lessonimg_pharmacy.webp"
            image.write_bytes(b"x" * MAX_IMAGE_BYTES)
            validate_bundle(bundle, drawables)
            image.write_bytes(b"x" * (MAX_IMAGE_BYTES + 1))
            with self.assertRaises(ValueError):
                validate_bundle(bundle, drawables)

    def test_rejects_unit_file_with_foreign_lesson(self):
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            (root / "u.json").write_text(json.dumps({"lessons": [{"unitId": "other"}]}), encoding="utf-8")
            (root / "index.json").write_text(json.dumps({"units": [{"id": "fr.a1.u1", "file": "u.json"}]}), encoding="utf-8")
            with self.assertRaises(ValueError):
                load_bundle(root / "index.json")

    def with_grammar(self, **fields):
        bundle = copy.deepcopy(self.bundle)
        bundle["lessons"][0].update(fields)
        return bundle

    def test_bundled_grammar_ids_exist(self):
        validate_bundle(self.bundle, files_root=FILES)

    def test_grammar_note_ids_must_exist(self):
        tip = {"noteId": "articles", "tipFa": "t", "examplesFr": ["Un café."]}
        validate_bundle(self.with_grammar(grammarNoteIds=["articles"], grammarTips=[tip]), files_root=FILES)
        for bad in (dict(grammarNoteIds=["nope"]), dict(grammarNoteId="nope"),
                    dict(grammarTips=[{**tip, "noteId": "nope"}])):
            with self.assertRaises(ValueError):
                validate_bundle(self.with_grammar(**bad), files_root=FILES)

    def test_grammar_tip_rules(self):
        tip = {"tipFa": "t", "examplesFr": ["Un café."]}
        validate_bundle(self.with_grammar(grammarTips=[tip] * 3))
        for bad in ([tip] * 4, [{**tip, "examplesFr": []}], [{**tip, "examplesFr": [" "]}],
                    [{**tip, "tipFa": ""}], [{**tip, "extra": 1}]):
            with self.assertRaises(ValueError):
                validate_bundle(self.with_grammar(grammarTips=bad))

    def test_question_skill(self):
        bundle = copy.deepcopy(self.bundle)
        bundle["lessons"][0]["questions"][0]["skill"] = "grammar"
        validate_bundle(bundle)
        bundle["lessons"][0]["questions"][0]["skill"] = "speaking"
        with self.assertRaises(ValueError):
            validate_bundle(bundle)

    def test_rejects_duplicate_lesson_id(self):
        bad = copy.deepcopy(self.bundle)
        bad["lessons"].append(copy.deepcopy(bad["lessons"][0]))
        with self.assertRaises(ValueError):
            validate_bundle(bad)


if __name__ == "__main__":
    unittest.main()
