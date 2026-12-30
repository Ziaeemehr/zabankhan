"""Record every prepared dictation sentence with Edge voices, so a lesson also works without YouTube.

  uv run --with edge-tts,mlx-whisper tools/video_dictation/voices.py <lang or clip>...     needs ffmpeg

The app downloads the recordings of a language as one pack from the zabankhan-langs repository (../zabankhan-langs here), for all
languages: dictation/<lang>-<start of its sha256>.zip, with <lesson>.<number>.mp3 inside. Clips of the present pack are kept; name a
clip (fr.a1.greet.2) or a lesson (fr.a1.greet) to record it again, as is needed when its sentences change. The new pack is written
next to the old one, which published apps still use, and files/<lang>/dictation.json gets its size and sha256: publish the pack
before the app. Run this after build.py too, which writes dictation.json without them. Each clip is transcribed: one that is not understood
word for word in the right language is recorded again with another voice, and what is still wrong is listed at the end.
"""
import asyncio
import hashlib
import json
import re
import subprocess
import sys
import tempfile
import unicodedata
import zipfile
from pathlib import Path

RESOURCES = Path(__file__).resolve().parents[2] / "composeApp/src/commonMain/composeResources/files"
PACKS = Path(__file__).resolve().parents[3] / "zabankhan-langs/dictation"
MODEL = "mlx-community/whisper-large-v3-turbo"

# Women and men; the conversational multilingual voices take turns with the voices of the country.
ANY = (["en-US-AvaMultilingualNeural", "en-US-EmmaMultilingualNeural"], ["en-US-AndrewMultilingualNeural", "en-US-BrianMultilingualNeural"])
VOICES = {
    "fr": (["fr-FR-YvetteNeural"], ["fr-FR-YvesNeural"]),
    "en": (["en-GB-HollieNeural", "en-US-JennyNeural"], ["en-GB-OliverNeural", "en-US-GuyNeural"]),
    "de": (["de-DE-TanjaNeural"], ["de-DE-ChristophNeural"]),
    "es": (["es-ES-XimenaNeural", "es-MX-DaliaNeural", "es-ES-ElviraNeural"], ["es-ES-AlvaroNeural", "es-MX-JorgeNeural"]),
    "it": (["it-IT-IsabellaNeural"], ["it-IT-DiegoNeural"]),
    "ru": (["ru-RU-SvetlanaNeural"], ["ru-RU-DmitryNeural"]),
}
# The grammar of these sentences tells who speaks.
WOMAN = """fr.a1.feel.1 fr.b1.reason.4 fr.b1.emotion.2 fr.b1.emotion.3 de.b1.emotion.4 es.b1.reason.2 it.a1.feel.2 it.a2.past.4
it.b1.if.4 it.b1.emotion.3 it.b1.emotion.5 ru.a2.past.4 ru.a2.travel.5 ru.a2.work.3 ru.a2.compare.1 ru.b1.agree.1 ru.b1.experience.2
ru.b1.experience.4 ru.b1.experience.5 ru.b1.if.5 ru.b1.change.1 ru.b1.change.5""".split()
MAN = """fr.a1.feel.4 fr.a1.feel.5 fr.b2.regret.1 es.a1.feel.4 es.b1.change.1 it.b1.experience.3 it.b1.experience.5 it.b1.reason.5 it.b1.emotion.1
it.b1.emotion.2 it.b1.change.3 ru.a2.need.1 ru.b1.agree.2 ru.b1.agree.3 ru.b1.agree.5 ru.b1.experience.3 ru.b1.emotion.4 ru.b1.emotion.5""".split()

# The mood is read from the Persian meaning, which every language has: speed in percent, pitch in Hz.
MOODS = [
    ("sad", r"ناراحت|غمگین|متأسف|حیف|دلم .*تنگ|تنهایی|گریه", (-9, -9)),
    ("tired", r"خسته|درد|مریض|سردم|سرما|حالم خوب نیست|تهوع|تب ", (-11, -7)),
    ("sorry", r"ببخش|معذرت|شرمنده|متاسف", (-5, -3)),
    ("afraid", r"ترس|نگران|مضطرب|عصبی", (3, 5)),
    ("happy", r"خوشحال|عاشق|عالی|ذوق|هیجان|تبریک|مبارک|خوشمزه|خوش آمد|خوش اومد|به‌به|لذت|فوق‌العاده|چه .*!", (6, 9)),
]
SPEED = {"A1": -12, "A2": -6, "B1": 0, "B2": 0}


def delivery(sentence, level):
    """Spoken text, speed and pitch. Words never change; a happy sentence is spoken with an exclamation mark."""
    text, meaning = sentence["text"], sentence["meanings"]["fa"]
    mood, (rate, pitch) = next(((name, move) for name, words, move in MOODS if re.search(words, meaning)), ("", (0, 0)))
    if text.rstrip().endswith("?"):
        mood, rate, pitch = "question", rate + 2, pitch + 5
    elif text.rstrip().endswith("!"):
        mood, rate, pitch = "happy", 6, 9
    elif mood == "happy" and text.endswith("."):
        text = text[:-1] + "!"
    turn = hashlib.sha256(text.encode()).digest()
    return text, SPEED[level] + rate + turn[0] % 9 - 4, pitch + turn[1] % 9 - 4


def casting(lang, clip, number, offset):
    """Voices to try in order. Women and men alternate, and so do the two kinds of voices."""
    sex = 0 if clip in WOMAN else 1 if clip in MAN else (number + offset) % 2
    own, shared = VOICES[lang][sex], ANY[sex]
    own, shared = (x[(offset + number // 2) % len(x):] + x[:(offset + number // 2) % len(x)] for x in (own, shared))
    return shared + own if (number // 2 + offset) % 2 else own + shared


async def record(text, voice, rate, pitch, path):
    import edge_tts
    for attempt in range(4):
        try:
            speech = edge_tts.Communicate(text, voice, rate=f"{rate:+d}%", pitch=f"{pitch:+d}Hz")
            data = b"".join([c["data"] async for c in speech.stream() if c["type"] == "audio"])
            break
        except Exception:  # the service drops connections now and then
            await asyncio.sleep(2 + 2 * attempt)
    else:
        return False  # some voices refuse some sentences; another voice is next
    await asyncio.to_thread(finish, data, path)
    return True


def finish(data, path):
    """Cut the silence and bring every voice to the same level."""
    trim = "silenceremove=start_periods=1:start_threshold=-50dB:start_silence=%s"
    speech = subprocess.run(["ffmpeg", "-v", "error", "-i", "pipe:0", "-af",
                             f"{trim % 0.1},areverse,{trim % 0.2},areverse", "-ac", "1", "-ar", "24000", "-f", "wav", "pipe:1"],
                            input=data, check=True, capture_output=True).stdout
    levels = subprocess.run(["ffmpeg", "-i", "pipe:0", "-af", "volumedetect", "-f", "null", "-"], input=speech, check=True, capture_output=True).stderr.decode()
    mean, peak = (float(re.search(rf"{key}_volume: (\S+) dB", levels)[1]) for key in ("mean", "max"))
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", "pipe:0", "-af", f"volume={min(-20 - mean, -1 - peak):.1f}dB", "-b:a", "48k",
                    "-map_metadata", "-1", str(path)], input=speech, check=True)


def words(text):
    return "".join(re.findall(r"[^\W_]", unicodedata.normalize("NFC", text.lower()).replace("ё", "е")))


def understood(lang, text, path):
    """Empty when the clip says the sentence, otherwise what was heard."""
    import mlx_whisper
    free = mlx_whisper.transcribe(str(path), path_or_hf_repo=MODEL)
    if free["language"] == lang and words(free["text"]) == words(text):
        return ""
    # Two or three words may be too few to tell a language; then only the words count.
    forced = mlx_whisper.transcribe(str(path), path_or_hf_repo=MODEL, language=lang)["text"]
    return "" if words(forced) == words(text) and len(text.split()) <= 3 else f"[{free['language']}] {forced.strip()}"


def unpack(lang, again, out):
    """The clips of the present pack, without those that are to be made again."""
    packs = sorted(PACKS.glob(f"{lang}-*.zip"), key=lambda path: path.stat().st_mtime)
    if packs:
        with zipfile.ZipFile(packs[-1]) as pack:
            for name in pack.namelist():
                if not any(name.startswith(f"{clip}.") for clip in again):
                    (out / name).write_bytes(pack.read(name))


def pack(lang, folder):
    """The app reads stored entries only; fixed dates keep the same clips the same pack."""
    course = json.loads((RESOURCES / lang / "dictation.json").read_text())
    PACKS.mkdir(exist_ok=True)
    temporary = PACKS / f"{lang}.tmp"
    with zipfile.ZipFile(temporary, "w", zipfile.ZIP_STORED) as target:
        for lesson in course["lessons"]:
            for number in range(1, len(lesson["sentences"]) + 1):
                name = f"{lesson['id']}.{number}.mp3"
                target.writestr(zipfile.ZipInfo(name), (folder / name).read_bytes())
    data = temporary.read_bytes()
    sha = hashlib.sha256(data).hexdigest()
    temporary.rename(PACKS / f"{lang}-{sha[:8]}.zip")
    course = {"voices": {"sha256": sha, "bytes": len(data)}, "lessons": course["lessons"]}
    (RESOURCES / lang / "dictation.json").write_text(json.dumps(course, ensure_ascii=False, separators=(",", ":")) + "\n")
    print(f"{lang}-{sha[:8]}.zip {len(data)} bytes")


async def main(names):
    langs = list(dict.fromkeys(name.split(".")[0] for name in names))
    with tempfile.TemporaryDirectory() as folder:
        for lang in langs:
            (Path(folder) / lang).mkdir()
            unpack(lang, [name for name in names if name.startswith(f"{lang}.")], Path(folder) / lang)
        await fill(langs, Path(folder))
        for lang in langs:
            pack(lang, Path(folder) / lang)


async def fill(langs, folder):
    jobs = []
    for lang in langs:
        out = folder / lang
        for offset, lesson in enumerate(json.loads((RESOURCES / lang / "dictation.json").read_text())["lessons"]):
            for number, sentence in enumerate(lesson["sentences"], 1):
                clip = f"{lesson['id']}.{number}"
                if not (out / f"{clip}.mp3").exists():
                    jobs.append((lang, clip, sentence["text"], *delivery(sentence, lesson["level"]), casting(lang, clip, number, offset), out / f"{clip}.mp3"))
    best = {}
    for attempt in range(4):
        if not jobs:
            break
        gate = asyncio.Semaphore(6)

        async def one(job):
            async with gate:
                # The last try is the plainest one: the voice of the country, close to its own speed.
                voice = job[6][attempt % len(job[6])] if attempt < 3 else casting(job[0], job[1], 0, 0)[0]
                done = await record(job[3], voice, job[4] if attempt < 2 else job[4] // 2, job[5] if attempt < 2 else 0, job[7])
                return voice, done
        voices = await asyncio.gather(*map(one, jobs))
        failed = []
        for job, (voice, done) in zip(jobs, voices):
            heard = understood(job[0], job[2], job[7]) if done else "no audio"
            if heard:
                failed.append(job)
                best[job[1]] = f"{job[1]} {voice}: {job[2]} -> {heard}"
            else:
                best.pop(job[1], None)
        print(f"round {attempt + 1}: {len(jobs)} recorded, {len(failed)} not understood", flush=True)
        jobs = failed
    print("\n".join(best.values()))


if __name__ == "__main__":
    asyncio.run(main(sys.argv[1:]))
