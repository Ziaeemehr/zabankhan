#!/usr/bin/env python3
"""Synthesize English lesson audio with XTTS and verify every clip with Whisper.

Usage: ~/envs/xtts/bin/python tools/learning/synth_english.py LESSONS.json OUT_DIR [--level A1]

Runs XTTS in-process, reusing the XTTS server's code; MP3 is encoded with
soundfile, so neither a running server nor ffmpeg is needed. Voices come from synth_audio (one per character
within a lesson). A clip that fails the check is re-synthesized; clips still failing
are listed in review.json for a listening check and the exit code is 1.
"""
import argparse
import base64
import difflib
import io
import json
import os
import pathlib
import sys

from synth_audio import audio_digest, synthesize, write_atomic, write_json

MIN_SCORE = 0.92


def score(expected, heard, normalize):
    a, b = (normalize(t).replace(" ", "") for t in (expected, heard))
    return difflib.SequenceMatcher(None, a, b, autojunk=False).ratio()


def problems(text, heard, seconds, peak, normalize):
    found = []
    if score(text, heard, normalize) < MIN_SCORE:
        found.append(f"heard: {heard.strip()}")
    # XTTS sometimes appends babble or long silence that Whisper does not transcribe.
    if seconds > 0.7 * len(text.split()) + 2.0:
        found.append(f"too long: {seconds:.1f}s")
    if peak < 0.1:
        found.append(f"too quiet: peak {peak:.2f}")
    return found


def load_xtts(server_dir):
    """Return send(url, payload) with the same response as the server's /synthesize."""
    import soundfile

    sys.dont_write_bytecode = True  # leave the reference repo untouched
    sys.path.insert(0, str(server_dir))
    import server

    def encode_mp3(samples):
        buffer = io.BytesIO()
        soundfile.write(buffer, samples, server.SAMPLE_RATE, format="MP3")
        return buffer.getvalue()

    server.encode_mp3 = encode_mp3
    return lambda url, payload: server.synthesize(server.SynthesisRequest(**payload))


def load_checker():
    import librosa
    import torch
    from transformers import WhisperForConditionalGeneration, WhisperProcessor

    # Direct model call: transformers' pipeline imports torchcodec, which needs ffmpeg libraries.
    device = "cuda" if torch.cuda.is_available() else "cpu"
    processor = WhisperProcessor.from_pretrained("openai/whisper-small.en")
    model = WhisperForConditionalGeneration.from_pretrained("openai/whisper-small.en").to(device)
    normalize = processor.tokenizer.normalize

    def check(path, text):
        audio, rate = librosa.load(path, sr=16000)
        features = processor(audio, sampling_rate=rate, return_tensors="pt").input_features.to(device)
        heard = processor.batch_decode(model.generate(features), skip_special_tokens=True)[0]
        found = problems(text, heard, len(audio) / rate, float(abs(audio).max()),
                         normalize)
        return found, score(text, heard, normalize)

    return check


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("lessons", type=pathlib.Path)
    parser.add_argument("out_dir", type=pathlib.Path)
    parser.add_argument("--level", default="A1")
    parser.add_argument("--server-dir", type=pathlib.Path,
                        default=os.path.expanduser("~/git/FrenchReaderSpike/tools/xtts_server"))
    parser.add_argument("--rate-percent", type=int, default=-5)
    parser.add_argument("--attempts", type=int, default=5)
    args = parser.parse_args()
    draft = json.loads(args.lessons.read_text(encoding="utf-8"))
    out = args.out_dir
    send = load_xtts(args.server_dir)
    synthesize(draft, out, None, args.rate_percent, level=args.level, varied=True, send=send)

    check = load_checker()
    texts = {(l["id"], t["id"]): t["french"] for l in draft["lessons"] for t in l["turns"]}
    manifest = json.loads((out / "manifest.json").read_text(encoding="utf-8"))
    progress = json.loads((out / "progress.json").read_text(encoding="utf-8"))
    review = []
    for clip in manifest["clips"]:
        text = texts[clip["lesson"], clip["turn"]]
        found, best = check(out / clip["file"], text)
        for attempt in range(1, args.attempts):
            if not found:
                break
            print(f'retry {attempt} {clip["file"]}: {found}', flush=True)
            res = send(None, dict(text=text, speaker=clip["voice"],
                                      rate_percent=args.rate_percent, language="en"))
            data = base64.b64decode(res["audio_b64"], validate=True)
            sha = audio_digest(data)
            name = f'{clip["lesson"]}.{clip["turn"]}.{sha[:16]}.mp3'
            if name == clip["file"]:  # identical output; unlinking it would lose the clip
                continue
            write_atomic(out / name, data)
            new_found, new_score = check(out / name, text)
            if (not new_found, new_score) <= (not found, best):
                (out / name).unlink()
                continue
            (out / clip["file"]).unlink()
            sentences = res["sentences"]
            old_file = clip["file"]
            clip.update(file=name, bytes=len(data), sha256=sha,
                        durationMs=round(sentences[-1]["offset_ms"] + sentences[-1]["duration_ms"]))
            for key, cached in progress.items():
                if cached["file"] == old_file:
                    progress[key] = clip
            found, best = new_found, new_score
            # Save after each replacement so an interrupted run stays consistent.
            write_json(out / "manifest.json", manifest)
            write_json(out / "progress.json", progress)
        if found:
            review.append(dict(file=clip["file"], text=text, problems=found))
    write_json(out / "review.json", review)
    print(f'checked {len(manifest["clips"])} clips, {len(review)} need listening')
    sys.exit(1 if review else 0)


if __name__ == "__main__":
    main()
