"""Opens the real, signed app on GitHub's Android phone, uses it like a person and takes pictures.

usage: python3 first.py app.apk picture_dir
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

APP = "app.nearlythere"


def adb(*a, binary=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=120)
    return r.stdout if binary else r.stdout.decode("utf-8", "replace")


def nodes():
    for _ in range(6):
        adb("shell", "uiautomator dump /sdcard/w.xml >/dev/null 2>&1")
        t = adb("shell", "cat /sdcard/w.xml")
        if "<hierarchy" in t:
            return list(ET.fromstring(t[t.index("<?xml"):].encode()).iter("node"))
        time.sleep(1)
    raise SystemExit("The screen could not be read")


def middle(n):
    a = list(map(int, re.findall(r"\d+", n.get("bounds"))))
    return (a[0] + a[2]) // 2, (a[1] + a[3]) // 2


def find(text, seconds=20):
    end = time.time() + seconds
    while True:
        for n in nodes():
            if text in (n.get("text") or "") or text in (n.get("content-desc") or ""):
                return n
        if time.time() > end:
            raise SystemExit(f"Not on the screen: {text!r}. There is: {[n.get('text') for n in nodes() if n.get('text')]}")
        time.sleep(1)


def tap(n):
    adb("shell", "input tap %d %d" % middle(n))
    time.sleep(1)


def picture(name):
    open(f"{OUT}/{name}.png", "wb").write(adb("exec-out", "screencap", "-p", binary=True))
    print("picture", name)


def fresh(night=False, font="1.0"):
    adb("shell", "am force-stop " + APP)
    adb("shell", "pm clear " + APP)
    adb("shell", "settings put system font_scale " + font)
    adb("shell", "cmd uimode night " + ("yes" if night else "no"))
    adb("shell", f"am start -W -n {APP}/.MainActivity")


APK, OUT = sys.argv[1:]
os.makedirs(OUT, exist_ok=True)
print(adb("install", "-r", APK))
adb("logcat", "-c")

fresh()
find("Nearly There")
picture("welcome")
tap(find("Continue"))
find("Enter a name first")
find("only for people aged 18")
picture("welcome-errors")
tap(next(n for n in nodes() if "EditText" in (n.get("class") or "")))
adb("shell", "input text Meena")
adb("shell", "input keyevent 4")
time.sleep(1)
tap(find("I am 18 or older"))
tap(find("Continue"))
find("Hello, Meena")
adb("shell", "am force-stop " + APP)
adb("shell", f"am start -W -n {APP}/.MainActivity")
find("Hello, Meena")
print("ok: name and age are asked, checked and remembered")

fresh(night=True, font="1.3")
find("Nearly There")
picture("welcome-dark-large")
if int(adb("shell", "getprop ro.build.version.sdk")) >= 33:
    adb("shell", f"cmd locale set-app-locales {APP} --locales ta")
    fresh(font="1.3")
    adb("shell", f"cmd locale set-app-locales {APP} --locales ta")
    time.sleep(2)
    find("தொடரவும்")
    picture("welcome-tamil-large")
    print("ok: Tamil")

crash = [l for l in adb("logcat", "-d", "-b", "crash").splitlines() if l.strip() and "beginning of" not in l]
if crash:
    print("\n".join(crash[:40]))
    raise SystemExit("The app crashed")
print("ok: no crash")
