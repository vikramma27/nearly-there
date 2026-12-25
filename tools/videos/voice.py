"""Speaks the lines of the promotion videos. Runs on GitHub's free machine (.github/workflows/voice.yml), never on a paid service.

English: Kokoro-82M (Apache 2.0). Tamil: Piper, voice ta_IN-google-medium (MIT; trained on OpenSLR 65 by Google, CC BY-SA 4.0).
Nobody here can listen, so a speech recogniser (Whisper, MIT) writes down what it hears. If a voice is not understood, the next one in the list takes the part.

usage: python voice.py lines.json out
"""
import difflib
import json
import pathlib
import re
import sys
import wave

import numpy as np
import soundfile
from faster_whisper import WhisperModel
from kokoro_onnx import Kokoro
from piper import PiperVoice, SynthesisConfig

lines, out = json.loads(pathlib.Path(sys.argv[1]).read_text("utf-8")), pathlib.Path(sys.argv[2])
out.mkdir(exist_ok=True)
english = Kokoro("kokoro-v1.0.onnx", "voices-v1.0.bin")
tamil = PiperVoice.load("ta.onnx")
ears = {"en": WhisperModel("small.en", compute_type="int8"), "ta": WhisperModel("medium", compute_type="int8")}
NUMBERS = {"5": "five", "31": "thirtyone", "45": "fortyfive", "55": "fiftyfive", "12": "twelve", "4": "four", "3": "three", "2": "two", "1": "one", "530": "halfpastfive"}


def plain(s):
    s = re.sub(r"\d+", lambda m: NUMBERS.get(m[0], m[0]), s.lower().replace("5:30", "530"))
    return re.sub(r"[^\w\u0b80-\u0bff]", "", s)


def tidy(a, rate):
    """No silence at the ends, a soft first and last moment, the same loudness everywhere."""
    loud = np.flatnonzero(np.abs(a) > .012 * np.abs(a).max())
    a = a[max(0, loud[0] - int(.03 * rate)):loud[-1] + int(.12 * rate)].astype(np.float64)
    n = int(.012 * rate)
    a[:n] *= np.linspace(0, 1, n)
    n = int(.06 * rate)
    a[-n:] *= np.linspace(1, 0, n)
    level = np.sqrt(np.mean(a[np.abs(a) > .05 * np.abs(a).max()] ** 2))
    a *= .16 / level
    return np.tanh(a * 1.1) / 1.1


def heard(a, rate, lang, want):
    n = int(len(a) * 16000 / rate)
    b = np.interp(np.linspace(0, len(a) - 1, n), np.arange(len(a)), a).astype(np.float32)
    b = np.concatenate([np.zeros(4000, np.float32), b, np.zeros(6000, np.float32)])
    text = "".join(s.text for s in ears[lang].transcribe(b, language=lang, beam_size=5, condition_on_previous_text=False)[0]).strip()
    return text, difflib.SequenceMatcher(None, plain(want), plain(text)).ratio()


report = {}
speakers = {}
if any(x.get("l") == "ta" for x in lines.values()):
    # The Tamil file holds several people without saying who is who: the height of the voice tells.
    many = tamil.config.num_speakers
    probe = "வணக்கம், நான் இப்போது கிளம்பிவிட்டேன். நீங்கள் எங்கே இருக்கிறீர்கள்?"
    seen = []
    for k in range(many):
        a = np.concatenate([c.audio_float_array for c in tamil.synthesize(probe, SynthesisConfig(speaker_id=k if many > 1 else None))])
        r = tamil.config.sample_rate
        best = []
        for i in range(0, len(a) - 2048, 2048):
            w = a[i:i + 2048] - a[i:i + 2048].mean()
            if np.abs(w).max() < .1:
                continue
            c = np.correlate(w, w, "full")[2047:]
            lo, hi = int(r / 340), int(r / 75)
            best.append(r / (lo + np.argmax(c[lo:hi])))
        pitch = float(np.median(best)) if best else 0
        seen.append((heard(a, r, "ta", probe)[1], pitch, k))
    print("Tamil speakers (understood, pitch, number):", sorted(seen, reverse=True)[:12], flush=True)
    for sex, group in (("f", [s for s in seen if s[1] >= 165]), ("m", [s for s in seen if 0 < s[1] < 165])):
        speakers[sex] = [s[2] for s in sorted(group or seen, reverse=True)[:5]]

def say(x, v):
    """One line in one voice: the sound, its rate, what was understood and how well. Tamil sounds a little different each time, so it gets several takes."""
    lang, best = x.get("l", "en"), None
    for take in range(4 if lang == "ta" else 1):
        if lang == "ta":
            a = np.concatenate([c.audio_float_array for c in tamil.synthesize(x.get("s", x["t"]), SynthesisConfig(speaker_id=v if tamil.config.num_speakers > 1 else None, length_scale=(1.08 + .06 * take) / x.get("p", 1)))])
            rate = tamil.config.sample_rate
        else:
            a, rate = english.create(x.get("s", x["t"]), voice=v, speed=x.get("p", 1.0), lang="en-gb" if v[0] == "b" else "en-us")
        a = tidy(a, rate)
        text, score = heard(a, rate, lang, x.get("s", x["t"]) if lang == "ta" else x["t"])
        if best is None or score > best[0]:
            best = (score, v, text, a, rate)
        if score >= .97:
            break
    return best


# Whoever speaks keeps the voice from the first line to the last: the one that is understood best over all lines.
roles = {}
for name, x in lines.items():
    roles.setdefault((x.get("l", "en"), name.rstrip("0123456789"), *x["v"]), []).append(name)
for (lang, _, *voices), names in roles.items():
    tried = []
    for v in (speakers[voices[0]] if lang == "ta" else voices):
        takes = {n: say(lines[n], v) for n in names}
        tried.append((sum(t[0] for t in takes.values()) / len(takes) + .3 * min(t[0] for t in takes.values()), takes))
        if min(t[0] for t in takes.values()) >= .97:
            break
    for name, (score, v, text, a, rate) in max(tried, key=lambda t: t[0])[1].items():
        soundfile.write(out / f"{name}.wav", a, rate, subtype="PCM_16")
        report[name] = {"seconds": round(len(a) / rate, 3), "voice": v, "score": round(score, 2), "heard": text}
        print(f"{score:.2f} {name:7} {str(v):10} {len(a) / rate:5.2f} s  {lines[name]['t']}  |  {text}", flush=True)
(out / "voices.json").write_text(json.dumps(report, ensure_ascii=False, indent=1), encoding="utf-8")
