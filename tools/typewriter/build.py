"""Cut a sound for every typewriter key out of recordings of real machines.

  uv run --with numpy tools/typewriter/build.py <folder>     needs ffmpeg
  uv run --with numpy tools/typewriter/build.py --mechanical

Downloads three public-domain (CC0) recordings from freesound.org into <folder> and writes files/learning/typewriter-<set>-<n>.wav:
0-31 are letters (the low five bits of their code, which differ for all of a-z and for all of а-я), 32-33 the space bar, 34 delete.
The mechanical keyboard set is synthesized locally.
"""
import subprocess
import sys
import wave
from pathlib import Path

import numpy as np

OUT = Path(__file__).resolve().parents[2] / "composeApp/src/commonMain/composeResources/files/learning"
RATE = 44100
# set -> freesound id, author, preview file, longest strike in seconds, upper limit in Hz
SETS = {
    "old": ("455044", "escritor1", "455/455044_3232276", .20, 16000),
    "dry": ("360604", "cabled_mess", "360/360604_5450487", .13, 16000),
    "key": ("371219", "kemp84", "371/371219_1602735", .12, 3200),
}
KEYS, SPACES = 32, 2
# The most different strikes go to the letters that are typed most.
FREQUENT = "eaitnsrolucdmpvhgfbqyjxkzw"


def recording(folder, preview):
    wav = folder / (preview.split("/")[1] + ".wav")
    if not wav.exists():
        mp3 = wav.with_suffix(".mp3")
        subprocess.run(["curl", "-sf", "-o", mp3, f"https://cdn.freesound.org/previews/{preview}-hq.mp3"], check=True)
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", mp3, "-ac", "1", "-ar", str(RATE), wav], check=True)
    with wave.open(str(wav)) as f:
        return np.frombuffer(f.readframes(-1), "<i2").astype(float) / 32768


def strikes(sound, longest):
    """Strikes with enough silence before the next one."""
    hop = int(RATE * .002)
    level = np.sqrt(np.add.reduceat(sound ** 2, np.arange(0, len(sound) - hop, hop)) / hop)
    level = 20 * np.log10(level + 1e-6)
    limit = max(np.percentile(level, 15) + 15, np.percentile(level, 99) - 22)
    starts, last = [], -99
    for i in range(6, len(level) - 6):
        if level[i] > limit and level[i] - level[i - 6:i - 1].mean() > 9 and i - last > 32:
            starts.append(i * hop)
            last = i
    for start, following in zip(starts, starts[1:] + [len(sound)]):
        length = min(int(longest * RATE), following - start - int(.012 * RATE))
        if length > .10 * RATE:
            yield sound[max(0, start - int(.003 * RATE)):start + length].copy()


def shape(strike):
    """Loudness in 14 bands, without the overall volume, and how fast it fades."""
    power = np.abs(np.fft.rfft(strike * np.hanning(len(strike)), 8192)) ** 2
    edges = np.geomspace(80, 14000, 15) / RATE * 8192
    bands = np.array([10 * np.log10(power[int(a):int(b) + 1].sum() + 1e-9) for a, b in zip(edges, edges[1:])])
    energy = np.cumsum(strike ** 2)
    return np.append(bands - bands.mean(), np.searchsorted(energy, .9 * energy[-1]) / RATE * 100)


def tuned(strike, speed, limit):
    size = int(len(strike) / speed)
    out = np.interp(np.arange(size) * speed, np.arange(len(strike)), strike)
    power = np.fft.rfft(out)
    pitch = np.fft.rfftfreq(size, 1 / RATE)
    out = np.fft.irfft(power / np.sqrt(1 + (pitch / limit) ** 6) * (pitch > 50), size)
    fade = int(.02 * RATE)
    out[-fade:] *= np.linspace(1, 0, fade) ** 2
    out[:40] *= np.linspace(0, 1, 40)
    loud = np.sqrt((out[:int(.04 * RATE)] ** 2).mean())
    return out * min(.13 / loud, .9 / np.abs(out).max())


def main(folder):
    folder.mkdir(exist_ok=True)
    for name, (_, _, preview, longest, limit) in SETS.items():
        found = list(strikes(recording(folder, preview), longest))
        shapes = np.array([shape(s) for s in found])
        # Energy that comes late means a second noise in the same piece.
        single = shapes[:, -1] < 9
        found, shapes = [s for s, one in zip(found, single) if one], shapes[single]
        # Only full strikes; soft noises in between are keys going up again.
        loud = np.array([np.sqrt((s[:int(.03 * RATE)] ** 2).mean()) for s in found])
        strong = np.argsort(-loud)[:max(KEYS + SPACES + 6, int(len(found) * .7))]
        found, shapes = [found[i] for i in strong], shapes[strong]
        # A strike far from the others is the carriage, a bell or two keys at once.
        distance = np.linalg.norm(shapes - np.median(shapes, 0), axis=1)
        usual = np.argsort(distance)[:max(KEYS + SPACES + 4, int(len(found) * .3))]
        assert len(usual) >= KEYS + SPACES + 1, f"{name}: only {len(usual)} strikes"
        deep = sorted(usual, key=lambda i: -shapes[i][:5].mean())[:SPACES]
        left = [i for i in usual if i not in deep]
        chosen = [left[0]]
        while len(chosen) < KEYS + 1:
            chosen.append(max((i for i in left if i not in chosen), key=lambda i: min(np.linalg.norm(shapes[i] - shapes[j]) for j in chosen)))
        slots = [ord(c) & 31 for c in FREQUENT]
        slots += [i for i in range(KEYS) if i not in slots]
        clips = {}
        for order, slot in enumerate(slots):
            clips[slot] = tuned(found[chosen[order]], 1 + .09 * ((order * 5) % 9 - 4) / 4, limit)
        for n, i in enumerate(deep):
            clips[KEYS + n] = tuned(found[i], .8 + .05 * n, limit * .6)
        clips[KEYS + SPACES] = tuned(found[chosen[KEYS]], 1.18, limit)
        for old in OUT.glob(f"typewriter-{name}-*.wav"):
            old.unlink()
        for n, clip in clips.items():
            with wave.open(str(OUT / f"typewriter-{name}-{n}.wav"), "wb") as f:
                f.setnchannels(1)
                f.setsampwidth(2)
                f.setframerate(RATE)
                f.writeframes((clip * 32767).astype("<i2").tobytes())
        final = np.array([shape(clips[n]) for n in range(KEYS)])
        apart = [min(np.linalg.norm(final[a] - final[b]) for b in range(KEYS) if b != a) for a in range(KEYS)]
        print(f"{name}: {len(found)} strikes, {len(clips)} clips, closest two keys {min(apart):.1f} dB apart, usual {np.median(apart):.1f}")


def mechanical():
    time = np.arange(int(.075 * RATE)) / RATE
    for key in range(KEYS + SPACES + 1):
        rng = np.random.default_rng(key)
        space = KEYS <= key < KEYS + SPACES
        pitch = (.64 if space else 1) * rng.uniform(.87, 1.13)

        def impact(at, strength, frequencies, decay):
            elapsed = np.maximum(0, time - at)
            resonance = sum(np.sin(2 * np.pi * f * pitch * elapsed) for f in frequencies)
            noise = np.diff(rng.uniform(-1, 1, len(time) + 1))
            attack = np.minimum(1, elapsed / .00045)
            return strength * attack * (
                .32 * resonance * np.exp(-elapsed / decay)
                + .23 * noise * np.exp(-elapsed / .0011)
            )

        # Switch click, keycap hitting its stop, then the lighter return.
        clip = impact(0, .62, (1850, 3320, 5160), .0018)
        clip += impact(rng.uniform(.003, .005), 1, (370, 910, 1480), .006)
        clip += impact(rng.uniform(.043, .055), .28, (790, 2310), .003)
        clip *= np.minimum(1, (time[-1] - time) / .006)
        with wave.open(str(OUT / f"typewriter-mechanical-{key}.wav"), "wb") as file:
            file.setparams((1, 2, RATE, 0, "NONE", "not compressed"))
            file.writeframes((clip * (22000 / np.abs(clip).max())).astype("<i2").tobytes())


if __name__ == "__main__":
    if sys.argv[1] == "--mechanical":
        mechanical()
    else:
        main(Path(sys.argv[1]))
