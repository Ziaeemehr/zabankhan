"""One-shot migration: split the single dialogues.json bundle into files/learning/index.json
plus one file per unit (files/learning/<level>/<unitId>.json). Content is copied verbatim.

Usage: python3 tools/learning/split_dialogues.py [old/dialogues.json]
"""

import json
from pathlib import Path
import sys

LEARNING = Path(__file__).resolve().parents[2] / "composeApp/src/commonMain/composeResources/files/learning"


def dump(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def split(source, root=LEARNING):
    bundle = json.loads(source.read_text(encoding="utf-8"))
    units = []
    for unit in bundle["units"]:
        file = f"{unit['level'].lower()}/{unit['id']}.json"
        dump(root / file, {"lessons": [l for l in bundle["lessons"] if l["unitId"] == unit["id"]]})
        units.append({**unit, "file": file})
    dump(root / "index.json", {"units": units})


if __name__ == "__main__":
    split(Path(sys.argv[1]) if len(sys.argv) > 1 else LEARNING / "previews/dialogues.json")
