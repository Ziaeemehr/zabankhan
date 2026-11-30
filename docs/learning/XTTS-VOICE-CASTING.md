# Learning audio voice casting

The local XTTS inventory contains 58 voices (checked 2026-11-30). Existing published
A1/A2 recordings used only Ana Florence and Damien Black, because the script reset
its voice selection at each lesson. The existing configured alternatives, Sofia
Hellen and Viktor Eka, now alternate with that pair by authored lesson order.
Characters retain their voice within a lesson; characters sharing a gender get
different voices. Unknown roles and exhausted pools fail rather than silently
sharing a voice. Accueil and Affiche are explicitly cast as female narrators.
This is a four-voice release, not a listening review of all 58 XTTS voices.

## Refresh existing recordings

With the local XTTS service running on localhost:8020:

```sh
python3 tools/learning/refresh_audio.py \
  ../zabankhan-learn/packs/a1-v9.json \
  ../zabankhan-learn/audio/fr/a1 /private/tmp/zk-varied-audio/a1 --language fr
python3 tools/learning/refresh_audio.py \
  ../zabankhan-learn/packs/a2-v8.json \
  ../zabankhan-learn/audio/fr/a2 /private/tmp/zk-varied-audio/a2 --language fr
```

The script stages a complete level manifest and its referenced files. It reuses
unchanged voices, verifies source hashes, checkpoints each clip, and verifies
resumed files. Changed recordings get content-derived filenames; retain old
published MP3s. Copy only referenced files and manifest.json into the content
repository, never progress.json. Update each existing unit manifest from the
new level manifest and set the latest catalog pack's audioBytes to the clip sum.
A new pack version triggers installed packs to download the refreshed audio.
Do not alter immutable previously published pack JSON files.

This refresh deliberately retains the existing manifest lesson set. The eight
new curriculum lessons still use app TTS fallback. Adding their recordings needs
a separate compatibility change: older apps reject audio manifests containing
lesson IDs absent from their installed pack. Do not silently add those IDs to
this shared endpoint.

Validation:

```sh
python3 -m unittest discover -s tools/learning -p 'test_*.py'
```

Also verify every published file's byte count, SHA256, MP3 decoding, voice
continuity per lesson, and latest catalog sizes before publication. Technical
checks do not replace a French pronunciation listening review.
