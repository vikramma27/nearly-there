"""Uses an Android phone on GitHub like a person does: reads the screen, taps, types, takes pictures."""
import os
import re
import subprocess
import threading
import time
import xml.etree.ElementTree as ET

APP = "app.nearlythere"


class Phone:
    def __init__(self, serial=None, pictures="pictures"):
        self.a = ["adb"] + (["-s", serial] if serial else [])
        self.out = pictures
        os.makedirs(pictures, exist_ok=True)
        self.sdk = int(self.sh("getprop ro.build.version.sdk"))
        self.adb("logcat", "-G", "16M")  # enough for a whole test, also with what the database client says about its work
        self.size = tuple(map(int, re.findall(r"(\d+)x(\d+)", self.sh("wm size"))[-1]))
        self.at = None  # a place, or a function that says where the phone is by now
        self.speed = None  # metres a second
        self.height = None  # a function that says how many metres above the street the phone is; a test phone's air never changes by itself
        self.alive = True
        threading.Thread(target=self._gps, daemon=True).start()

    def adb(self, *args, binary=False):
        r = subprocess.run([*self.a, *args], capture_output=True, timeout=120)
        return r.stdout if binary else r.stdout.decode("utf-8", "replace")

    def sh(self, command):
        return self.adb("shell", command)

    def _gps(self):
        while self.alive:
            if self.at:
                lat, lon = self.at() if callable(self.at) else self.at
                self.adb("emu", "geo", "fix", "%.6f" % lon, "%.6f" % lat, *(["10", "9", "%.1f" % (self.speed * 1.944)] if self.speed else []))
            if self.height:
                self.adb("emu", "sensor", "set", "pressure", "%.3f" % (1008 - .12 * self.height()))
            time.sleep(1)

    def nodes(self):
        for _ in range(8):
            self.sh("uiautomator dump /sdcard/w.xml >/dev/null 2>&1")
            t = self.sh("cat /sdcard/w.xml; rm -f /sdcard/w.xml")
            if "</hierarchy>" in t:
                return list(ET.fromstring(t[t.index("<?xml"):t.index("</hierarchy>") + 12].encode()).iter("node"))
            time.sleep(0.5)
        raise SystemExit("The screen could not be read")

    @staticmethod
    def words(n):
        return [x for x in (n.get("text"), n.get("content-desc")) if x]

    def texts(self):
        return [w for n in self.nodes() for w in self.words(n)]

    def _match(self, ns, want):
        test = want.search if hasattr(want, "search") else lambda w: want in w
        return next((n for n in ns if any(test(w) for w in self.words(n)) and self.box(n)), None)

    @staticmethod
    def box(n):
        x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", n.get("bounds")))
        return (x1, y1, x2, y2) if x2 - x1 > 2 and y2 - y1 > 2 else None

    def swipe(self, up=True):
        w, h = self.size
        a, b = (0.90, 0.60) if up else (0.62, 0.92)
        # Low on the screen, because during a trip the upper half is a map that keeps the finger.
        self.sh(f"input swipe {int(w * .02)} {int(h * a)} {int(w * .02)} {int(h * b)} 260")
        time.sleep(0.4)

    def see(self, want, seconds=25, scroll=True):
        """Waits for a text, and scrolls for it like a person would."""
        end = time.time() + seconds
        ns = []
        while True:
            ns = self.nodes()
            n = self._match(ns, want)
            if n is not None:
                return n
            if scroll:
                self.hide_keyboard()  # else the finger would swipe on the keys
                before = [w for x in ns for w in self.words(x)]
                for up in (True, False):
                    still = 0
                    for _ in range(12):
                        self.swipe(up)
                        ns = self.nodes()
                        n = self._match(ns, want)
                        if n is not None:
                            return n
                        now = [w for x in ns for w in self.words(x)]
                        # A slow test phone misses a finger now and then, so the end is reached only when nothing moves twice.
                        still = still + 1 if now == before else 0
                        if still == 2:
                            break
                        before = now
            if time.time() > end:
                self.picture("not-found")
                with open(f"{self.out}/not-found.txt", "w", encoding="utf-8") as f:
                    f.write(self.sh("dumpsys location | head -150") + "\n\n" + self.sh(f"logcat -d -t 1500 --pid=$(pidof {APP})"))
                raise SystemExit(f"Not on the screen: {getattr(want, 'pattern', want)!r}. There is: {[w for x in ns for w in self.words(x)]}")
            time.sleep(0.7)

    def has(self, want):
        return self._match(self.nodes(), want) is not None

    def aside(self, want, beside):
        """A row that can be pushed sideways: finds a word in it, beginning at one that can be seen."""
        self.see(beside)
        for left in (True, False):
            for _ in range(6):
                ns = self.nodes()
                n = self._match(ns, want)
                if n is not None:
                    return n
                now = self._match(ns, beside)
                row = now if now is not None else row  # a node without children counts as false
                y, w = (self.box(row)[1] + self.box(row)[3]) // 2, self.size[0]
                a, b = (.85, .35) if left else (.35, .85)
                self.sh(f"input swipe {int(w * a)} {y} {int(w * b)} {y} 300")
                time.sleep(.5)
        raise SystemExit(f"Not in the row of {beside!r}: {want!r}")

    def gone(self, want, seconds=20):
        end = time.time() + seconds
        while self.has(want):
            if time.time() > end:
                raise SystemExit(f"Still on the screen: {want!r}")
            time.sleep(0.7)

    def tap(self, want, seconds=25, scroll=True):
        n = self.see(want, seconds, scroll) if not isinstance(want, ET.Element) else want
        x1, y1, x2, y2 = self.box(n)
        self.sh(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
        time.sleep(0.8)
        return n

    def share(self, seconds=40):
        """Starts sharing. When the friend's line appears in just that moment, the button moves away under the finger; a person would tap again."""
        for turn in range(3):
            self.tap("Share and start")
            if self.sdk >= 33:
                self.answer(True, 6)
            end = time.time() + seconds / 3
            while time.time() < end:
                if self.has("Stop sharing"):
                    return
                if self.has("Share and start") and time.time() > end - seconds / 6:
                    break
                time.sleep(.7)
        self.see("Stop sharing", 10)

    def type(self, text, field=0):
        plain = lambda t: (t or "").replace(" ", "").upper()
        for turn in range(3):
            self.tap([n for n in self.nodes() if "EditText" in (n.get("class") or "")][field])
            self.sh("input text '" + text.replace(" ", "%s") + "'")
            time.sleep(0.5)
            self.hide_keyboard()
            now = [n for n in self.nodes() if "EditText" in (n.get("class") or "")]
            if not text or turn == 2 or len(now) <= field or plain(text) in plain(now[field].get("text")):
                return
            # A slow test phone swallows or doubles a letter now and then. Wipe it and type again, as a person would.
            print("    typed", repr(text), "but it says", repr(now[field].get("text")))
            self.tap(now[field])
            self.sh("input keyevent 123 " + " 67" * (len(now[field].get("text") or "") + 2))

    def hide_keyboard(self):
        if "mInputShown=true" in self.sh("dumpsys input_method"):
            self.sh("input keyevent 4")
            time.sleep(0.8)

    def answer(self, allow=True, seconds=12):
        """Android's own permission window."""
        ids = ("permission_allow_foreground_only_button", "permission_allow_button") if allow else ("permission_deny_button", "permission_deny_and_dont_ask_again_button", "permission_no_upgrade_button", "permission_no_upgrade_and_dont_ask_again_button")
        end = time.time() + seconds
        while time.time() < end:
            for n in self.nodes():
                if (n.get("resource-id") or "").split("/")[-1] in ids:
                    self.tap(n)
                    return True
            time.sleep(0.5)
        return False

    def picture(self, name):
        with open(f"{self.out}/{name}.png", "wb") as f:
            f.write(self.adb("exec-out", "screencap", "-p", binary=True))

    def open(self, link=None):
        self.sh(f"am start -W -n {APP}/.MainActivity" + (f" -a android.intent.action.VIEW -d '{link}'" if link else ""))

    def fresh(self, night=False, font="1.0", tamil=False, link=None):
        self.sh("am force-stop " + APP)
        self.sh("pm clear " + APP)
        self.sh("settings put system font_scale " + font)
        self.sh("cmd uimode night " + ("yes" if night else "no"))
        if self.sdk >= 33:
            self.sh(f"cmd locale set-app-locales {APP} --locales {'ta' if tamil else 'en'}")
        self.open(link)

    def start_as(self, name, **k):
        self.fresh(**k)
        self.see("Continue")
        self.type(name)
        self.tap("I am 18 or older")
        self.tap(re.compile("^Continue$"))

    def logs(self, tag="NearlyThere"):
        return [l.split(": ", 1)[-1].strip() for l in self.adb("logcat", "-d", "-s", tag + ":I").splitlines() if tag in l]

    def crash(self):
        """Crashes of our app only. The test phone's own keyboard falls over now and then."""
        lines = self.adb("logcat", "-d", "-b", "crash").splitlines()
        ours = {l.split()[2] for l in lines if f"Process: {APP}," in l or f">>> {APP} <<<" in l}
        return [l for l in lines if len(l.split()) > 2 and l.split()[2] in ours]

    def notices(self):
        return re.findall(r"android\.title=(?:String|SpannableString) \((.*)\)", self.sh("dumpsys notification --noredact"))

    def notice(self, want, seconds=15):
        end = time.time() + seconds
        while time.time() < end:
            if any(want in t for t in self.notices()):
                return
            time.sleep(1)
        raise SystemExit(f"No notification {want!r}. There is: {self.notices()}")


class Take:
    """Films the screen while the lines inside run, and leaves a strip with two pictures for every second."""

    def __init__(self, phone, name, seconds, size="540x1140", tiles="8x3"):
        self.p, self.name, self.seconds, self.size, self.tiles = phone, name, seconds, size, tiles

    def __enter__(self):
        self.t = time.time()
        self.film = subprocess.Popen([*self.p.a, "shell", f"screenrecord --size {self.size} --bit-rate 6000000 --time-limit {self.seconds} /sdcard/{self.name}.mp4"])
        time.sleep(1)

    def __exit__(self, *failed):
        self.film.wait(self.seconds + 40)
        f = f"{self.p.out}/{self.name}"
        self.p.adb("pull", f"/sdcard/{self.name}.mp4", f + ".mp4")
        # The strip is only for looking at it. The screen recorder of GitHub's phones sometimes leaves no film; what the lines inside checked still counts.
        if not os.path.exists(f + ".mp4"):
            print(f"    no film of {self.name}: the phone's screen recorder failed", flush=True)
            return
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", f + ".mp4", "-vf", f"fps=2,scale=216:-1,tile={self.tiles}:padding=6", "-frames:v", "1", f + ".png"], check=True)
        print(f"    filmed {self.name}, {time.time() - self.t:.0f} s", flush=True)


class Snaps:
    """The same for a watch, which cannot film itself: one picture after the other, as fast as it gives them."""

    def __init__(self, phone, name, tiles="8x3"):
        self.p, self.name, self.tiles, self.on = phone, name, tiles, True

    def __enter__(self):
        os.makedirs(f"{self.p.out}/{self.name}", exist_ok=True)
        self.work = threading.Thread(target=self.go)
        self.work.start()

    def go(self):
        n = 0
        while self.on:
            self.p.picture(f"{self.name}/{n:03d}")
            n += 1

    def __exit__(self, *failed):
        self.on = False
        self.work.join()
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", f"{self.p.out}/{self.name}/%03d.png", "-vf", f"scale=230:-1,tile={self.tiles}:padding=6", "-frames:v", "1", f"{self.p.out}/{self.name}.png"], check=True)
