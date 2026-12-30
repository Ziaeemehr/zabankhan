"""Build files/<lang>/dictation.json from the picks and what was heard in the audio.

usage: build.py <lang> <picks.json> <candidates.tsv> <heard.json> <drop.txt> <VideoCatalog.kt> <out.json>
Sentences that were right in the audio come first, then captions nobody listened to; in both, teaching channels lead.
Lessons of <out.json> that are not in the picks stay; the new ones follow those of their level. Only a language named in topics.json has its own topics.
Record the voices again with voices.py when sentences change.
drop.txt holds the start of sentences rejected by a reader, one a line.
"""
import json
import re
import sys
from pathlib import Path

SIZE = 5
# Median distance between captions and speech in the sentences that were heard; the app adds 250 ms before the start.
CAPTION_START, CAPTION_END = -300, 250


def main(lang, picks, tsv, heard, drop, catalog, out):
    rows = {r.split("\t")[0]: r.rstrip("\n").split("\t") for r in open(tsv)}
    texts = {k: r[-1] for k, r in rows.items()}
    # A channel without a category in the catalog is a teaching channel.
    other = {m[1] for m in re.finditer(r'VideoChannel\("[^"]+",\s*"([^"]+)".*category = "(?!education)', Path(catalog).read_text())}
    heard = json.loads(Path(heard).read_text())
    dropped = tuple(x.strip() for x in Path(drop).read_text().splitlines() if x.strip()) if Path(drop).exists() else ()
    topics = json.loads((Path(__file__).parent / "topics.json").read_text())
    names = {level: {t[0]: t for t in topics.get(level, []) + topics.get(lang, {}).get(level, [])} for level in ("a1", "a2", "b1", "b2")}
    lessons, short, unheard = [], [], 0
    for level, topics in json.loads(Path(picks).read_text()).items():
        for topic in topics:
            good = []
            for s in topic["sentences"]:
                text = texts[s["id"]]
                video, span = s["id"].rsplit("@", 1)
                start, end = map(int, span.split("-"))
                clip = heard.get(s["id"]) or {"ok": True, "start": max(0, start + CAPTION_START), "end": end + CAPTION_END}
                if not clip["ok"] or (dropped and text.startswith(dropped)) or not 500 <= clip["end"] - clip["start"] <= 9000:
                    continue
                meanings = {k: s[k].strip() for k in ("fa", "en") if s.get(k, "").strip()}
                good.append({"text": text.replace(" ,", ","), "videoId": video,
                             "startMs": clip["start"], "endMs": clip["end"], "meanings": meanings, "_order": (s["id"] not in heard, rows[s["id"]][5] in other)})
            good.sort(key=lambda g: g["_order"])
            unheard += sum(g.pop("_order")[0] for g in good[:SIZE]) if good else 0
            for g in good:
                g.pop("_order", None)
            if len(good) < SIZE:
                short.append(f"{level}.{topic['topic']}:{len(good)}")
                if len(good) < 3:
                    continue
            chosen = sorted(good[:SIZE], key=lambda g: len(g["text"].split()))
            _, fa, en, picture = names[level][topic["topic"]]
            lessons.append({"id": f"{lang}.{level}.{topic['topic']}", "level": level.upper(), "title": topic["title"],
                            "titles": {"fa": fa, "en": en}, "picture": picture, "sentences": chosen})
    if Path(out).exists():
        fresh = {x["id"]: x for x in lessons}
        kept = [fresh.pop(x["id"], x) for x in json.loads(Path(out).read_text())["lessons"]]
        lessons = sorted(kept + list(fresh.values()), key=lambda x: x["level"])
    Path(out).write_text(json.dumps({"lessons": lessons}, ensure_ascii=False, separators=(",", ":")) + "\n")
    print(lang, len(lessons), "lessons,", sum(len(x["sentences"]) for x in lessons), "sentences,", unheard, "only from captions; short:", " ".join(short) or "none")


if __name__ == "__main__":
    main(*sys.argv[1:])
