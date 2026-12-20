"""Validate the dialogue lessons (files/learning/index.json plus every unit file it lists) with the same rules as DialoguePreview.kt.

Usage: python3 tools/learning/validate_dialogues.py [path/to/index.json]
"""

import json
from pathlib import Path
import re
import sys

RESOURCES = Path(__file__).resolve().parents[2] / "composeApp/src/commonMain/composeResources"
DEFAULT = RESOURCES / "files/learning/index.json"
DRAWABLES = RESOURCES / "drawable"
MAX_IMAGE_BYTES = 60 * 1024
FILES = RESOURCES / "files"
MAX_GRAMMAR_TIPS = 3
SKILLS = ("comprehension", "grammar")
LESSON_KEYS = {"id", "targetLanguage", "titleFr", "objectiveFr", "turns", "vocabulary",
               "usageNoteFa", "questions", "generation", "status", "unitId", "order"}
UNIT_KEYS = {"id", "level", "titleFr", "titleFa", "order", "file"}
LEVELS = ("A1", "A2", "B1", "B2", "C1", "C2")
EXERCISE_KEYS = {"id", "revision", "level", "targetLanguage", "objective", "stimulus", "prompt",
                 "options", "acceptedOptionIds", "evidence", "feedback", "distractorFeedback"}
LOCALE_TAG = re.compile(r"[a-z]{2,3}(?:-[a-z0-9]{2,8})*")


def require(condition, message):
    if not condition:
        raise ValueError(message)


def nonblank(value):
    return isinstance(value, str) and bool(value.strip())


def exact_keys(obj, keys, where, optional=frozenset()):
    require(isinstance(obj, dict) and keys <= set(obj) <= keys | optional,
            f"{where}: required keys {sorted(keys)}, optional keys {sorted(optional)}, "
            f"got {sorted(obj) if isinstance(obj, dict) else obj!r}")


def check_locales(value, where):
    require(isinstance(value, dict) and nonblank(value.get("fa")), f"{where}: needs non-blank 'fa'")
    require(all(nonblank(k) and nonblank(v) for k, v in value.items()), f"{where}: blank locale or text")


def check_meaning_translations(value, where):
    require(isinstance(value, dict), f"{where}: expected an object of locale translations")
    for locale, translation in value.items():
        require(isinstance(locale, str) and LOCALE_TAG.fullmatch(locale) and locale != "fa",
                f"{where}: invalid translation locale {locale!r}")
        require(nonblank(translation), f"{where}: expected non-blank text for {locale!r}")


BLANK = "___"


def validate_reorder(ex, lesson, where):
    exact_keys(ex, {"id", "sentence", "tokens", "prompt"}, where)
    require(nonblank(ex["id"]) and nonblank(ex["sentence"]), f"{where}: id/sentence")
    check_locales(ex["prompt"], f"{where}.prompt")
    tokens = ex["tokens"]
    require(isinstance(tokens, list) and len(tokens) >= 3 and all(nonblank(t) and " " not in t for t in tokens),
            f"{where}: needs >= 3 tokens without spaces")
    require(sorted(tokens) == sorted(ex["sentence"].split(" ")), f"{where}: tokens must be the sentence words")
    require(" ".join(tokens) != ex["sentence"], f"{where}: tokens must be shuffled")
    require(any(ex["sentence"] in t["french"] for t in lesson["turns"]), f"{where}: sentence must quote a dialogue turn")


def validate_exercise(ex, lesson, where, quote_dialogue=True):
    exact_keys(ex, EXERCISE_KEYS, where, optional={"distractorFeedbackI18n"})
    require(nonblank(ex["id"]) and isinstance(ex["revision"], int) and ex["revision"] > 0, f"{where}: id/revision")
    require(nonblank(ex["level"]) and ex["targetLanguage"] == lesson["targetLanguage"], f"{where}: level/targetLanguage")
    for key in ("objective", "prompt", "feedback"):
        check_locales(ex[key], f"{where}.{key}")
    require(nonblank(ex["evidence"]) and ex["evidence"] in ex["stimulus"], f"{where}: evidence must be inside stimulus")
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
    translations = ex.get("distractorFeedbackI18n", {})
    require(isinstance(translations, dict) and translations.keys() <= distractors.keys(),
            f"{where}.distractorFeedbackI18n: expected an object keyed by wrong options")
    for option_id, localized_feedback in translations.items():
        check_meaning_translations(localized_feedback, f"{where}.distractorFeedbackI18n.{option_id}")
    # A stimulus with a blank is a fill-in-the-blank: the right option must complete a dialogue line.
    quoted = ex["stimulus"].replace(BLANK, options[accepted[0]]) if BLANK in ex["stimulus"] else ex["stimulus"]
    if quote_dialogue:
        require(any(quoted in t["french"] for t in lesson["turns"]), f"{where}: stimulus must quote a dialogue turn")


def string_list(value, where, minimum=0):
    require(isinstance(value, list) and len(value) >= minimum and all(nonblank(s) for s in value),
            f"{where}: expected at least {minimum} non-blank strings")
    require(len(set(value)) == len(value), f"{where}: duplicate values")


def validate_production(task, where):
    exact_keys(task, {"promptFr", "promptFa", "sampleAnswer", "checklistFr"}, where, optional={"hintFa"})
    require(all(nonblank(task[k]) for k in ("promptFr", "promptFa", "sampleAnswer")), f"{where}: blank text")
    require("hintFa" not in task or nonblank(task["hintFa"]), f"{where}: blank hint")
    string_list(task["checklistFr"], f"{where}.checklistFr", minimum=2)
    require(len(task["checklistFr"]) <= 4, f"{where}: at most 4 checklist items")


def validate_study(study, lesson, where):
    exact_keys(study, {"canDoFr", "goals", "production", "listening"}, where,
               optional={"reviewOf", "readingText", "speaking"})
    for key in ("canDoFr", "goals"):
        string_list(study[key], f"{where}.{key}", minimum=1)
    string_list(study.get("reviewOf", []), f"{where}.reviewOf")
    require(study.get("readingText") is None or nonblank(study["readingText"]), f"{where}.readingText: blank")
    validate_production(study["production"], f"{where}.production")
    if "speaking" in study:
        validate_production(study["speaking"], f"{where}.speaking")
    listening = study["listening"]
    exact_keys(listening, {"turnIds", "promptFr", "options", "correctOptionId"}, f"{where}.listening")
    string_list(listening["turnIds"], f"{where}.listening.turnIds", minimum=1)
    require(set(listening["turnIds"]) <= {t["id"] for t in lesson["turns"]}, f"{where}.listening: unknown turn")
    options = listening["options"]
    require(isinstance(options, dict) and len(options) >= 2 and all(nonblank(k) and nonblank(v) for k, v in options.items()),
            f"{where}.listening: at least 2 non-blank options")
    require(len(set(options.values())) == len(options), f"{where}.listening: duplicate options")
    require(nonblank(listening["promptFr"]) and listening["correctOptionId"] in options, f"{where}.listening: prompt/answer")


def grammar_note_ids(files_root, language):
    path = Path(files_root) / language / "grammar" / "notes.json"
    require(path.is_file(), f"no grammar notes for language {language!r} at {path}")
    return {n["id"] for n in json.loads(path.read_text(encoding="utf-8"))["notes"]}


def validate_grammar(lesson, where, known_notes):
    """Legacy grammarNoteId, grammarNoteIds and tip noteIds must all be real notes of the lesson's language."""
    ids = list(lesson.get("grammarNoteIds", []))
    require(isinstance(lesson.get("grammarNoteIds", []), list) and all(nonblank(i) for i in ids), f"{where}: grammarNoteIds must be non-blank strings")
    ids += [lesson["grammarNoteId"]] if "grammarNoteId" in lesson else []
    tips = lesson.get("grammarTips", [])
    require(isinstance(tips, list) and len(tips) <= MAX_GRAMMAR_TIPS, f"{where}: at most {MAX_GRAMMAR_TIPS} grammarTips")
    for i, tip in enumerate(tips):
        tip_where = f"{where}.grammarTips[{i}]"
        exact_keys(tip, {"tipFa", "examplesFr"}, tip_where, optional={"noteId", "tipI18n"})
        require(nonblank(tip["tipFa"]), f"{tip_where}: blank tipFa")
        check_meaning_translations(tip.get("tipI18n", {}), f"{tip_where}.tipI18n")
        require(isinstance(tip["examplesFr"], list) and tip["examplesFr"] and all(nonblank(e) for e in tip["examplesFr"]),
                f"{where}.grammarTips[{i}]: examplesFr must be a non-empty list of non-blank strings")
        if "noteId" in tip:
            require(nonblank(tip["noteId"]), f"{where}.grammarTips[{i}]: blank noteId")
            ids.append(tip["noteId"])
    if known_notes is not None:
        unknown = sorted(set(ids) - known_notes)
        require(not unknown, f"{where}: unknown grammar note ids {unknown}")


def validate_lesson(lesson, where, drawables=None, files_root=None):
    optional = {"level", "cover", "grammarNoteId", "grammarNoteIds", "grammarTips", "usageNoteI18n", "resourceTags", "study"}
    exact_keys(lesson, LESSON_KEYS, where, optional=optional)
    require(lesson.get("level", "A1") in LEVELS, f"{where}: invalid level")
    require(nonblank(lesson["unitId"]) and isinstance(lesson["order"], int) and lesson["order"] > 0, f"{where}: unitId/order")
    validate_grammar(lesson, where, grammar_note_ids(files_root, lesson["targetLanguage"]) if files_root else None)
    for key in ("cover", "grammarNoteId"):
        if key in lesson:
            require(nonblank(lesson[key]), f"{where}: blank {key}")
    for key in ("id", "targetLanguage", "titleFr", "objectiveFr", "usageNoteFa"):
        require(nonblank(lesson[key]), f"{where}: blank {key}")
    check_meaning_translations(lesson.get("usageNoteI18n", {}), f"{where}.usageNoteI18n")
    turns = lesson["turns"]
    require(isinstance(turns, list) and 6 <= len(turns) <= 10, f"{where}: needs 6-10 turns")
    for i, turn in enumerate(turns):
        turn_where = f"{where}.turns[{i}]"
        exact_keys(turn, {"id", "speaker", "french", "persian"}, turn_where, optional={"image", "persianI18n"})
        require(all(nonblank(v) for k, v in turn.items() if k != "persianI18n"), f"{turn_where}: blank field")
        check_meaning_translations(turn.get("persianI18n", {}), f"{turn_where}.persianI18n")
        if "image" in turn and drawables is not None:
            files = [f for ext in ("jpg", "webp") if (f := drawables / f"lessonimg_{turn['image']}.{ext}").is_file()]
            require(files, f"{where}.turns[{i}]: image {turn['image']!r} not found as drawable/lessonimg_<key>.jpg|webp")
            require(files[0].stat().st_size <= MAX_IMAGE_BYTES, f"{where}.turns[{i}]: image {files[0].name} is over 60 KB")
    require(len({t["id"] for t in turns}) == len(turns), f"{where}: duplicate turn id")
    vocab = lesson["vocabulary"]
    require(isinstance(vocab, list) and len(vocab) >= 4, f"{where}: needs at least 4 vocabulary entries")
    for i, pair in enumerate(vocab):
        pair_where = f"{where}.vocabulary[{i}]"
        exact_keys(pair, {"french", "persian"}, pair_where, optional={"persianI18n"})
        require(nonblank(pair["french"]) and nonblank(pair["persian"]), f"{pair_where}: blank")
        check_meaning_translations(pair.get("persianI18n", {}), f"{pair_where}.persianI18n")
    questions = lesson["questions"]
    require(isinstance(questions, list) and len(questions) >= 2, f"{where}: needs at least 2 questions")
    for i, q in enumerate(questions):
        # Exactly one of "exercise" (choice / fill-in-the-blank) or "reorder", plus an optional skill.
        kind = "reorder" if isinstance(q, dict) and "reorder" in q else "exercise"
        exact_keys(q, {"id", kind} | (set(q) & {"skill", "noteId"}) if isinstance(q, dict) else set(), f"{where}.questions[{i}]")
        require(q.get("skill", "comprehension") in SKILLS, f"{where}.questions[{i}]: skill must be one of {SKILLS}")
        require(nonblank(q["id"]) and isinstance(q[kind], dict) and q["id"] == q[kind].get("id"),
                f"{where}.questions[{i}]: id must equal {kind}.id")
        if "noteId" in q:
            validate_grammar_question(q, kind, lesson, f"{where}.questions[{i}]")
        (validate_reorder if kind == "reorder" else validate_exercise)(q[kind], lesson, f"{where}.questions[{i}].{kind}")
    require(lesson["generation"] == "llm" and lesson["status"] == "draft", f"{where}: generation=llm, status=draft")
    if lesson.get("study") is not None:
        validate_study(lesson["study"], lesson, f"{where}.study")


def validate_grammar_question(q, kind, lesson, where):
    """Adaptive-practice standard section 4, applied only to questions that carry noteId."""
    notes = set(lesson.get("grammarNoteIds", [])) | {t.get("noteId") for t in lesson.get("grammarTips", []) if isinstance(t, dict)}
    require(q["noteId"] in notes, f"{where}: noteId {q['noteId']!r} not in the lesson's grammar notes")
    require(q.get("skill") == "grammar" and kind == "exercise", f"{where}: noteId needs skill=grammar and a choice question")
    ex = q["exercise"]
    require(nonblank(ex["feedback"].get("fa")), f"{where}: feedback.fa required")
    require(len(ex["options"]) == 3, f"{where}: grammar questions need exactly 3 options")


def validate_unit(unit, where):
    exact_keys(unit, UNIT_KEYS, where, optional={"cover", "titleI18n", "reviewQuestions", "assessmentQuestions", "midcourseQuestions"})
    require(unit["level"] in LEVELS, f"{where}: invalid level")
    require(all(nonblank(unit[k]) for k in ("id", "titleFr", "titleFa", "file")), f"{where}: blank field")
    check_meaning_translations(unit.get("titleI18n", {}), f"{where}.titleI18n")
    require(".." not in unit["file"] and not unit["file"].startswith("/"), f"{where}: file must be relative")
    require(isinstance(unit["order"], int) and unit["order"] > 0, f"{where}: order")
    require("cover" not in unit or nonblank(unit["cover"]), f"{where}: blank cover")


def validate_bundle(bundle, drawables=None, files_root=None):
    exact_keys(bundle, {"units", "lessons"}, "bundle")
    units = bundle["units"]
    require(isinstance(units, list) and units, "bundle: needs at least one unit")
    for i, unit in enumerate(units):
        validate_unit(unit, f"units[{i}]")
    level_of = {u["id"]: u["level"] for u in units}
    require(len(level_of) == len(units), "bundle: duplicate unit id")
    lessons = bundle["lessons"]
    require(isinstance(lessons, list) and lessons, "bundle: needs at least one lesson")
    for i, lesson in enumerate(lessons):
        validate_lesson(lesson, f"lessons[{i}]", drawables, files_root)
    require(len({l["id"] for l in lessons}) == len(lessons), "bundle: duplicate lesson id")
    for l in lessons:
        require(l["unitId"] in level_of, f"{l['id']}: unknown unitId {l['unitId']}")
        require(l.get("level", "A1") == level_of[l["unitId"]], f"{l['id']}: level differs from unit level")
    orders = [(l["unitId"], l["order"]) for l in lessons]
    require(len(set(orders)) == len(orders), "bundle: duplicate lesson order within unit")
    require({l["unitId"] for l in lessons} == set(level_of), "bundle: every unit needs at least one lesson")
    question_ids = [q["id"] for l in lessons for q in l["questions"]]
    for unit in units:
        unit_lessons = [l for l in lessons if l["unitId"] == unit["id"]]
        languages = {l["targetLanguage"] for l in unit_lessons}
        require(len(languages) == 1, f"{unit['id']}: unit lessons must share a target language")
        context = {"targetLanguage": next(iter(languages)), "turns": []}
        for key in ("reviewQuestions", "assessmentQuestions", "midcourseQuestions"):
            require(isinstance(unit.get(key, []), list), f"{unit['id']}.{key}: expected a list")
            for i, question in enumerate(unit.get(key, [])):
                where = f"{unit['id']}.{key}[{i}]"
                exact_keys(question, {"id", "exercise"}, where, optional={"skill"})
                require(nonblank(question["id"]) and question["id"] == question["exercise"].get("id"), f"{where}: id mismatch")
                require(question.get("skill", "comprehension") in SKILLS, f"{where}: invalid skill")
                validate_exercise(question["exercise"], context, f"{where}.exercise", quote_dialogue=False)
                require(question["exercise"]["level"] == unit["level"], f"{where}: incorrect level")
                question_ids.append(question["id"])
    order_by_unit = {u["id"]: (LEVELS.index(u["level"]), u["order"]) for u in units}
    previous = {}
    for lesson in sorted(lessons, key=lambda l: (*order_by_unit[l["unitId"]], l["order"])):
        language = lesson["targetLanguage"]
        earlier = previous.setdefault(language, set())
        require(set((lesson.get("study") or {}).get("reviewOf", [])) <= earlier,
                f"{lesson['id']}.study.reviewOf: references must be earlier lessons in the same language")
        earlier.add(lesson["id"])
    require(len(set(question_ids)) == len(question_ids), "bundle: duplicate question id")


def load_bundle(index_path):
    """Merge the index and its unit files into the {"units", "lessons"} shape validate_bundle checks."""
    index_path = Path(index_path)
    index = json.loads(index_path.read_text(encoding="utf-8"))
    exact_keys(index, {"units"}, "index")
    require(isinstance(index["units"], list), "index: units must be a list")
    lessons = []
    for unit in index["units"]:
        require(isinstance(unit, dict) and nonblank(unit.get("file")), "index: every unit needs a file")
        path = index_path.parent / unit["file"]
        require(path.is_file(), f"{unit.get('id')}: missing unit file {unit['file']}")
        unit_file = json.loads(path.read_text(encoding="utf-8"))
        exact_keys(unit_file, {"lessons"}, unit["file"])
        require(isinstance(unit_file["lessons"], list), f"{unit['file']}: lessons must be a list")
        require(all(isinstance(l, dict) and l.get("unitId") == unit.get("id") for l in unit_file["lessons"]),
                f"{unit['file']}: every lesson must belong to unit {unit.get('id')}")
        lessons += unit_file["lessons"]
    return {"units": index["units"], "lessons": lessons}


def main(argv):
    path = Path(argv[1]) if len(argv) > 1 else DEFAULT
    try:
        validate_bundle(load_bundle(path), DRAWABLES, FILES)
    except (ValueError, json.JSONDecodeError) as error:
        print(f"INVALID {path}: {error}")
        return 1
    print(f"OK {path}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
