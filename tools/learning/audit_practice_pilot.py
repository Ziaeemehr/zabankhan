#!/usr/bin/env python3
"""Check cross-file coverage and display what is available in the learning pilot."""
import json
import re
from pathlib import Path
from urllib.parse import parse_qs, urlsplit

from validate_dialogues import load_bundle, validate_bundle

ROOT = Path(__file__).resolve().parents[2]
PILOT = ROOT / "tools/learning/drafts/practice-pilot"
RESOURCES = ROOT / "composeApp/src/commonMain/composeResources"
COVER_MAP = ROOT / "composeApp/src/commonMain/kotlin/com/ziaee/zabankhan/learning/LessonImages.kt"


FRENCH_WORD = re.compile(r"[^\W\d_]+(?:[’'-][^\W\d_]+)*")
DIALOGUE_WORDS = {"A1": (25, 65), "A2": (65, 110), "B1": (140, 195)}
READING_WORDS = {"A1": (1, 45), "A2": (60, 95), "B1": (150, 200)}


def check_lesson_length(lesson):
    level = lesson["level"]
    dialogue = sum(len(FRENCH_WORD.findall(turn["french"])) for turn in lesson["turns"])
    reading = len(FRENCH_WORD.findall((lesson.get("study") or {}).get("readingText", "")))
    for kind, count, (minimum, maximum) in (
        ("dialogue", dialogue, DIALOGUE_WORDS[level]),
        ("reading", reading, READING_WORDS[level]),
    ):
        if kind == "reading" and level == "A1" and count == 0:
            continue
        if not minimum <= count <= maximum:
            raise ValueError(f"{lesson['id']}: {kind} has {count} words; expected {minimum}–{maximum}")
    return dialogue, reading


def is_youtube(item):
    url = urlsplit(item["url"])
    return (
        item["kind"] == "video"
        and url.hostname in ("www.youtube.com", "youtube.com")
        and url.path == "/watch"
        and any(len(id_) == 11 for id_ in parse_qs(url.query).get("v", []))
    )


def main():
    keep = json.loads((RESOURCES / "files/learning/keep-items.json").read_text(encoding="utf-8"))
    by_lesson = {}
    for item in keep["entries"]:
        for lesson_id in item.get("lessonIds", []):
            by_lesson.setdefault(lesson_id, []).append(item)

    cover_map = COVER_MAP.read_text(encoding="utf-8")
    print("Level  Units  Lessons  Review  Assessment  YouTube lessons  Prior-lesson links")
    for level in ("A1", "A2", "B1"):
        bundle = load_bundle(PILOT / f"{level.lower()}-index.json")
        validate_bundle(bundle, RESOURCES / "drawable", RESOURCES / "files")
        units, lessons = bundle["units"], bundle["lessons"]
        youtube_count = 0
        for lesson in lessons:
            check_lesson_length(lesson)
            id_ = lesson["id"]
            study = lesson["study"]
            if not all(study.get(kind, {}).get("hintFa") for kind in ("production", "speaking")):
                raise ValueError(f"{id_}: missing practice hints")
            dialogue = {turn["french"] for turn in lesson["turns"]}
            tips = lesson.get("grammarTips", [])
            if not tips or any(
                not any(example in turn for turn in dialogue)
                for tip in tips for example in tip["examplesFr"]
            ):
                raise ValueError(f"{id_}: grammar tip must quote the lesson dialogue")
            key = lesson["cover"]
            if f'"{key}" -> Res.drawable.lesson_{key}' not in cover_map:
                raise ValueError(f"{id_}: unregistered cover")
            if not (RESOURCES / "drawable" / f"lesson_{key}.jpg").is_file():
                raise ValueError(f"{id_}: missing cover file")
            resources = by_lesson.get(id_, [])
            if not resources:
                raise ValueError(f"{id_}: missing curated resource")
            youtube_count += any(is_youtube(item) for item in resources)

        for unit in units:
            if not unit.get("reviewQuestions") or not unit.get("assessmentQuestions"):
                raise ValueError(f"{unit['id']}: missing independent review or assessment")
        review = sum(len(unit["reviewQuestions"]) for unit in units)
        assessment = sum(len(unit["assessmentQuestions"]) for unit in units)
        prior = sum(bool(lesson["study"].get("reviewOf")) for lesson in lessons)
        print(f"{level:<5} {len(units):>5} {len(lessons):>8} {review:>7} {assessment:>11} {youtube_count:>16} {prior:>18}")


if __name__ == "__main__":
    main()
