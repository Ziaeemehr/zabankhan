#!/usr/bin/env python3
"""Builds the bundled alphabet lesson from content.py and pictures.py.

  uv run --with edge-tts,pillow tools/alphabet/build.py

Writes files/alphabet/<lang>/{lesson.json,*.mp3} and drawable/alphabet_*.webp. Needs ffmpeg.
Existing clips and pictures are kept; delete one to make it again.
"""
import asyncio
import io
import json
import pathlib
import re
import subprocess
import unicodedata
import urllib.error
import urllib.parse
import urllib.request

import content
from pictures import PICTURES, SOURCE

RESOURCES = pathlib.Path(__file__).resolve().parents[2] / "composeApp/src/commonMain/composeResources"


def clip_name(kind, text):
    """An ASCII file name that stays the same when cards move."""
    return kind + "-" + "-".join(f"{ord(c):x}" for c in unicodedata.normalize("NFC", text))


def card(line, clips):
    upper, lower, name, sound_fa, sound_en, word, meaning_fa, meaning_en, picture, tip_fa, tip_en = line.split("|")
    assert picture in PICTURES, picture
    out = {"upper": upper, "word": word, "wordAudio": clip_name("w", word), "picture": picture,
           "fa": {"sound": sound_fa, "meaning": meaning_fa, "tip": tip_fa},
           "en": {"sound": sound_en, "meaning": meaning_en, "tip": tip_en}}
    clips[out["wordAudio"]] = word
    if lower:
        out |= {"lower": lower, "name": name, "nameAudio": clip_name("n", name)}
        clips[out["nameAudio"]] = content.SPOKEN.get(("ru", name), name)  # only Russian cards carry a name
    return out


def lesson(lang):
    clips = {}
    source = content.RUSSIAN if lang == "ru" else content.SOUNDS[lang]
    stations = [[card(line, clips) for line in part.strip().splitlines()] for part in source.split("#")]
    if lang == "ru":
        letters = [{"letter": c["upper"] + c["lower"], "name": c["name"], "audio": c["nameAudio"]}
                   for c in sum(stations, [])]
        letters.sort(key=lambda c: "АБВГДЕЁЖЗИЙКЛМНОПРСТУФХЦЧШЩЪЫЬЭЮЯ".index(c["letter"][0]))
    else:
        letters = []
        for pair in content.NAMES[lang].split():
            letter, name = pair.split(":")
            name = name.replace("_", " ")
            # The bare letter is the safest text: "cu" and "Pe" were spelled out and "Ix" was read as nine.
            clips[clip_name("n", letter)] = content.SPOKEN.get((lang, letter), letter)
            letters.append({"letter": letter + ("" if letter == "ß" else letter.lower()), "name": "" if lang == "en" else name,
                            "audio": clip_name("n", letter)})
    return {"stations": stations, "letters": letters}, clips


async def record(text, voice, path):
    import edge_tts
    bare = text.replace("\u0301", "")
    rate = "-45%" if len(bare) == 1 and bare.upper() in "AEIOUÄÖÜАЕЁИОУЫЭЮЯ" else "-10%"  # a lone vowel is over in a blink
    for attempt in range(6):
        try:
            data = b"".join([c["data"] async for c in edge_tts.Communicate(text, voice, rate=rate).stream()
                             if c["type"] == "audio"])
            break
        except edge_tts.exceptions.EdgeTTSException:  # the service drops connections now and then
            await asyncio.sleep(2 + 2 * attempt)
    else:
        raise RuntimeError(f"no audio: {text!r}")
    trim = "silenceremove=start_periods=1:start_threshold=-55dB:start_silence=%s"
    speech = subprocess.run(["ffmpeg", "-v", "error", "-i", "pipe:0", "-af",
                             f"{trim % 0.12},areverse,{trim % 0.2},areverse,apad=pad_dur=0.05",
                             "-ac", "1", "-ar", "24000", "-f", "wav", "pipe:1"], input=data, check=True, capture_output=True).stdout
    # The voices differ by up to 15 dB; bring every clip to the same level without clipping.
    levels = subprocess.run(["ffmpeg", "-i", "pipe:0", "-af", "volumedetect", "-f", "null", "-"],
                            input=speech, check=True, capture_output=True, text=False).stderr.decode()
    mean, peak = (float(re.search(rf"{key}_volume: (\S+) dB", levels)[1]) for key in ("mean", "max"))
    gain = min(-20 - mean, -1 - peak)
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", "pipe:0", "-af", f"volume={gain:.1f}dB", "-b:a", "48k",
                    "-map_metadata", "-1", str(path)], input=speech, check=True)


def picture(name):
    """The 256 px original as WebP; two sources are placed side by side."""
    from PIL import Image

    def fetch(folder):
        stem = folder.lower().replace(" ", "_")
        # People come in skin tones, with one more folder.
        for path in (f"{folder}/3D/{stem}_3d.png", f"{folder}/Default/3D/{stem}_3d_default.png"):
            try:
                with urllib.request.urlopen(SOURCE + urllib.parse.quote(path), timeout=20) as reply:
                    return Image.open(io.BytesIO(reply.read())).convert("RGBA")
            except urllib.error.HTTPError as error:
                if error.code != 404:
                    raise
        raise RuntimeError(f"no picture: {folder}")

    source = PICTURES[name]
    if isinstance(source, str):
        image = fetch(source)
    else:
        image = Image.new("RGBA", (256, 256))
        for folder, corner in zip(source, ((0, 0), (86, 86))):
            part = fetch(folder).resize((170, 170), Image.LANCZOS)
            image.alpha_composite(part, corner)
    image.save(RESOURCES / "drawable" / f"alphabet_{name}.webp", quality=86, method=6)


async def build(lang, voice):
    folder = RESOURCES / "files/alphabet" / lang
    folder.mkdir(parents=True, exist_ok=True)
    data, clips = lesson(lang)
    (folder / "lesson.json").write_text(json.dumps(data, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    for old in folder.glob("*.mp3"):
        if old.stem not in clips:
            old.unlink()
    for name, text in clips.items():
        path = folder / f"{name}.mp3"
        if not path.exists():
            await record(text, voice, path)
    print(lang, [len(s) for s in data["stations"]], len(data["letters"]), "letters,", len(clips), "clips", flush=True)


async def main():
    used = {c["picture"] for lang in content.VOICES for part in lesson(lang)[0]["stations"] for c in part}
    assert used == set(PICTURES), used ^ set(PICTURES)
    for name in PICTURES:
        if not (RESOURCES / "drawable" / f"alphabet_{name}.webp").exists():
            picture(name)
    await asyncio.gather(*(build(lang, voice) for lang, voice in content.VOICES.items()))


if __name__ == "__main__":
    asyncio.run(main())
