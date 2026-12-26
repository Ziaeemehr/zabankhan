# Plan: lessons up to B1 for every language

Written 2026-12-26 on the Mac, to be carried out by Claude Code on the owner's Linux machine (stronger GPU). This file is self-contained: the Mac session and its memory are not available there.

**How to resume:** read this file and `PROGRESS.md` in the content repos (section 8), then continue from the first unfinished step. Do not ask the owner again about anything in section 1. Reply to the owner in Persian.

## 1. Owner decisions (final)

1. German (de), Spanish (es), Italian (it) and Russian (ru) each get about 90 lessons, 30 per level (A1, A2, B1).
2. English (en) already has its text (30 A1, 40 A2, 40 B1). Make the missing B1 audio and pictures and publish them. French (fr) is complete.
3. All new audio is made with Edge TTS. Conversations use varied voices. A speaker keeps one voice through the whole conversation, and men, women and children sound like men, women and children. Existing fr and en recordings stay as they are.
4. Codex makes the pictures: two per lesson, 3D cartoon style, beautiful.
5. Translations are Persian only and ship inside the lesson pack.
6. Audio, pictures and translations must all work offline once a level is downloaded.
7. Each lesson ends with links to related resources.
8. Desktop app: hovering a button shows its name.
9. Codex is used only for content, translation and pictures. Claude writes all code.
10. No pilot stop: produce everything in one go.
11. Content may be pushed to `main` of `zabankhan-learn` and `zabankhan-langs` once a level passes its checks. App code goes to branch `feat/lessons-b1`; pushing that branch is fine, but **merging it or releasing the app needs the owner's OK**.

## 2. Starting point

| Language | Lessons today | Repo | To make |
|---|---|---|---|
| de, es | 4 A1 (units 1 and 2) | `zabankhan-learn` | 86 each |
| it, ru | 4 A1 (units 1 and 2) | `zabankhan-langs` | 86 each |
| en | 110, text complete | `zabankhan-learn`, branch `content/a1-fill-vocab` | B1 audio and pictures (40 lessons) |

Total: 344 new lessons, and 800 pictures (two for each of the 360 de/es/it/ru lessons and the 40 en B1 lessons). The 16 existing starter lessons get new pictures so that one language has one style.

- `zabankhan-learn` holds about 703 MB of the 1 GB GitHub Pages limit. Expect roughly 100 MB more. Measure before each push and stop at 950 MB. Never split a language between repos.
- The local `zabankhan-learn` checkout on the Mac is on `content/a1-fill-vocab`, 21 commits behind `main`. Work from `origin/main` in a new branch.
- The app already serves all en levels from a pinned commit (`ENGLISH_CONTENT_BASE` in `LearningPackRepository.kt`) using the bundled `files/en/learning/catalog.json`. It hides en B1 covers through `MISSING_COVERS`.

## 3. What runs where

| Work | Tool | Uses the GPU? |
|---|---|---|
| Lesson text and Persian | Codex (`gpt-6.2-sol` for lessons, `gpt-6-luna` for plain translation) | no, cloud |
| Pictures | Codex built-in `image_gen` | no, cloud |
| Speech | Edge TTS | no, cloud |
| Speech check | Whisper large-v3 (`faster-whisper`) | **yes** |
| Code and checks | Claude | no |

Codex quota is therefore the real limit, not the GPU. Read `rate_limits` in the newest `~/.codex/sessions/**/*.jsonl`. Use at most 4 Codex workers, start no new batch above 85% of the 5-hour window, and wait for the reset. Every script must be resumable: skip outputs that exist and are valid. If picture quota becomes the bottleneck, finish text and audio first. Do not switch to a local image model without asking the owner.

## 4. Setup check (step 0)

- Tools: `git`, `gh`, `uv`, `ffmpeg`, `codex` (logged in: `codex login status`), `nvidia-smi`.
- Repos side by side: `zabankhan`, `zabankhan-learn`, `zabankhan-langs`. `scripts/continue-lessons.sh` clones missing ones.
- Test one Edge clip, one Codex picture and one Whisper transcription before any batch.
- JDK 17 and the Android SDK are needed only for section 7. iOS cannot be built on Linux; leave the iOS part of the gate for the Mac and say so.
- Read `docs/LESSON-AUTHORING-STANDARD.md` and `docs/LEARNING-CONTENT-QA.md`.

## 5. Lesson content

### Curriculum
- Each level has 10 units of 3 lessons. A1 units 1 and 2 keep their two existing lessons with **unchanged ids** (learner progress is stored by id) and gain a third.
- First write `drafts/<lang>/curriculum.json` for all 90 lessons: unit, id, situation, speakers, can-do goal, grammar note ids, vocabulary field, earlier lessons reviewed. Review it before writing lessons; it prevents repeated topics.
- Take grammar note ids only from the app's `composeResources/files/<lang>/grammar/notes.json`, matching the level.
- Topics, A1: introductions, café, city, daily routine, family, shopping, home, food, time and appointments, weather, hobbies, transport. A2: past events, travel, health, work, renting, plans, services, invitations, comparisons, problems. B1: opinions, news, job interview, study, environment, complaints, relationships, media, culture, future plans.
- Adapt to the country (names, food, customs, offices). Do not translate one course four times.
- Include children in some family, school and shop scenes, and three speakers in some A2 and B1 lessons.

### Format
Same JSON as the existing packs. Models: `packs/it/a1-v1.json` for A1, `packs/en/b1-v1.json` for B1. Key names stay French (`french`, `titleFr`) but hold the target language; `persian` and `*Fa` hold Persian. The app rejects a **whole pack** if one lesson is wrong, so enforce at least:
- 6 to 14 turns. The app limit `MAX_LESSON_TURNS` is 14, although `check_en_level.py` allows 16. Use 8 for A1, 10 to 12 for A2, 12 to 14 for B1.
- At least 4 vocabulary items (5 for A1, 6 to 8 above), at most 3 grammar tips, 2 to 4 checklist items, 5 or 6 questions with at least one `reorder` and one `___` fill.
- `generation: "llm"`, `status: "draft"`, unique turn and question ids, `reviewOf` only pointing to earlier lessons.
- One review question and one assessment question per unit, both reading exercises at the unit's level.
- Every turn, word, note, prompt and feedback has Persian. `resourceTags` is never empty.
- Russian: follow how the existing `ru` pack handles stress marks.

Add a `speakers` map to the draft for each lesson: `{"name", "gender": "female|male", "age": "child|teen|adult|senior", "look"}`. Voices and pictures both read it, so they always agree. Strip it when building the pack.

### Review
Two rounds at most: author, review, fix, review, fix, stop. The reviewer must be a fresh context, not the author. The owner does not know these languages, so do not ask them to judge the language. Check grammar, naturalness, level, one correct answer per question, and Persian meaning and tone. Record what is left in `drafts/<lang>/reviews/`.

Write one checker for all four languages, `tools/check_lessons.py`, based on the starter `check.py` and `check_en_level.py`, and copy it to both content repos.

## 6. Audio and pictures

### Voices
Edge voices available on 2026-12-26:

| Lang | Female | Male |
|---|---|---|
| de | `de-DE-Tanja`, `de-AT-Ingrid`, `de-CH-Leni` | `de-DE-Christoph`, `de-AT-Jonas`, `de-CH-Jan` |
| es | `es-ES-Elvira`, `es-ES-Ximena`, `es-MX-Dalia` | `es-ES-Alvaro`, `es-MX-Jorge` |
| it | `it-IT-Isabella` | `it-IT-Diego` |
| ru | `ru-RU-Svetlana` | `ru-RU-Dmitry` |
| en | `en-US-Ava`, `Emma`, `Aria`, `Jenny`, `Michelle` | `en-US-Andrew`, `Brian`, `Guy`, `Eric`, `Roger` |
| en child | `en-US-Ana` | `en-US-Ana`, pitched down slightly if needed |

All names end in `Neural`; run `edge-tts --list-voices` again first, because the list changes.

- Italian and Russian have only one native voice per gender. For a second speaker of the same gender, try the multilingual voices: `en-US-AvaMultilingual`, `en-US-EmmaMultilingual`, `en-US-AndrewMultilingual`, `en-US-BrianMultilingual`, `en-AU-WilliamMultilingual`. They returned audio for Italian and Russian on the Mac, but **accent and correctness were not checked**. Use one only if Whisper detects the right language and matches the text on at least 20 test sentences, including very short ones. Otherwise use the native voice with a different pitch and rate (about ±15 Hz, ±5%).
- Only English has a child voice. Elsewhere, use a native female voice with raised pitch for children (about `+40Hz` for a girl; tune a boy separately), and a slightly lower, slower voice for older people. Pick the values once by test and keep them in one table.
- Prefer lessons with one woman and one man in it and ru.
- Two speakers in one lesson never share the same voice, pitch and rate. A named recurring character keeps the same voice across lessons.
- Keep accents consistent: in Spanish use Spain voices unless the character is from Mexico.

### Clips
- One MP3 per turn: 24 kHz mono, 48 kbit/s, silence trimmed, loudness levelled. Reuse the ffmpeg steps and retry logic in `tools/alphabet/build.py`. Speak slower for A1 (about -10%) and near normal for B1.
- Layout: `audio/<lang>/<level>/<lesson>.<turn>.<first 16 of sha256>.mp3` and `audio/<lang>/<level>/manifest.json`. Copy the manifest fields from `audio/it/a1/manifest.json` (`lesson`, `turn`, `speaker`, `voice`, `file`, `bytes`, `sha256`, `durationMs`, `unit`).
- Check every clip with Whisper large-v3: right language, similarity of at least 0.92 after normalising numbers and punctuation, sensible length, not quiet. Remake failures up to 3 times, then list them in `review.json`.
- A changed sentence must get a new clip.

### Pictures
- Per lesson: a cover for the opening scene, and a second picture for a turning point near the middle, showing the same people and clothes.
- Paths: `images/<lang>/<level>/<lesson>.webp` in the lesson's `cover`, and `images/<lang>/<level>/<lesson>-2.webp` in the `image` field of the matching turn.
- Style reference: `docs/lessons-b1-style.webp`, made by Codex with this kind of prompt:
  > One 3D cartoon picture, soft rounded characters, warm light, no text: a woman orders coffee from a male barista in an Italian bar, landscape 3:2.
- Add the `look` of every speaker to each prompt. Make both pictures of a lesson in one Codex run, showing it the first picture before it makes the second.
- No readable text, letters, numbers or logos. No real people.
- Codex returned 1536x1024 PNG. Convert to 768x512 WebP (about 60 to 80 KB) with Pillow; some ffmpeg builds have no WebP encoder.
- Check each file for size and format, and review contact sheets (about 20 pictures per sheet) for wrong gender or age, extra fingers, text, or people who do not match between the two pictures. Remake the bad ones.

## 7. App code (branch `feat/lessons-b1`, written by Claude)

1. **Offline pictures.** `downloadLevel` in `LearningPackRepository.kt` fetches the pack and audio, but pictures load only when first viewed (`downloadLessonImage`). Download every `cover` and turn `image` of the level too. A failed picture must not lose the lesson, and must be retried later. Levels installed before this change need their pictures fetched as well, and `deleteLevel` should remove them.
2. **Second picture.** `turn.image` is used in `asMarkdown` (reader). Check whether `InteractiveLessonScreen.kt` shows it, and add it if not.
3. **Desktop hover names.** 198 `IconButton(` lines in `commonMain` were counted. Use one shared icon button that takes the button's name for both screen readers and a tooltip, instead of 198 separate tooltips. Look at `TooltipBox` in `DictionarySheet.kt` first. Include other icon-only controls. Keep phone behaviour unchanged.
4. **Links at the end of lessons.** `KeepLearningCard` and `keepLearning()` already show them, from `keep-items.json`, `suggested-links.json`, `resources.json` and grammar-note videos. `keep-items.json` has no de, es, it or ru entries. Add free, real, opened-and-checked links by topic and level, using `tags` that match `resourceTags`, with a Persian `whyFa`. Aim for at least 3 relevant links for every lesson, and test that. Never invent a URL.
5. **English.** Move `ENGLISH_CONTENT_BASE` to the commit with the B1 media, update the bundled `files/en/learning/catalog.json`, and remove `MISSING_COVERS`.
6. **Pack decoding test.** Decode every new pack with the app's own `verifiedLearningPack`, because Python checks do not cover all of its rules.
7. Gate: `./gradlew :composeApp:assemblePlayDebug :composeApp:testPlayDebugUnitTest :composeApp:desktopTest`. Then download a level, go offline, and open lessons to confirm audio, both pictures and translations. Run the iOS tasks from `CLAUDE.md` later on the Mac.

## 8. Order of work

Finish and publish one level at a time, so a stop never leaves half a level live.

1. Step 0, then the shared scripts: author, check, audio, pictures, publish.
2. Curricula for de, es, it, ru.
3. A1 for all four languages, then English B1 audio and pictures.
4. A2 for all four languages.
5. B1 for all four languages.
6. App code (section 7). It can run at any time while batches are waiting.

**Publishing a level:** checks pass, then build a **new** pack version (`packs/<lang>/<level>-v<N>.json`; published packs never change), then add its entry to `catalog.json` with `sha256`, `bytes` and `audioBytes`, then push. `build_packs.py` with a language writes `catalog-<lang>.json`, but the app reads only `catalog.json`, so the publish script must write there. First versions: A1 is v2, A2 and B1 are v1. English B1 becomes v2. Afterwards, download the pack, one clip and one picture from the live site and compare hashes.

**Progress:** keep a `PROGRESS.md` in each content repo with a table of language, level, text, review 1, review 2, audio, pictures, published. Update it after every finished step and commit it with the work, so any new session can continue.

**Finished when:** every level in section 2 is live and verified, the app branch passes its gate and is pushed, and the owner has a short Persian summary of what is unverified (no native speaker has read the lessons) and is asked about merging.
