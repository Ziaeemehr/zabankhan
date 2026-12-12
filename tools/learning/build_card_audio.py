#!/usr/bin/env python3
"""Build bundled card recordings from the checked-in lesson examples.

Usage: python3 tools/learning/build_card_audio.py fr
Requires eSpeak NG and FFmpeg.
"""
import argparse
from concurrent.futures import ThreadPoolExecutor
import hashlib
import json
from pathlib import Path
import subprocess


def synthesize(language, text):
    wave = subprocess.run(
        ["espeak-ng", "--stdout", "-v", language, "-s", "150", "--stdin"],
        input=text.encode("utf-8"), capture_output=True, check=True,
    ).stdout
    return subprocess.run(
        ["ffmpeg", "-v", "error", "-f", "wav", "-i", "pipe:0", "-ac", "1",
         "-b:a", "24k", "-f", "mp3", "-map_metadata", "-1", "-write_xing", "0", "pipe:1"],
        input=wave, capture_output=True, check=True,
    ).stdout


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("language")
    language = parser.parse_args().language
    root = Path(__file__).resolve().parents[2] / "composeApp/src/commonMain/composeResources/files"
    examples = json.loads((root / "learning/card-examples.json").read_text())
    text = sorted({value for lesson, cards in examples.items() if lesson.startswith(language + ".")
                   for word, example in cards.items() for value in (word, example)})
    if not text:
        parser.error(f"no examples for {language}")
    output = root / language / "card-audio"
    output.mkdir(parents=True, exist_ok=True)
    offsets = {}
    with ThreadPoolExecutor(max_workers=4) as pool, (output / "clips.mp3pack").open("wb") as stream:
        for value, audio in zip(text, pool.map(lambda value: synthesize(language, value), text), strict=True):
            if not audio:
                raise RuntimeError(f"No audio generated for {value!r}")
            offsets[hashlib.sha256(value.encode("utf-8")).hexdigest()] = [stream.tell(), len(audio)]
            stream.write(audio)
    (output / "index.json").write_text(json.dumps(offsets, separators=(",", ":"), sort_keys=True) + "\n")
    print(f"{len(offsets)} clips, {(output / 'clips.mp3pack').stat().st_size:,} bytes")


if __name__ == "__main__":
    main()
