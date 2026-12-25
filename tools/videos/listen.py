"""Listens to the finished videos: is every spoken line still understood with music and effects under it?

Runs on GitHub's free machine (.github/workflows/listen.yml). usage: python listen.py lines.json folder
"""
import difflib
import json
import pathlib
import re
import subprocess
import sys

import numpy as np
from faster_whisper import WhisperModel

WHO = {"01": "chat", "02": "dict", "03": "dot", "04": "quiz", "05": "sport", "06": "wild", "07": "game", "08": "news", "09": "film", "10": "fair", "11": "tam", "12": "wrist"}
NUMBERS = {"5": "five", "31": "thirtyone", "45": "fortyfive", "55": "fiftyfive", "12": "twelve", "4": "four", "3": "three", "2": "two", "1": "one"}
lines = json.loads(pathlib.Path(sys.argv[1]).read_text("utf-8"))
ears = {}


def plain(s):
    s = re.sub(r"\d+", lambda m: NUMBERS.get(m[0], m[0]), s.lower().replace("5:30", "half past five"))
    return re.sub(r"[^\w\u0b80-\u0bff]", "", s)


bad = 0
for f in sorted(pathlib.Path(sys.argv[2]).glob("*.mp4")):
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", f, "-vn", "-ac", "1", "-ar", "16000", "-f", "f32le", "-"], check=True, capture_output=True).stdout
    who = WHO.get(f.name[:2])
    if not who:
        continue
    lang = "ta" if who == "tam" else "en"
    ears.setdefault(lang, WhisperModel("medium" if lang == "ta" else "small.en", compute_type="int8"))
    text = " ".join(s.text.strip() for s in ears[lang].transcribe(np.frombuffer(raw, np.float32), language=lang, beam_size=5, condition_on_previous_text=False, vad_filter=False)[0])
    want = " ".join(x["t"] for n, x in lines.items() if n.rstrip("0123456789") == who)
    score = difflib.SequenceMatcher(None, plain(want), plain(text), autojunk=False).ratio()
    bad += score < .75
    print(f"{'ok ' if score >= .75 else 'NOT'} {score:.2f} {f.name}\n      said:  {want}\n      heard: {text}", flush=True)
sys.exit(f"{bad} videos are not understood well" if bad else 0)
