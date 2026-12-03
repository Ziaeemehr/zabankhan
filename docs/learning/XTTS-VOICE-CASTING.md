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

## Complete coverage release

To add missing lesson turns, rerun the commands above with `--include-missing`
and a fresh output directory. The option preserves existing recordings and adds
all missing pack turns using their original position in the complete pack for
voice assignment. Source manifests remain untouched until the staged release
is validated and copied into the content repository.

The complete release adds 32 clips per level (64 total), covering all 30 A1 and
28 A2 lessons. Publish A1 v10 / A2 v9 and the extended audio manifests together.
The pack JSON retains the same educational content and covers; new versioned
filenames invalidate the previous pack's audio-complete marker and trigger an
audio refresh. Update catalog `audioBytes` only on these new pack versions.
All catalog-selected packs must contain the lesson IDs in their level audio
manifest: older clients downloading an older cached catalog must refresh it
before downloading the extended audio. Existing downloaded audio stays valid.

Validation:

```sh
python3 -m unittest discover -s tools/learning -p 'test_*.py'
```

Also verify every published file's byte count, SHA256, MP3 decoding, voice
continuity per lesson, and latest catalog sizes before publication. Technical
checks do not replace a French pronunciation listening review.

## Pilot listening profiles

The Bash runner reuses the local XTTS server and rotates Ana Florence,
Sofia Hellen, Daisy Studious, Damien Black, Viktor Eka, and Andrew Chipper
by lesson order. Each character keeps their voice within a dialogue.
It writes a level manifest after every turn is present. The output directory
holds a checkpoint keyed by utterance, voice, language, and rate. Rerun with
the same output directory to reuse verified recordings. Only the files listed
in the finished manifest belong in the learning content repository.

The CLI sends one rate for the batch. The Bash defaults are −5% for A1,
−3% for A2, and the server's baseline for B1 and above. To compare rates,
use a separate output directory and pass `--rate-percent`.

| Level | Try first | What to listen for |
| --- | --- | --- |
| A1 | `--rate-percent -10`, then compare with `0` | Separated turns, clear word boundaries, and normal French phrasing. |
| A2 | `--rate-percent -5` or `0` | Clear message delivery with a natural pause around changes to dates or times. |
| B1 | `--rate-percent 0`; compare with `5` for selected dialogues | Natural turns and distinct roles, with contrast and questions audible at a conversational pace. |

Generate variants in separate output directories and retain the voice choices
when comparing speeds. Check a short sample before running all lessons. If
the faster render loses clarity, use the baseline. For pronunciation review,
listen once without the transcript and try to answer the listening question.
Then compare with the text and check numbers, sentence boundaries, speech
rhythm, clipped endings, and audio levels across speakers.

B1 audition notes:

- **Choisir entre deux trajets**: check that `vingt et une heures dix`,
  `vingt et une heures vingt`, and `vingt heures cinquante` are distinct.
  Leave a natural pause after the arrival time and before the fare.
- **Prévenir l’hôtel d’une arrivée tardive**: keep the guest and receptionist
  clearly distinct across turns. Check `vingt-trois heures vingt` and the
  contrast between the SMS instruction and the fallback phone call.
- **Confirmer une intervention**: listen for the distinction between an exact
  appointment and the window `entre quinze et seize heures`. Preserve the
  question intonation when Lina asks where to leave her number.

The current script sends text, speaker, French language and rate to
`/synthesize`. It does not expose a pause, emotion, or accent parameter.
Use the existing sentence punctuation and turn boundaries to shape pauses.
Treat different output voices as speaker variety. Confirm any accent or style
by listening. Keep the unprocessed output and manifest for the selected run.
