"""List short whole sentences of the video pronunciation packs that suit a dictation.

usage: candidates.py <packs dir> <VideoCatalog.kt> <out dir>
Writes <lang>.tsv: id, channel level, rank of the rarest word, words, seconds, channel, sentence.
"""
import collections
import glob
import html
import json
import re
import sys
from pathlib import Path

LANGS = ["fr", "en", "de", "es", "it", "ru"]
WORD = re.compile(r"[^\W\d_]+")
NOISE = re.compile(r"[\d>\[\]()\"«»„“”…♪*%/&:;]| - |\b(euh|uh|um|ähm|äh|bah|eh|hm|э)\b", re.I)


def channel_levels(catalog):
    return dict(re.findall(r'VideoChannel\("[^"]+",\s*"([^"]+)",\s*"([ABC][12][^"]*)"', catalog))


def sentences(pack):
    videos = json.loads((pack / "index.json").read_text())["videos"]
    found = {}
    for shard in glob.glob(str(pack / "shards" / "*.json")):
        for hits in json.loads(Path(shard).read_text()).values():
            for video, start, end, text in hits:
                found[(video, start)] = (end, re.sub(r"\s+", " ", html.unescape(text)).strip())
    return videos, found


def suits(text, seconds):
    words = WORD.findall(text)
    return (3 <= len(text.split()) <= 11 and text[-1] in ".!?" and text[0].isupper() and not NOISE.search(text)
            and any(c.islower() for c in text) and 1.0 <= seconds <= 7.5 and 1 <= len(words) / seconds <= 5
            and len(re.findall(r"[.!?]", text)) <= 2)


def main(packs, catalog, out):
    levels = channel_levels(Path(catalog).read_text())
    Path(out).mkdir(parents=True, exist_ok=True)
    for lang in LANGS:
        videos, found = sentences(Path(packs) / lang)
        counts = collections.Counter(w.lower() for _, t in found.values() for w in WORD.findall(t))
        rank = {w: i for i, (w, _) in enumerate(counts.most_common(), 1)}
        rows, seen = [], set()
        for (video, start), (end, text) in sorted(found.items()):
            channel = videos[video][1]
            level = levels.get(channel, "")
            seconds = (end - start) / 1000
            if not suits(text, seconds) or text.lower() in seen:
                continue
            seen.add(text.lower())
            worst = max(rank[w.lower()] for w in WORD.findall(text))
            if worst > 6000:
                continue
            rows.append((f"{videos[video][0]}@{start}-{end}", level, worst, len(text.split()), f"{seconds:.1f}", channel, text))
        rows.sort(key=lambda r: (r[1] or "D", r[2]))
        (Path(out) / f"{lang}.tsv").write_text("\n".join("\t".join(map(str, r)) for r in rows) + "\n")
        print(lang, len(rows), collections.Counter(r[1][:2] for r in rows).most_common())


if __name__ == "__main__":
    main(*sys.argv[1:])
