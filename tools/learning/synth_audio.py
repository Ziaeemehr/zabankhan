#!/usr/bin/env python3
"""Synthesize per-turn French audio for learning drills with the local XTTS server.

Reads a lesson draft JSON (same shape as composeResources/files/learning units or
tools/learning/drafts/exam/*.json), synthesizes every turn with a voice chosen per
speaker, and writes one MP3 per turn plus a manifest.json (sha256, bytes, duration).

Usage:
  python3 tools/learning/synth_audio.py DRAFT.json OUT_DIR [--url http://127.0.0.1:8020] [--rate-percent 0]

Requires the XTTS server to be running (`xtts-on`). Output is maintainer-side only;
the app never calls the server.
"""
import argparse
import base64
import hashlib
import json
import pathlib
import re
import tempfile
import urllib.request

from validate_dialogues import load_bundle

FEMALE_VOICES = ["Ana Florence", "Sofia Hellen"]
MALE_VOICES = ["Damien Black", "Viktor Eka"]
VARIED_FEMALE_VOICES = FEMALE_VOICES + ["Daisy Studious"]
VARIED_MALE_VOICES = MALE_VOICES + ["Andrew Chipper"]
# Cast station and other announcements as female narrators.
# Speaker names used in lesson drafts; unknown names fail loudly so a new speaker gets a voice on purpose.
FEMALE = {"Lina", "Inès", "Maya", "Zoé", "Nora", "Mina", "Sara", "Nina", "Serveuse", "Employée", "Léa", "Camille", "Emma", "Lila", "Nadia", "Samira", "Accueil", "Affiche", "Annonce en gare", "Ava", "Zoe", "Mia", "Server", "Anna", "Ella", "Kate", "Lena", "Lily", "Priya", "Rosa", "Rose", "Sofia", "Dr Patel"}
MALE = {"Paul", "Hugo", "Amir", "Yanis", "Nabil", "Noé", "Marchand", "Adam", "Malik", "Éric", "Thomas", "Passant", "Sami", "Léo", "Éli", "Tom", "Agent", "Samir", "Romain", "Émile", "Sam", "Ben", "Rob", "Leo", "Alex", "Arman", "Dan", "Daniel", "David", "Eli", "Eric", "Ethan", "Evan", "Jordan", "Luis", "Marcus", "Mark", "Martin", "Noah", "Omar"}


def voice_for(speaker: str, used: dict[str, str], lesson_index: int = 0, *, varied: bool = False) -> str:
    """Rotate by authored lesson order; keep each character stable within a lesson.

    Female speakers get a female voice, male a male one; two speakers of one gender in a lesson get different voices."""
    if speaker in used:
        return used[speaker]
    if speaker in FEMALE:
        pool = VARIED_FEMALE_VOICES if varied else FEMALE_VOICES
    elif speaker in MALE:
        pool = VARIED_MALE_VOICES if varied else MALE_VOICES
    else:
        raise SystemExit(f"unknown speaker gender: {speaker}")
    offset = lesson_index % len(pool)
    pool = pool[offset:] + pool[:offset]
    taken = set(used.values())
    available = [v for v in pool if v not in taken]
    if not available:
        raise SystemExit(f"not enough distinct voices for speaker: {speaker}")
    used[speaker] = available[0]
    return used[speaker]


def post(url: str, payload: dict) -> dict:
    req = urllib.request.Request(
        url + "/synthesize",
        data=json.dumps(payload).encode("utf-8"),
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=600) as resp:
        return json.loads(resp.read().decode("utf-8"))


def write_atomic(path, data):
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as handle:
        temp = pathlib.Path(handle.name)
    try:
        temp.write_bytes(data)
        temp.chmod(0o644)
        temp.replace(path)
    finally:
        temp.unlink(missing_ok=True)


def write_json(path, value):
    data = json.dumps(value, ensure_ascii=False, indent=2) + "\n"
    write_atomic(path, data.encode("utf-8"))


def audio_digest(data):
    return hashlib.sha256(data).hexdigest()


def synthesize(draft, out, url, rate, *, level=None, varied=False, send=None, recast=None):
    lessons = draft.get("lessons", [])
    if not lessons:
        raise ValueError("No lessons to synthesize")

    jobs = []
    seen = set()
    for lesson_index, lesson in enumerate(lessons):
        cast = {}
        if level and lesson.get("level") != level:
            raise ValueError(f"{lesson['id']}: expected lesson level {level}")
        for turn in lesson["turns"]:
            key = (lesson["id"], turn["id"])
            if key in seen or not all(re.fullmatch(r"[a-zA-Z0-9][a-zA-Z0-9._-]*", value) for value in key):
                raise ValueError(f"Invalid or duplicate lesson turn: {key}")
            seen.add(key)
            speaker = turn["speaker"]
            voice = voice_for(speaker, cast, lesson_index, varied=varied)
            if recast:
                voice = recast(lesson["id"], speaker, voice)
            payload = dict(text=turn["french"], speaker=voice,
                           rate_percent=rate, language=lesson["targetLanguage"])
            jobs.append((lesson, turn, payload))

    if not jobs:
        raise ValueError("No turns to synthesize")
    out.mkdir(parents=True, exist_ok=True)
    checkpoint = out / "progress.json"
    progress = json.loads(checkpoint.read_text(encoding="utf-8")) if level and checkpoint.exists() else {}
    clips = []
    for lesson, turn, payload in jobs:
        stem = f'{lesson["id"]}.{turn["id"]}'
        identity = audio_digest(json.dumps(payload, sort_keys=True, ensure_ascii=False).encode("utf-8"))
        progress_key = f"{stem}/{identity}"
        cached = progress.get(progress_key)
        if cached:
            path = out / cached["file"]
            if path.is_file() and audio_digest(path.read_bytes()) == cached["sha256"]:
                clips.append(cached)
                continue

        res = (send or post)(url, payload)
        data = base64.b64decode(res["audio_b64"], validate=True)
        sentences = res.get("sentences", [])
        duration = round(sentences[-1]["offset_ms"] + sentences[-1]["duration_ms"]) if sentences else 0
        if not data or duration <= 0:
            raise ValueError(f"{stem}: XTTS returned empty or untimed audio")
        sha = audio_digest(data)
        name = f"{stem}.{sha[:16]}.mp3" if level else f"{stem}.mp3"
        write_atomic(out / name, data)
        clip = {
            "lesson": lesson["id"],
            "turn": turn["id"],
            "speaker": turn["speaker"],
            "voice": payload["speaker"],
            "file": name,
            "bytes": len(data),
            "sha256": sha,
            "durationMs": duration,
        }
        if level:
            clip["unit"] = lesson["unitId"]
            progress[progress_key] = clip
            write_json(checkpoint, progress)
        clips.append(clip)
        print(f"{len(clips)}/{len(jobs)} {name} {len(data)} bytes", flush=True)

    manifest = {"level": level} if level else {"draft": draft.get("id")}
    write_json(out / "manifest.json", dict(manifest, clips=clips))
    print("done:", len(clips), "clips ->", out)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("draft", type=pathlib.Path)
    parser.add_argument("out_dir", type=pathlib.Path)
    parser.add_argument("--index", action="store_true", help="Read a learning index and its unit files")
    parser.add_argument("--url", default="http://127.0.0.1:8020")
    parser.add_argument("--rate-percent", type=int, default=0,
                        help="Rate adjustment sent to XTTS (0 uses the server default)")
    parser.add_argument("--level", choices=("A1", "A2", "B1", "B2", "C1", "C2"),
                        help="Write a level manifest with resumable, versioned clip files")
    parser.add_argument("--varied", action="store_true", help="Rotate six voices across lessons")
    args = parser.parse_args()
    draft = load_bundle(args.draft) if args.index else json.loads(args.draft.read_text(encoding="utf-8"))
    synthesize(draft, args.out_dir, args.url, args.rate_percent, level=args.level, varied=args.varied)


if __name__ == "__main__":
    main()
