# Video pronunciation search: plan

Status: draft, 2026-12-18. Branch: `feat/video-pronunciation`.

## Goal

The user selects a word or phrase. The app shows short YouTube clips in which real speakers say it. The clips play in the app from the right moment, and the user can step through them with previous, next and replay. This is the job YouGlish does. We dropped YouGlish because it limits searches per day.

## Decisions already made

- The search index is prebuilt, one per language, and split into hashed shards. It is not built on the phone.
- The phone downloads only the shard of the searched word (about 100 to 200 KB). Playback needs the internet anyway.
- Clips play in the existing in-app YouTube player (`YoutubePlayer` with `seekTo`). Nothing opens a browser.
- Everything is keyed by `LanguageSpec.code`. No language is hard-coded.

## What already exists

| Need | Existing code |
|---|---|
| In-app YouTube player with seek | `watch/VideoPlayers.kt` (`YoutubePlayer`, `VideoController.seekTo`) |
| Timed captions from YouTube | `watch/YoutubeCaptionFetcher.kt`, `watch/Subtitles.kt` |
| Curated channels per language | `watch/VideoCatalog.kt` (168 channels) |
| Word normalization and lemmas | `lang/LemmaLexicon.kt`, `LanguageSpec` |
| Pack download, checksum and cache | dictionary and level packs (GitHub Releases) |
| Dictionary sheet with a source picker | `ui/reader/DictionarySheet.kt` |

## Parts

### 1. Pack builder (desktop script, `tools/video_pron/`)

1. Read the channel list for one language from `VideoCatalog.kt` and an optional extra list.
2. List each channel's videos with `yt-dlp --flat-playlist`.
3. Download timed captions without the video: `yt-dlp --write-subs --write-auto-subs --skip-download --sub-format vtt`.
4. Prefer manual captions. Use automatic captions only for channels marked as trusted.
5. Merge caption fragments into sentences with the existing sentence rules (a Python port of `SentenceBoundary`), keeping start and end times.
6. Drop sentences that are too short (under 2 words), too long (over 25 words), or mostly non-language noise such as `[Music]`.
7. Write the index and the hashed shards (see part 2).

The script is resumable. It caches each video's captions on disk so a rerun only fetches new videos.

### 2. Index format: hashed shards, searched online

Playback needs the internet anyway, so the app does not download a whole pack. It downloads only the shard of the word it searches.

- `<lang>/index.json`: version, `shard_count` (256), `videos` as `[youtubeId, channel, manual]`, and the sha256 of every shard.
- `<lang>/shards/<key>.json`: `{word: [[videoIndex, startMs, endMs, text], ...]}`. `key` is `shard_of(word)`, FNV-1a 32-bit over the UTF-8 bytes, modulo 256, as two hex digits. Kotlin must implement the same function.
- Words are normalized by lowercasing, turning apostrophes into spaces and removing diacritics. The app must normalize the query the same way.
- Each word keeps at most 200 cues and at most 3 per video. Manual captions rank first, then shorter cues.
- Files are plain JSON in the `zabankhan-learn` repo under `video-pronunciation/<lang>/` (served by its GitHub Pages, so the app repo stays light); Pages gzips them on the wire, so the app needs no gzip code.

### 3. App: search

- New `VideoPronunciationRepository` in commonMain. It fetches the index once a week, then fetches one shard per query.
- Query: normalize the selection, split it into words, pick the longest word, download its shard, and keep the cues that contain the whole phrase. A downloaded shard is cached on the device and checked against its sha256.
- Known weakness: a very common word keeps only 200 cues, so a rare phrase made of common words may find nothing. The longest-word rule reduces this. If it is a problem, add a phrase-pair index later.

### 4. App: player screen

- Opens from a video button in the dictionary sheet, next to the source dropdown. It is not part of the dictionary list.
- Shows the in-app YouTube player. Playback starts 1 second before the cue and pauses at the cue end.
- Below the player: the cue text with the phrase highlighted, the channel name, `n / total`, and previous, replay and next buttons. Speed control reuses the Watch screen's speed control.
- If a video is unavailable (deleted or blocked), skip to the next hit and remember the failed id for that session.

### 5. Updates

- The builder runs on the desktop and publishes a new index and shards to GitHub Releases.
- The app checks the index at most once a week and drops cached shards whose hash changed.
- A rebuild drops videos that no longer exist.

## Order of work

1. Builder script for French with 200 videos, then check the output by hand.
2. Repository and search in commonMain, with unit tests on fixture shards.
3. Shard download, cache and sha256 check.
4. Player screen and the dictionary-sheet button, Android first.
5. Full French index (about 3,000 videos), then English.
6. iOS check, review, then merge.

## Risks

- YouTube may throttle `yt-dlp` during a big build. The builder needs rate limits and resume support.
- Automatic captions can be a few hundred milliseconds off. Starting 1 second early hides most of that.
- Videos get deleted. Weekly pack updates and skip-on-error handle this.
- Coverage starts smaller than YouGlish. Common phrases will be found, rare ones may not.
