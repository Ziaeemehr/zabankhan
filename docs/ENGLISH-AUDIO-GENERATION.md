# English lesson audio: how to generate

```sh
~/envs/xtts/bin/python tools/learning/synth_english.py LESSONS.json ../zabankhan-learn/audio/en/a1
```
Runs XTTS in-process (no server, no ffmpeg), checks every clip with Whisper `small.en`, retries failures and lists leftovers in `review.json`. Generated on 2026-12-16 (not listened to, not published): the A1 pilot (29 clips) in `audio/en/a1`, draft units 3-8 (93 clips) in `audio/en/a1-u3-u8`. Never publish `progress.json` or `review.json`.

Child characters are listed in `CHILDREN` in the script: XTTS has no child speakers, so an adult voice is pitched up. Add new ones there.

The notes below predate this script.

## Engine
- Default: local XTTS server (`http://127.0.0.1:8020`), same as French, see `docs/learning/XTTS-VOICE-CASTING.md`. XTTS supports English. License is non-commercial, fine while the app stays free and open source.
- Alternative to audition first: Kokoro-82M (Apache-2.0, light, strong English). Compare 5-10 sample lines with XTTS before the bulk run; pick by listening, then keep one engine per level.

## Before running (checks that may need small script changes)
1. `tools/learning/refresh_audio.py` takes `--language en` and reads each turn's text from the key `french` (the English pack keeps the French key names on purpose, see `../zabankhan-learn/drafts/en/README.md`).
2. Voice casting is French-oriented (Ana Florence, Damien Black, Sofia Hellen, Viktor Eka, ...). Confirm those XTTS speakers sound right in English or choose English-suited speakers; keep one voice per character within a lesson and different voices for same-gender characters.
3. Start XTTS on localhost:8020 and confirm with a 3-line sample.

## Run
```sh
python3 tools/learning/refresh_audio.py \
  ../zabankhan-learn/packs/en/a1-v1.json \
  ../zabankhan-learn/audio/en/a1 /private/tmp/zk-audio-en/a1 --language en --include-missing
```
Needed clips are listed in `../zabankhan-learn/drafts/en/ASSETS-NEEDED.md` (29 for units 1-2). A1 rate: try `--rate-percent -10` and `0`.

## After
- Copy only the files listed in the finished manifest (never progress.json) into `zabankhan-learn/audio/en/a1`, update the unit manifests and the catalog `audioBytes`, rebuild the pack, verify bytes, SHA256 and MP3 decoding.
- Listen once without the transcript (numbers, sentence boundaries, clipped endings, levels across speakers).
- Images: only the objects cover is missing; see ASSETS-NEEDED.md.
