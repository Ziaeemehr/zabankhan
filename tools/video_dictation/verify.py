"""Listen to every picked sentence and correct its times.

usage: verify.py <lang> <picks.json> <candidates.tsv> <VideoCatalog.kt> <work dir>     needs yt-dlp, ffmpeg and mlx-whisper
A topic is finished when enough of its sentences were right; teaching channels are heard first.
Writes <work dir>/<lang>.json: id -> {ok, heard, start, end}. Finished ids are skipped, so it can be run again.
The short audio pieces are deleted as soon as they were heard.
"""
import difflib
import json
import re
import subprocess
import sys
import time
import unicodedata
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

PAD = 1.5
ENOUGH = 7
MODEL = "mlx-community/whisper-large-v3-turbo"


def words(text):
    text = unicodedata.normalize("NFC", text.lower()).replace("’", "'").replace("ё", "е")
    return re.findall(r"[^\W_]+", text)


def fetch(sid, folder):
    video, span = sid.rsplit("@", 1)
    start, end = (int(x) / 1000 for x in span.split("-"))
    begin = max(0, start - PAD)
    out = folder / (re.sub(r"\W", "_", sid) + ".wav")
    raw = out.with_suffix(".m4a")
    args = ["yt-dlp", "-q", "--no-warnings", "--no-part", "-f", "ba[ext=m4a]/ba", "--download-sections", f"*{begin}-{end + PAD}",
            "-o", str(raw), "--force-overwrites", "--print", "after_move:%(playable_in_embed)s %(age_limit)s",
            "https://www.youtube.com/watch?v=" + video]
    try:
        done = subprocess.run(args, capture_output=True, text=True, timeout=90)
    except subprocess.TimeoutExpired:
        return sid, None, "retry: timeout", begin
    if done.returncode or not raw.exists():
        error = done.stderr.strip().splitlines()[-1:] or ["no file"]
        gone = re.search(r"unavailable|private|removed|not available|age", error[0], re.I) and not re.search(r"429|bot|rate", error[0])
        return sid, None, ("gone: " if gone else "retry: ") + error[0][:160], begin
    if not done.stdout.startswith("True") or done.stdout.split()[1] not in ("0", "None", "NA"):
        raw.unlink()
        return sid, None, "gone: not embeddable or age limited", begin
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(raw), "-ac", "1", "-ar", "16000", str(out)], check=True)
    raw.unlink()
    return sid, out, "", begin


def locate(expected, heard):
    """First and last heard word of the best match, and how alike both are (1 = every word the same)."""
    want = words(expected)
    got = [(w, i) for i, word in enumerate(heard) for w in words(word["word"])]
    best = (0, 0, 0)
    for size in range(max(1, len(want) - 2), len(want) + 3):
        for i in range(0, len(got) - size + 1):
            ratio = difflib.SequenceMatcher(None, "".join(want), "".join(w for w, _ in got[i:i + size]), autojunk=False).ratio()
            if ratio > best[0]:
                best = (ratio, got[i][1], got[i + size - 1][1])
    return best


def next_round(topics, done, failed):
    """The sentences that could complete each topic, if all of them are right."""
    wanted = []
    for topic in topics:
        missing = ENOUGH - sum(done.get(i, {}).get("ok", False) for i in topic)
        wanted += [i for i in topic if i not in done and i not in failed][:max(0, missing)]
    return wanted


def main(lang, picks, tsv, catalog, work):
    import mlx_whisper
    work = Path(work)
    folder = work / "audio"
    folder.mkdir(parents=True, exist_ok=True)
    rows = {row.split("\t")[0]: row.rstrip("\n").split("\t") for row in open(tsv)}
    other = {m[1] for m in re.finditer(r'VideoChannel\("[^"]+",\s*"([^"]+)".*category = "(?!education)', Path(catalog).read_text())}
    topics = [sorted((s["id"] for s in topic["sentences"]), key=lambda i: rows[i][5] in other)
              for level in json.loads(Path(picks).read_text()).values() for topic in level]
    target = work / f"{lang}.json"
    done = json.loads(target.read_text()) if target.exists() else {}
    failed, began, count = set(), time.time(), 0

    def save():
        target.write_text(json.dumps(done, ensure_ascii=False, indent=1))

    def judge(sid, audio, begin):
        heard = mlx_whisper.transcribe(str(audio), path_or_hf_repo=MODEL, language=lang, word_timestamps=True,
                                       condition_on_previous_text=False, verbose=None)
        audio.unlink()
        spoken = [w for part in heard["segments"] for w in part["words"]]
        if not spoken:
            return {"ok": False, "why": "nothing heard"}
        ratio, first, last = locate(rows[sid][-1], spoken)
        # The pause to the next word decides how much room the clip gets; the app starts 250 ms early by itself.
        right = spoken[last + 1]["start"] if last + 1 < len(spoken) else spoken[last]["end"] + .5
        e = spoken[last]["end"]
        # Silence before the first word is often counted as part of it.
        s = max(spoken[first]["start"], spoken[first]["end"] - .7)
        return {"ok": ratio > .999, "ratio": round(ratio, 3), "heard": "".join(w["word"] for w in spoken[first:last + 1]).strip(),
                "start": round((begin + s) * 1000), "end": round((begin + max(e, min(right, e + .35))) * 1000)}

    with ThreadPoolExecutor(6) as pool:
        while todo := next_round(topics, done, failed):
            for sid, audio, error, begin in pool.map(lambda i: fetch(i, folder), todo):
                count += 1
                if audio:
                    done[sid] = judge(sid, audio, begin)
                elif error.startswith("gone"):
                    done[sid] = {"ok": False, "why": error}
                else:
                    failed.add(sid)
                    print(sid, error, flush=True)
                if count % 10 == 0:
                    save()
                    print(f"{lang} {count} {time.time() - began:.0f}s", flush=True)
            save()
    ids = [i for topic in topics for i in topic]
    good = sum(1 for i in ids if done.get(i, {}).get("ok"))
    print(lang, "ok", good, "of", len(ids), "not reached", len(failed), "topics below 5:", sum(sum(done.get(i, {}).get("ok", False) for i in t) < 5 for t in topics))


if __name__ == "__main__":
    main(*sys.argv[1:])
