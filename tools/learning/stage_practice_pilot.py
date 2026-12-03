#!/usr/bin/env python3
"""Stage the learning pilot in a debug checkout without editing catalog entries by hand."""
import json

from audit_practice_pilot import PILOT, RESOURCES
from validate_dialogues import load_bundle, validate_bundle


def main():
    directory = RESOURCES / "files/learning"
    index = directory / "index.json"
    baseline = load_bundle(index)
    staged = {}
    units, lessons = [], []
    for level in ("a1", "a2", "b1"):
        bundle = load_bundle(PILOT / f"{level}-index.json")
        for unit in bundle["units"]:
            destination = f"{level}/{unit['id']}.json"
            staged[destination] = (PILOT / unit["file"]).read_bytes()
            units.append({**unit, "file": destination})
        lessons.extend(bundle["lessons"])

    pilot_ids = {unit["id"] for unit in units}
    assembled = {
        "units": [unit for unit in baseline["units"] if unit["id"] not in pilot_ids] + units,
        "lessons": [lesson for lesson in baseline["lessons"] if lesson["unitId"] not in pilot_ids] + lessons,
    }
    validate_bundle(assembled, RESOURCES / "drawable", RESOURCES / "files")
    for destination, contents in staged.items():
        path = directory / destination
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(contents)
    index.write_text(
        json.dumps({"units": assembled["units"]}, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(f"Staged {len(lessons)} pilot lessons in {len(units)} units.")


if __name__ == "__main__":
    main()
