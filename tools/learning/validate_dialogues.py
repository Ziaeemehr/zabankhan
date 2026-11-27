"""Validate the dialogue lesson bundle with the same rules as DialoguePreview.kt.

Usage: python3 tools/learning/validate_dialogues.py [path/to/dialogues.json]
"""

import json
from pathlib import Path
import sys

DEFAULT = Path(__file__).resolve().parents[2] / (
    "composeApp/src/commonMain/composeResources/files/learning/previews/dialogues.json")
LESSON_KEYS = {"id", "targetLanguage", "titleFr", "objectiveFr", "turns", "vocabulary",
               "usageNoteFa", "questions", "generation", "status"}
EXERCISE_KEYS = {"id", "revision", "level", "targetLanguage", "objective", "stimulus", "prompt",
                 "options", "acceptedOptionIds", "evidence", "feedback", "distractorFeedback"}


def require(condition, message):
    if not condition:
        raise ValueError(message)


def nonblank(value):
    return isinstance(value, str) and bool(value.strip())


def exact_keys(obj, keys, where):
    require(isinstance(obj, dict) and set(obj) == keys,
            f"{where}: keys must be exactly {sorted(keys)}, got {sorted(obj) if isinstance(obj, dict) else obj!r}")


def check_locales(value, where):
    require(isinstance(value, dict) and nonblank(value.get("fa")), f"{where}: needs non-blank 'fa'")
    require(all(nonblank(k) and nonblank(v) for k, v in value.items()), f"{where}: blank locale or text")


def validate_exercise(ex, lesson, where):
    exact_keys(ex, EXERCISE_KEYS, where)
    require(nonblank(ex["id"]) and isinstance(ex["revision"], int) and ex["revision"] > 0, f"{where}: id/revision")
    require(nonblank(ex["level"]) and ex["targetLanguage"] == lesson["targetLanguage"], f"{where}: level/targetLanguage")
    for key in ("objective", "prompt", "feedback"):
        check_locales(ex[key], f"{where}.{key}")
    require(nonblank(ex["evidence"]) and ex["evidence"] in ex["stimulus"], f"{where}: evidence must be inside stimulus")
    require(any(ex["stimulus"] in t["french"] for t in lesson["turns"]), f"{where}: stimulus must quote a dialogue turn")
    options = ex["options"]
    require(isinstance(options, dict) and len(options) >= 2, f"{where}: needs >= 2 options")
    require(all(nonblank(k) and nonblank(v) for k, v in options.items()), f"{where}: blank option")
    require(len(set(options.values())) == len(options), f"{where}: duplicate option text")
    accepted = ex["acceptedOptionIds"]
    require(isinstance(accepted, list) and len(accepted) == 1 and accepted[0] in options, f"{where}: exactly one accepted option")
    distractors = ex["distractorFeedback"]
    require(isinstance(distractors, dict) and set(distractors) == set(options) - {accepted[0]},
            f"{where}: distractorFeedback must cover every wrong option")
    require(all(nonblank(v) for v in distractors.values()), f"{where}: blank distractor feedback")


def validate_lesson(lesson, where):
    exact_keys(lesson, LESSON_KEYS, where)
    for key in ("id", "targetLanguage", "titleFr", "objectiveFr", "usageNoteFa"):
        require(nonblank(lesson[key]), f"{where}: blank {key}")
    turns = lesson["turns"]
    require(isinstance(turns, list) and 6 <= len(turns) <= 10, f"{where}: needs 6-10 turns")
    for i, turn in enumerate(turns):
        exact_keys(turn, {"id", "speaker", "french", "persian"}, f"{where}.turns[{i}]")
        require(all(nonblank(turn[k]) for k in turn), f"{where}.turns[{i}]: blank field")
    require(len({t["id"] for t in turns}) == len(turns), f"{where}: duplicate turn id")
    vocab = lesson["vocabulary"]
    require(isinstance(vocab, list) and 4 <= len(vocab) <= 6, f"{where}: needs 4-6 vocabulary entries")
    for i, pair in enumerate(vocab):
        exact_keys(pair, {"french", "persian"}, f"{where}.vocabulary[{i}]")
        require(nonblank(pair["french"]) and nonblank(pair["persian"]), f"{where}.vocabulary[{i}]: blank")
    questions = lesson["questions"]
    require(isinstance(questions, list) and len(questions) == 2, f"{where}: needs exactly 2 questions")
    for i, q in enumerate(questions):
        exact_keys(q, {"id", "exercise"}, f"{where}.questions[{i}]")
        require(nonblank(q["id"]) and isinstance(q["exercise"], dict) and q["id"] == q["exercise"].get("id"),
                f"{where}.questions[{i}]: id must equal exercise.id")
        validate_exercise(q["exercise"], lesson, f"{where}.questions[{i}].exercise")
    require(lesson["generation"] == "llm" and lesson["status"] == "draft", f"{where}: generation=llm, status=draft")


def validate_bundle(bundle):
    exact_keys(bundle, {"lessons"}, "bundle")
    lessons = bundle["lessons"]
    require(isinstance(lessons, list) and lessons, "bundle: needs at least one lesson")
    for i, lesson in enumerate(lessons):
        validate_lesson(lesson, f"lessons[{i}]")
    require(len({l["id"] for l in lessons}) == len(lessons), "bundle: duplicate lesson id")
    question_ids = [q["id"] for l in lessons for q in l["questions"]]
    require(len(set(question_ids)) == len(question_ids), "bundle: duplicate question id")


def main(argv):
    path = Path(argv[1]) if len(argv) > 1 else DEFAULT
    try:
        validate_bundle(json.loads(path.read_text(encoding="utf-8")))
    except (ValueError, json.JSONDecodeError) as error:
        print(f"INVALID {path}: {error}")
        return 1
    print(f"OK {path}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
