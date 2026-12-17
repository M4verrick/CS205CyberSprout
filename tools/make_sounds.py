"""Generate every sound in app/src/main/res/raw from code (no third-party audio).

Run from the repository root:  python3 tools/make_sounds.py
Needs Python 3 (standard library only) and ffmpeg to compress WAV to Ogg Opus.
"""
import math
import random
import shutil
import struct
import subprocess
import tempfile
import wave
from pathlib import Path

RATE = 22050
OUT = Path(__file__).resolve().parent.parent / "app" / "src" / "main" / "res" / "raw"


def note(name):
    """Frequency of a note such as 'C4' or 'A#3'."""
    names = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]
    semitone = names.index(name[:-1]) + 12 * (int(name[-1]) + 1)
    return 440.0 * 2 ** ((semitone - 69) / 12)


def tone(freq, seconds, volume=0.5, attack=0.01, release=0.2, shape="sine"):
    n = int(seconds * RATE)
    out = []
    for i in range(n):
        t = i / RATE
        env = min(1.0, t / attack) * min(1.0, (seconds - t) / release)
        phase = 2 * math.pi * freq * t
        if shape == "sine":
            s = math.sin(phase)
        else:  # soft square: a few odd harmonics
            s = math.sin(phase) + math.sin(3 * phase) / 3 + math.sin(5 * phase) / 5
            s *= 0.6
        out.append(s * env * volume)
    return out


def mix(base, add, start):
    i0 = int(start * RATE)
    if len(base) < i0 + len(add):
        base.extend([0.0] * (i0 + len(add) - len(base)))
    for i, s in enumerate(add):
        base[i0 + i] += s
    return base


def noise(seconds, volume, smooth, decay):
    rnd = random.Random(7)
    n = int(seconds * RATE)
    out, last = [], 0.0
    for i in range(n):
        last += (rnd.uniform(-1, 1) - last) * smooth  # one-pole low-pass filter
        out.append(last * volume * math.exp(-decay * i / RATE))
    return out


def save(name, samples):
    peak = max(1e-9, max(abs(s) for s in samples))
    gain = min(1.0, 0.9 / peak)
    with tempfile.TemporaryDirectory() as tmp:
        wav = Path(tmp) / (name + ".wav")
        with wave.open(str(wav), "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(RATE)
            w.writeframes(b"".join(struct.pack("<h", int(s * gain * 32767)) for s in samples))
        subprocess.run(["ffmpeg", "-loglevel", "error", "-y", "-i", str(wav),
                        "-c:a", "libopus", "-b:a", "48k", str(OUT / (name + ".ogg"))], check=True)
    print("wrote", OUT / (name + ".ogg"))


def music():
    """A calm 4-chord loop at 96 bpm, 8 bars, that repeats without a seam."""
    beat = 60 / 96
    chords = [["C3", "E3", "G3"], ["A2", "C3", "E3"], ["F2", "A2", "C3"], ["G2", "B2", "D3"]]
    melody = ["E5", "G5", "C5", "G5", "C5", "E5", "A4", "E5", "F4", "A4", "C5", "A4", "G4", "B4", "D5", "B4"]
    track = [0.0] * int(8 * 4 * beat * RATE)
    for bar in range(8):
        chord = chords[bar % 4]
        start = bar * 4 * beat
        for n in chord:
            mix(track, tone(note(n), 4 * beat, 0.12, attack=0.4, release=0.6), start)
        for k in range(4):
            m = melody[(bar % 4) * 4 + k]
            mix(track, tone(note(m), beat * 0.9, 0.07, release=0.3, shape="square"), start + k * beat)
    return track[: int(8 * 4 * beat * RATE)]


def chime(notes, gap, length, volume=0.5):
    out = []
    for i, n in enumerate(notes):
        mix(out, tone(note(n), length, volume, release=length * 0.8), i * gap)
    return out


def main():
    if shutil.which("ffmpeg") is None:
        raise SystemExit("ffmpeg is needed to write .ogg files")
    OUT.mkdir(parents=True, exist_ok=True)
    save("music", music())
    save("sfx_stage_up", chime(["C5", "E5", "G5"], 0.09, 0.35))
    save("sfx_stage_down", chime(["E4", "C4"], 0.15, 0.35, 0.4))
    save("sfx_warning", chime(["A5", "A5"], 0.22, 0.15, 0.35))
    save("sfx_thunder", noise(1.6, 0.9, 0.03, 2.2))
    save("sfx_win", chime(["C5", "E5", "G5", "C6", "G5", "C6"], 0.12, 0.5))
    save("sfx_lose", chime(["G4", "E4", "C4", "G3"], 0.2, 0.45, 0.45))


if __name__ == "__main__":
    main()
