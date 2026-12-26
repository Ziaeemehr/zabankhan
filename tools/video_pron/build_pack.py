"""Build a small offline searchable video caption pack."""
import argparse
import hashlib
import html
import json
import math
import random
import re
import subprocess
import time
import unicodedata
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from pathlib import Path


# Sitcom clips are short and conversational, so they get a bigger share than other channels.
BOOSTED = {"Friends": 120}

# Broadcasters' manual captions in these languages are condensed and do not match the speech word for word,
# so the automatic track of the spoken language is used first. It also carries the time of every word.
VERBATIM_AUTO = {"de", "es", "it", "ru"}

# Accented letters that make different words ("schon" / "schön"). Must match LanguageSpec.distinctAccents.
DISTINCT_ACCENTS = {"de": "äöü", "es": "ñ", "ru": "й"}


def parse_channels(kt_text, lang):
    names = {"fr": "frenchChannels", "en": "englishChannels", "de": "germanChannels",
             "es": "spanishChannels", "it": "italianChannels", "ru": "russianChannels"}
    if lang not in names:
        raise ValueError("unsupported language: " + lang)
    name = names[lang]
    declaration = re.search(r"(?m)^([ \t]*)(?:private\s+)?val\s+" + name + r"\s*=\s*listOf(?:<VideoChannel>)?\(", kt_text)
    if not declaration:
        raise ValueError("channel declaration not found: " + name)
    indent = len(declaration.group(1))
    end = len(kt_text)
    for line in re.finditer(r"(?m)^( *)(?:private\s+)?(?:val|fun)\b|^( *)[)}]", kt_text[declaration.end():]):
        level = len(line.group(1) if line.group(1) is not None else line.group(2))
        if level <= indent:
            end = declaration.end() + line.start()
            break
    body = kt_text[declaration.end():end]
    result = []
    for line in body.splitlines():
        match = re.search(r'VideoChannel\("([^"]+)"\s*,\s*"([^"]+)"', line)
        if match:
            category = re.search(r'category\s*=\s*"([^"]+)"', line)
            result.append({"channel_id": match.group(1), "title": match.group(2),
                           "category": category.group(1) if category else "education"})
    return result


def _run(args):
    return subprocess.run(args, capture_output=True, text=True, timeout=120, check=False)


THROTTLED = re.compile(r"HTTP Error 429|rate-limit|not a bot", re.IGNORECASE)
THROTTLE_PAUSE_S = 900


class Throttled(Exception):
    """YouTube still refuses after long pauses; the cache is kept, so run the script again later."""


def _run_politely(args):
    """Runs yt-dlp and, when YouTube throttles, stops asking for a while instead of failing every remaining video."""
    for attempt in range(4):
        result = _run(args)
        if not result.returncode or not THROTTLED.search(result.stderr):
            return result
        if attempt < 3:
            print("throttled at", datetime.now().strftime("%H:%M"), result.stderr.strip().splitlines()[-1][:160], flush=True)
            time.sleep(THROTTLE_PAUSE_S)
    raise Throttled()


def list_videos(channel_id, limit=12):
    result = _run(["yt-dlp", "--flat-playlist", "--playlist-end", str(limit), "--print",
                   "%(id)s\t%(title)s\t%(duration)s", "https://www.youtube.com/channel/" + channel_id + "/videos"])
    if result.returncode:
        return []
    videos = []
    for line in result.stdout.splitlines():
        fields = line.split("\t", 2)
        if len(fields) == 3 and fields[0]:
            try:
                duration = int(float(fields[2])) if fields[2] != "NA" else 0
            except ValueError:
                duration = 0
            videos.append({"youtube_id": fields[0], "title": fields[1], "duration_s": duration})
    return videos


def fetch_captions(video_id, lang, cache):
    cache = Path(cache)
    cache.mkdir(parents=True, exist_ok=True)
    if list(cache.glob(video_id + ".*.vtt")) or (cache / (video_id + ".none")).exists():
        return
    def download(kind, langs):
        """Whether yt-dlp ran without an error; the caption files it found are in the cache."""
        result = _run_politely(["yt-dlp", kind, "--skip-download", "--sub-langs", langs, "--sub-format", "vtt",
                       "-o", str(cache / "%(id)s"), "https://www.youtube.com/watch?v=" + video_id])
        time.sleep(random.uniform(1, 2))
        return result.returncode == 0

    def found():
        return bool(list(cache.glob(video_id + ".*.vtt")))

    try:
        if lang in VERBATIM_AUTO:
            if not download("--write-auto-subs", lang + "-orig") or found():
                return
        manual_ok = download("--write-subs", lang + ".*")
        if manual_ok and found():
            (cache / (video_id + ".manual")).write_text("1", encoding="utf-8")
            return
        if lang in VERBATIM_AUTO:
            if manual_ok:
                (cache / (video_id + ".none")).touch()
            return
        if not download("--write-auto-subs", lang + ".*") and not found():
            return
        if not found():
            (cache / (video_id + ".none")).touch()
    except (OSError, subprocess.SubprocessError):
        return


def spoken_language(video_id, cache):
    """Spoken language from YouTube metadata (cached); manual captions may be a translation of a foreign video."""
    f = Path(cache) / (video_id + ".lang")
    if not f.exists():
        try:
            r = subprocess.run(["yt-dlp", "--skip-download", "--print", "%(language)s",
                                "https://www.youtube.com/watch?v=" + video_id], capture_output=True, text=True, timeout=120)
        except (OSError, subprocess.SubprocessError):
            return "NA"
        if r.returncode:
            return "NA"
        f.write_text(r.stdout.strip() or "NA", encoding="utf-8")
        time.sleep(random.uniform(1, 2))
    return f.read_text(encoding="utf-8").strip()


def parse_vtt(text):
    cues = []
    previous = ""
    lines = text.splitlines()
    i = 0
    timestamp = re.compile(r"(?:(\d{2,}):)?(\d{2}):(\d{2})\.(\d{3})\s+-->\s+(?:(\d{2,}):)?(\d{2}):(\d{2})\.(\d{3})")

    def millis(groups, offset):
        hours = int(groups[offset] or 0)
        return ((hours * 60 + int(groups[offset + 1])) * 60 + int(groups[offset + 2])) * 1000 + int(groups[offset + 3])

    while i < len(lines):
        line = lines[i].strip()
        match = timestamp.search(line)
        if not match:
            i += 1
            continue
        start, end = millis(match.groups(), 0), millis(match.groups(), 4)
        i += 1
        content = []
        while i < len(lines) and lines[i].strip():
            content.append(lines[i].strip())
            i += 1
        # Auto captions roll: each cue repeats the previous line, so keep only lines not just emitted.
        for raw in content:
            value = re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]*>", "", raw))).strip()
            if not value:
                continue
            full, value = value, value[len(previous):].strip() if previous and value.startswith(previous + " ") else value
            if not value or full == previous:
                continue
            previous = full
            cues.append((start, end, value))
    return cues


WORD_TIME = re.compile(r"<(\d{2,}):(\d{2}):(\d{2})\.(\d{3})>")
CUE_TIME = re.compile(r"(\d{2,}):(\d{2}):(\d{2})\.(\d{3}) --> (\d{2,}):(\d{2}):(\d{2})\.(\d{3})")
# A full stop after these does not end a sentence: ordinals and dates ("am 3. Oktober"), initials, abbreviations.
NO_SENTENCE_END = re.compile(r"(?:\d{1,2}|\w|z\.\s?B|d\.\s?h|u\.\s?a|Dr|Prof|Nr|St|ca|bzw|usw|etc|Mio|Mrd)\.", re.IGNORECASE)

SENTENCE_ABBREVIATIONS = {
    "es": re.compile(
        r"(?<![^\W\d_])(?:sra?|srt[ao]|dr[ao]?|uds?|vds?|prof[ao]?|d|dña|núm|pág|p\.\s*ej|ee\.\s*uu|rr\.\s*hh|cc\.\s*oo)\.",
        re.IGNORECASE,
    ),
    "it": re.compile(
        r"(?<![^\W\d_])(?:sig(?:\.\s*ra|\.\s*na|g)?|dott(?:\.\s*ssa)?|prof(?:\.\s*ssa)?|avv|ing|geom|ecc|es|p\.\s*es|pag|pp|n|art|cap|a\.\s*c|d\.\s*c)\.",
        re.IGNORECASE,
    ),
    "ru": re.compile(
        r"(?<![^\W\d_])(?:т\.\s*е|т\.\s*д|т\.\s*п|гг|г|вв|в|др|пр|им|ул|д|кв|стр|руб|тыс|млн|проф|см|напр)\.",
        re.IGNORECASE,
    ),
}
SENTENCE_OPENERS = {"es": ("¿", "¡")}


def language_sentence_end(text, next_text, lang):
    end = text.rstrip(" \t\n\"'»”’)]}")
    start = next_text.lstrip(" \t\n\"'«“‘([{")
    if not end.endswith((".", "!", "?", "…")):
        return False
    if end.endswith(("!", "?")) or start.startswith(SENTENCE_OPENERS.get(lang, ())):
        return True
    if end.endswith(("…", "...")):
        return bool(start and start[0].isupper())
    before = end[-13:]
    if before.split()[-1].lower() == "etc.":
        return not (start and (start[0].islower() or start[0].isdigit()))
    if any(match.start() <= len(before) - 1 < match.end()
           for match in SENTENCE_ABBREVIATIONS[lang].finditer(before + " " + start[:12])):
        return False
    if re.fullmatch(r"[^\W\d_]\.", before.split()[-1], re.UNICODE):
        return not before[-2].isupper()
    return not (end[-2:-1].isdigit() and start[:1].isdigit())


def parse_word_times(text):
    """Words of an automatic caption track as (start_ms, end_ms, word). Only lines with inline word times are new
    speech; the other lines of a rolling track repeat earlier ones. A one-word line has no inline time, so a line
    that was not shown before counts too."""
    def millis(g):
        return ((int(g[0]) * 60 + int(g[1])) * 60 + int(g[2])) * 1000 + int(g[3])

    words, previous = [], ""
    for block in re.split(r"\n[ \t]*\n(?=\d{2,}:)", text.replace("\r\n", "\n")):
        head = CUE_TIME.search(block)
        if not head:
            continue
        cue_start, cue_end = millis(head.groups()[:4]), millis(head.groups()[4:])
        lines = [line for line in block[head.end():].split("\n")[1:] if line.strip()]
        for line in lines:
            plain = re.sub(r"\s+", " ", re.sub(r"<[^>]*>", "", line)).strip()
            if not WORD_TIME.search(line) and (plain == previous or cue_end - cue_start <= 10):
                continue
            previous = plain
            parts = WORD_TIME.split(line)
            timed = [(cue_start, parts[0])]
            for i in range(1, len(parts), 5):
                timed.append((millis(parts[i:i + 4]), parts[i + 4]))
            timed = [(t, re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]*>|&gt;|>>", "", w))).strip()) for t, w in timed]
            timed = [(t, w) for t, w in timed if w]
            for i, (start, word) in enumerate(timed):
                words.append((start, timed[i + 1][0] if i + 1 < len(timed) else cue_end, word))
    return words


def word_sentences(words, gap_ms=1500, lang=""):
    """Sentences of 2 to 25 words, cut at the real sentence end inside a caption line and at long pauses."""
    result, current = [], []
    for index, (start, end, word) in enumerate(words):
        if re.fullmatch(r"\[.*\]|♪+", word):  # [Musik]; a real pause is caught by the gap below
            continue
        if current and start - current[-1][1] > gap_ms:
            _append_sentence(result, current)
            current = []
        current.append((start, end, word))
        if lang in SENTENCE_ABBREVIATIONS:
            next_text = words[index + 1][2] if index + 1 < len(words) else ""
            sentence_end = language_sentence_end(" ".join(item[2] for item in current[-3:]), next_text, lang)
        else:
            sentence_end = re.search(r"[.?!…]['\"“”»«]?$", word) and not NO_SENTENCE_END.fullmatch(word)
        if sentence_end:
            _append_sentence(result, current)
            current = []
    _append_sentence(result, current)
    return result


def pick_caption_file(cache, video_id):
    """Manual captions win; auto captions count only for the spoken-language "-orig" track,
    because plain auto tracks may be machine translations of another language."""
    files = sorted(Path(cache).glob(video_id + ".*.vtt"))
    if (Path(cache) / (video_id + ".manual")).exists():
        return next((f for f in files if not f.name.endswith("-orig.vtt")), None)
    return next((f for f in files if f.name.endswith("-orig.vtt")), None)


def merge_sentences(cues, gap_ms=1500, lang=""):
    result, current = [], []
    for index, cue in enumerate(cues):
        if current and cue[0] - current[-1][1] > gap_ms:
            _append_sentence(result, current)
            current = []
        current.append(cue)
        if lang in SENTENCE_ABBREVIATIONS:
            next_text = cues[index + 1][2] if index + 1 < len(cues) else ""
            sentence_end = language_sentence_end(" ".join(item[2] for item in current[-3:]), next_text, lang)
        else:
            sentence_end = re.search(r"[.?！!…]$", cue[2])
        if sentence_end:
            _append_sentence(result, current)
            current = []
    if current:
        _append_sentence(result, current)
    return result


def _append_sentence(result, cues):
    if not cues:
        return
    text = re.sub(r"\s+", " ", re.sub(r">{2,}", " ", " ".join(c[2] for c in cues))).strip()
    words = text.split()
    noise = re.sub(r"\[[^]]*\]|\([^)]*\)|♪+", "", text).strip()
    if 2 <= len(words) <= 25 and noise:
        result.append((cues[0][0], cues[-1][1], text))


def norm_text(s, lang=""):
    kept = DISTINCT_ACCENTS.get(lang, "")
    # Split elisions into separate postings, so amico matches both l'amico and l’amico.
    s = unicodedata.normalize("NFC", s.lower().replace("'", " ").replace("’", " ").replace("œ", "oe").replace("æ", "ae"))
    s = "".join(c if c in kept else "".join(d for d in unicodedata.normalize("NFD", c) if not unicodedata.combining(d)) for c in s)
    s = "".join(c if c.isalnum() or c.isspace() else " " for c in s)
    return re.sub(r"\s+", " ", s).strip()


SHARD_COUNT = 256


def shard_of(word):
    """FNV-1a 32-bit over UTF-8; the app must use the same function to pick a shard."""
    h = 0x811C9DC5
    for b in word.encode("utf-8"):
        h = ((h ^ b) * 0x01000193) & 0xFFFFFFFF
    return "{:02x}".format(h % SHARD_COUNT)


COMMON_WORDS = 30   # a phrase made only of the N most frequent words ("il y a") is not worth suggesting
MIN_PHRASE_VIDEOS = 3
MAX_PHRASES = 30000


def common_phrases(used, cues_by_video, min_videos=MIN_PHRASE_VIDEOS, max_phrases=MAX_PHRASES, lang=""):
    """Normalised 2-4 word phrases that occur in at least min_videos different videos, most widespread first.
    The app matches these against a text to suggest clips without downloading any shard."""
    word_videos, word_count, phrase_videos = {}, {}, {}
    for video in used:
        vid = video["youtube_id"]
        for _, _, text in cues_by_video[vid]:
            tokens = norm_text(text, lang).split()
            for t in tokens:
                word_count[t] = word_count.get(t, 0) + 1
            for t in set(tokens):
                word_videos.setdefault(t, set()).add(vid)
            for n in (2, 3, 4):
                for i in range(len(tokens) - n + 1):
                    phrase_videos.setdefault(" ".join(tokens[i:i + n]), set()).add(vid)
    common = set(sorted(word_count, key=lambda w: -word_count[w])[:COMMON_WORDS])
    kept = [(len(v), ph) for ph, v in phrase_videos.items()
            if len(v) >= min_videos and not all(w in common for w in ph.split())]
    kept.sort(key=lambda it: (-it[0], it[1]))
    return [ph for _, ph in kept[:max_phrases]]


def build_shards(out, lang, videos, cues_by_video, per_word=200, per_video=3):
    """Write <lang>/index.json and <lang>/shards/<key>.json. A shard maps word -> best cues
    [video_index, start_ms, end_ms, text]; the app downloads only the shard of the word it searches."""
    out = Path(out)
    shard_dir = out / lang / "shards"
    shard_dir.mkdir(parents=True, exist_ok=True)
    for old in shard_dir.glob("*.json"):
        old.unlink()
    used = [v for v in videos if cues_by_video.get(v["youtube_id"])]
    postings = {}
    for vi, video in enumerate(used):
        for start, end, text in cues_by_video[video["youtube_id"]]:
            rank = (0 if video.get("manual") else 1, len(text))
            for word in set(norm_text(text, lang).split()):
                if len(word) > 1:
                    postings.setdefault(word, []).append((rank, vi, start, end, text))
    shards = {}
    for word, items in postings.items():
        items.sort(key=lambda it: it[0])
        kept, per = [], {}
        for rank, vi, start, end, text in items:
            if per.get(vi, 0) < per_video and len(kept) < per_word:
                per[vi] = per.get(vi, 0) + 1
                kept.append([vi, start, end, text])
        shards.setdefault(shard_of(word), {})[word] = kept
    hashes = {}
    for key, words in shards.items():
        data = json.dumps(words, ensure_ascii=False, separators=(",", ":"), sort_keys=True).encode("utf-8")
        (shard_dir / (key + ".json")).write_bytes(data)  # the static host gzips on the wire
        hashes[key] = hashlib.sha256(data).hexdigest()
    phrases = common_phrases(used, cues_by_video, lang=lang)
    phrase_data = json.dumps(phrases, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    (out / lang / "phrases.json").write_bytes(phrase_data)
    index = {"lang": lang, "phrases": hashlib.sha256(phrase_data).hexdigest(), "version": datetime.now(timezone.utc).strftime("%Y%m%d"),
             "shard_count": SHARD_COUNT, "videos": [[v["youtube_id"], v.get("channel", ""), int(bool(v.get("manual")))] for v in used],
             "shards": hashes}
    (out / lang / "index.json").write_text(json.dumps(index, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")
    return len(used), sum(len(v) for v in cues_by_video.values()), sum(f.stat().st_size for f in shard_dir.glob("*.json"))


def main(argv=None):
    parser = argparse.ArgumentParser()
    parser.add_argument("--lang", required=True)
    parser.add_argument("--max-videos", type=int, default=200)
    parser.add_argument("--out", required=True)
    parser.add_argument("--cache")
    parser.add_argument("--workers", type=int, default=1, help="parallel caption downloads; keep it low, YouTube throttles")
    args = parser.parse_args(argv)
    root = Path(__file__).resolve().parents[2]
    source = root / "composeApp/src/commonMain/kotlin/com/ziaee/zabankhan/watch/VideoCatalog.kt"
    channels = parse_channels(source.read_text(encoding="utf-8"), args.lang)
    out = Path(args.out)
    cache = Path(args.cache) if args.cache else out / "cache"
    out.mkdir(parents=True, exist_ok=True)
    per_channel = math.ceil(args.max_videos / len(channels)) if channels and args.max_videos > 0 else 0
    videos = []
    for channel in channels:
        cap = max(per_channel, BOOSTED.get(channel["title"], 0))
        for video in list_videos(channel["channel_id"], cap)[:cap]:
            video.update(channel=channel["title"], category=channel["category"])
            videos.append(video)
            if len(videos) >= args.max_videos:
                break
        if len(videos) >= args.max_videos:
            break
    cues_by_video = {}
    no_captions = foreign = 0
    with ThreadPoolExecutor(args.workers) as pool:
        list(pool.map(lambda video: fetch_captions(video["youtube_id"], args.lang, cache), videos))
    for video in videos:
        path = pick_caption_file(cache, video["youtube_id"])
        if path is None:
            no_captions += 1
            continue
        if (cache / (video["youtube_id"] + ".manual")).exists() and spoken_language(video["youtube_id"], cache).split("-")[0] != args.lang:
            foreign += 1
            continue
        try:
            text = path.read_text(encoding="utf-8", errors="replace")
            timed = args.lang in VERBATIM_AUTO and path.name.endswith("-orig.vtt")
            cues = (word_sentences(parse_word_times(text), lang=args.lang) if timed
                    else merge_sentences(parse_vtt(text), lang=args.lang))
        except OSError:
            continue
        if cues:
            video["manual"] = (cache / (video["youtube_id"] + ".manual")).exists()
            cues_by_video[video["youtube_id"]] = cues
    video_count, cue_count, size = build_shards(out, args.lang, videos, cues_by_video)
    print("foreign={} ".format(foreign) + "videos fetched={} no_captions={} used={} cues={} shards_size={:.1f} MB".format(
        len(videos), no_captions, video_count, cue_count, size / 1_000_000))


if __name__ == "__main__":
    main()
