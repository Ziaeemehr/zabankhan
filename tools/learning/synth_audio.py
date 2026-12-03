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
import urllib.request

from validate_dialogues import load_bundle

FEMALE_VOICES = ["Ana Florence", "Sofia Hellen"]
MALE_VOICES = ["Damien Black", "Viktor Eka"]
# Accueil and Affiche are deliberately cast as female narrators.
# Speaker names used in lesson drafts; unknown names fail loudly so a new speaker gets a voice on purpose.
FEMALE = {"Lina", "Inès", "Maya", "Zoé", "Nora", "Mina", "Sara", "Nina", "Serveuse", "Employée", "Léa", "Camille", "Emma", "Lila", "Nadia", "Samira", "Accueil", "Affiche"}
MALE = {"Paul", "Hugo", "Amir", "Yanis", "Nabil", "Noé", "Marchand", "Adam", "Malik", "Éric", "Thomas", "Passant", "Sami", "Léo", "Éli", "Tom", "Agent", "Samir", "Romain", "Émile"}


def voice_for(speaker: str, used: dict[str, str], lesson_index: int = 0) -> str:
    """Rotate by authored lesson order; keep each character stable within a lesson.

    Female speakers get a female voice, male a male one; two speakers of one gender in a lesson get different voices."""
    if speaker in used:
        return used[speaker]
    pool = FEMALE_VOICES if speaker in FEMALE else MALE_VOICES if speaker in MALE else None
    if pool is None:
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


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("draft")
    ap.add_argument("out_dir")
    ap.add_argument("--index", action="store_true", help="Read a learning index and its unit files")
    ap.add_argument("--url", default="http://127.0.0.1:8020")
    ap.add_argument("--rate-percent", type=int, default=0,
                    help="Playback rate adjustment sent to XTTS (0 uses the server default)")
    args = ap.parse_args()

    path = pathlib.Path(args.draft)
    draft = load_bundle(path) if args.index else json.loads(path.read_text(encoding="utf-8"))
    out = pathlib.Path(args.out_dir)
    out.mkdir(parents=True, exist_ok=True)
    manifest = []

    for lesson_index, lesson in enumerate(draft.get("lessons", [])):
        voice_of: dict[str, str] = {}
        for turn in lesson.get("turns", []):
            speaker = turn["speaker"]
            voice_for(speaker, voice_of, lesson_index)
            res = post(args.url, {"text": turn["french"], "speaker": voice_of[speaker], "rate_percent": args.rate_percent, "language": "fr"})
            data = base64.b64decode(res["audio_b64"])
            name = f'{lesson["id"]}.{turn["id"]}.mp3'
            (out / name).write_bytes(data)
            manifest.append({
                "lesson": lesson["id"],
                "turn": turn["id"],
                "speaker": speaker,
                "voice": voice_of[speaker],
                "file": name,
                "bytes": len(data),
                "sha256": hashlib.sha256(data).hexdigest(),
                "durationMs": round(res["sentences"][-1]["offset_ms"] + res["sentences"][-1]["duration_ms"]) if res.get("sentences") else 0,
            })
            print(name, len(data), "bytes")

    (out / "manifest.json").write_text(json.dumps({"draft": draft.get("id"), "clips": manifest}, ensure_ascii=False, indent=2), encoding="utf-8")
    print("done:", len(manifest), "clips ->", out)


if __name__ == "__main__":
    main()
