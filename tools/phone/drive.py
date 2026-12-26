"""A drive through Chennai with the app's own directions, on a phone with a watch beside it.

usage: TRIAL=1 ANDROID_SERIAL=emulator-5554 python3 drive.py app-trial.apk pictures
The phone follows the way that the app has found, at the speed of city traffic. The test version writes that way into its log.
"""
import math
import os
import re
import subprocess
import sys
import time

import meet
from meet import APK, OUT, friend, ok, p, wait
from phone import APP, Phone, Snaps, Take

START, PLACE = (13.0585, 80.2565), {"id": "n5555555556", "n": "Test place", "lat": 13.0365, "lon": 80.2440}
SPEED = 13.0

w = Phone("emulator-5556", OUT)
print("    watch:", w.size, "Android", w.sdk, flush=True)
w.adb("install", "-r", APK.replace("app-", "watch-"))
w.sh(f"pm grant {APP} android.permission.POST_NOTIFICATIONS")
# Over the cable the app has to open itself, which Android allows only with this. A real watch opens it for the phone.
w.sh(f"appops set {APP} SYSTEM_ALERT_WINDOW allow")
# On a wrist, not on the charger: a watch that charges goes to its charging screen after a few seconds.
w.sh("dumpsys battery unplug; dumpsys battery set level 80; settings put system screen_off_timeout 1800000")
bad = []
opened = []


def watch_open():
    w.sh("input keyevent KEYCODE_WAKEUP")
    w.sh(f"am start -W -n {APP}/.watch.WatchActivity")
    opened.append(time.time())


def watch_sees(want, seconds=15):
    """Waits for a text on the watch. Should the watch have gone back to its face, the app is opened again, as a person would do it."""
    end, last = time.time() + seconds, []
    while True:
        try:
            ns = w.nodes()
            last = [x for n in ns for x in w.words(n)]
            n = w._match(ns, want)
            if n is not None:
                return n
        except SystemExit as e:
            last = [str(e)]
        if time.time() > end:
            raise SystemExit(f"Not on the watch: {getattr(want, 'pattern', want)!r}. There is: {last}")
        if APP not in w.sh("dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity'"):
            watch_open()
        time.sleep(.5)


def check(text, work):
    """One thing after the other. What fails is written down with pictures of both, and the drive goes on, so that one run shows everything."""
    try:
        r = work()
        ok(text)
        return r if r is not None else True
    except (SystemExit, AssertionError) as e:
        bad.append(text)
        n = f"bad-{len(bad)}"
        print(f"NOT OK: {text}\n        {str(e)[:600]}", flush=True)
        w.picture(n + "-watch")
        p.picture(n + "-phone")
        with open(f"{OUT}/{n}.txt", "w", encoding="utf-8") as f:
            f.write("\n".join(["WATCH", *w.logs()[-60:], "PHONE", *[x[:300] for x in p.logs()[-60:]]]))


def must(text, work):
    """The same for steps without which nothing later makes sense."""
    if check(text, work) is None:
        sys.exit(f"{len(bad)} things failed, the last one stops the drive: {bad}")


def metres(a, b):
    return math.hypot((a[0] - b[0]) * 111_195, (a[1] - b[1]) * 111_195 * math.cos(math.radians(a[0])))


class Route:
    """The app's newest way, put together from its log."""

    def __init__(self):
        parts, self.signs, newest = {}, [], None
        for l in p.logs():
            m = re.match(r"route (\d+) (\d+)/(\d+) (.*)", l)
            if m:
                newest = m[1]
                parts.setdefault(m[1], {})[int(m[2])] = [tuple(map(float, x.split(","))) for x in m[4].split()]  # north, east, metres above the street
        assert newest, f"no way in the log: {p.logs()[-8:]}"
        self.name = newest
        self.at = [x for i in sorted(parts[newest]) for x in parts[newest][i]]
        self.d = [0.0]
        for a, b in zip(self.at, self.at[1:]):
            self.d.append(self.d[-1] + metres(a, b))
        for l in p.logs():
            m = re.match(rf"sign {newest} (\d+) (\w+) (\w+) ?(.*)", l)
            if m:
                self.signs.append((int(m[1]), m[2], m[3], m[4]))

    def spot(self, m):
        i = next((i for i in range(1, len(self.d)) if self.d[i] >= m), len(self.d) - 1)
        k = min(1, max(0, (m - self.d[i - 1]) / max(.01, self.d[i] - self.d[i - 1])))
        return tuple(a + (b - a) * k for a, b in zip(self.at[i - 1], self.at[i]))[:2]

    def height(self, m):
        i = next((i for i in range(1, len(self.d)) if self.d[i] >= m), len(self.d) - 1)
        k = min(1, max(0, (m - self.d[i - 1]) / max(.01, self.d[i] - self.d[i - 1])))
        return self.at[i - 1][2] + (self.at[i][2] - self.at[i - 1][2]) * k


# A test watch is slow in its first seconds. Wait until its screen can be read at all.
for _ in range(20):
    try:
        w.nodes()
        break
    except SystemExit:
        time.sleep(2)
watch_open()
time.sleep(3)
w.picture("w0-first")
check("the watch says when it cannot reach the phone", lambda: watch_sees("Your phone is out of reach", 45))
w.picture("w1-no-phone")

f = friend("Kavin")
p.at = START
p.height = lambda: 0
p.start_as("Meena", link=f"nearlythere://join/m/{f.host(meet.T_NAGAR, 'MALL')}")
p.see("How are you travelling?", 40)
p.adb("forward", "tcp:5601", "tcp:5601")
w.adb("reverse", "tcp:5601", "tcp:5601")
me = f.other()
p.tap("Car")
p.tap("Use my location")
p.answer(True, 6)
p.see("Starting point set")
p.tap("Show fair places")
p.see(re.compile("^Like "), 60)
check("the watch knows that a place is being chosen", lambda: watch_sees("Choose the place on your phone", 30))
w.picture("w2-places")
f.like(PLACE)
p.tap(re.compile("^Like Test place"))
p.see("It's settled")


def settled():
    watch_sees("Test place", 20)
    assert not any("Stop" in x or "Share" in x or "Start" in x for x in w.texts() if "phone" not in x), w.texts()


check("the watch follows the meetup, and offers no way to start sharing", settled)
w.picture("w3-settled")

p.tap("Share and start")
if p.sdk >= 33:
    p.answer(True)
p.see("Stop sharing", 30)
f.trip("SHARING")
f.send(meet.T_NAGAR, 900)
check("the friend's minutes stand on the watch", lambda: watch_sees(re.compile("^15$"), 25))
w.picture("w4-two-lights")


def seconds_to_watch():
    delays = []
    for minutes in (13, 11, 9, 7):
        t = time.time()
        f.send(meet.T_NAGAR, minutes * 60)
        wait(f"{minutes} minutes on the watch", lambda: any(f"theirs={minutes * 60} " in l for l in w.logs()[-12:]), 15, .05)
        delays.append(time.time() - t)
        time.sleep(1)
    print("    from the friend's phone to the watch:", " ".join(f"{d:.1f}" for d in delays), "s", flush=True)
    assert sorted(delays)[1] < 4, delays


check("the friend's time reaches the watch in seconds", seconds_to_watch)


def noticed():
    assert any("On the way" in t or "Nearly There" in t for t in w.notices()), w.notices()


check("the trip stands on the watch face", noticed)

# As with Google Maps: directions start on the phone, and the watch opens them by itself.
w.sh("input keyevent KEYCODE_WAKEUP; input keyevent KEYCODE_HOME")
time.sleep(2)
before = w.sh("dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity'")
p.tap("Directions")
with Take(p, "p1-begin", 14):
    p.tap("Got it", scroll=False)
    must("the phone finds a way", lambda: wait("a way", lambda: any(l.startswith("route ") for l in p.logs()), 60))
    time.sleep(2)
route = Route()


def by_itself():
    assert APP not in before, "the watch still showed the app: " + before
    wait("the app on the watch", lambda: APP in w.sh("dumpsys activity activities | grep -m1 -E 'topResumedActivity|mResumedActivity'"), 20)


check("the watch opens the directions by itself", by_itself)
print("    ", [l for l in p.logs() if l.startswith(("directions:", "picture:"))][-4:], f"{route.d[-1]:.0f} m,", route.signs, flush=True)
fork = next((s for s in route.signs if s[1] in ("UP", "BELOW")), None)
if not fork:
    sys.exit("this drive should meet a flyover")


def one_tap():
    assert p.has("End directions") and p.has("Stop sharing"), p.texts()


check("with directions, sharing can still be stopped with one tap", one_tap)
check("the watch shows the metres to the next sign", lambda: watch_sees(re.compile(r"^\d+(\.\d)? k?m$"), 20))
w.picture("w5-way")

began = time.time() + 1
p.speed = SPEED
p.at = lambda: route.spot((time.time() - began) * SPEED)
p.height = lambda: route.height(max(0, time.time() - began) * SPEED)
place = lambda: (time.time() - began) * SPEED
said = "Take the flyover" if fork[1] == "UP" else "Stay below the flyover"
friendly = 420


def until(m):
    global friendly
    while place() < m:
        friendly = max(60, friendly - 4)
        f.send(meet.T_NAGAR, friendly)
        time.sleep(min(4, max(.2, (m - place()) / SPEED)))


until(max(20, fork[0] - 330))
before_fork = p.texts()  # read before the film starts: filming makes a test phone so slow that the fork is behind it when it answers
p.picture("p2-before")
print("    before the flyover:", before_fork[:12], flush=True)


def phone_says():
    assert said in before_fork, before_fork


check(f"before the fork the phone says: {said}", phone_says)
with Snaps(w, "w6-fork"):
    with Take(p, "p2-fork", 40, tiles="10x8"):
        time.sleep(4)
        check(f"before the fork the watch says: {said}", lambda: watch_sees(said, 10))
        until(fork[0] + 160)


def heard():
    calls = [l[6:] for l in p.logs() if l.startswith("says: ")]
    print("    said so far:", calls, "| felt:", [l for l in w.logs() if l.startswith("buzz")], flush=True)
    assert any("flyover" in c for c in calls), calls


check("the voice says it", heard)
check("the wrist feels it", lambda: wait("the buzz of the flyover", lambda: any(l == ("buzz UP" if fork[1] == "UP" else "buzz BELOW") for l in w.logs()), 5))


def yellow(name, *more):
    """How much of the way is really to be seen on the map, in every picture of a file. The app's own word is not enough: once it said so over an empty night."""
    w_, h_ = 270, 320
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", f"{OUT}/{name}", "-vf", ",".join([*more, f"crop=iw:ih*0.56:0:ih*0.2,scale={w_}:{h_}"]), "-f", "rawvideo", "-pix_fmt", "rgb24", "-"], capture_output=True, check=True).stdout
    n = w_ * h_ * 3
    return [sum(raw[i] > 200 and 140 < raw[i + 1] < 232 and raw[i + 2] < 125 for i in range(k, k + n, 3)) for k in range(0, len(raw) - n + 1, n)]


def opening():
    """The meetup shows the way, then it is looked for, and from its first appearance on it must stay."""
    if not os.path.exists(f"{OUT}/p1-begin.mp4"):
        return print("    no film to look at", flush=True)
    seen = [x > 30 for x in yellow("p1-begin.mp4", "fps=2")]
    print("    the way in the film of the beginning:", "".join("#" if x else "." for x in seen), flush=True)
    runs = "".join("#" if x else "." for x in seen).lstrip(".").replace("#", " # ").split()
    assert sum(set(r) == {"."} for r in runs) <= 1, "the way disappeared"


check("once the way is there, it stays on the screen", opening)


def whole():
    shown = lambda how: sum(l.startswith("the map shows the way " + how) for l in p.logs())
    n = shown("from above")
    p.tap("See the whole way", scroll=False)
    time.sleep(3)
    p.picture("p3-at-once")
    wait("the whole way on the map", lambda: shown("from above") > n, 40)
    p.picture("p3-whole")
    p.tap("Back behind me", scroll=False)
    p.sh("input keyevent 4")
    p.see("Back to the directions")
    p.picture("p3-meetup")
    n = shown("from behind")
    p.tap("Back to the directions")
    time.sleep(1)
    p.picture("p4-at-once")
    wait("the way on the map again", lambda: shown("from behind") > n, 40)
    p.picture("p4-later")
    for i in range(4):
        time.sleep(1.5)
        p.picture(f"p4-{i}")
    there = {n: yellow(n + ".png")[0] for n in ("p3-at-once", "p3-whole", "p4-at-once", "p4-later", "p4-0", "p4-1", "p4-2", "p4-3")}
    print("    the way on the screen:", there, flush=True)
    assert min(there.values()) > 300, "an empty map"
    print("    ", [l for l in p.logs() if l.startswith("the map shows the way")], flush=True)


check("the whole way, and the meetup while the directions go on", whole)


def calm():
    new = [l for l in p.logs() if "new way" in l]
    assert not new, new


check("no new way, because the driver keeps to the old one", calm)


def stop_from_wrist():
    watch_sees(re.compile(r"^\d+(\.\d)? k?m$"), 20)
    w.sh("input swipe 225 380 225 90 300")
    time.sleep(1)
    w.picture("w7-buttons")
    w.tap("Stop sharing", scroll=False)
    wait("no position any more", lambda: f.live(me) is None, 10)
    assert p.has("End directions") and not p.has("Stop sharing"), p.texts()


# The wrist can stop the sharing.
check("Stop sharing on the watch: the position is gone from the database", stop_from_wrist)

until(route.d[-1] - 260)
with Take(p, "p5-arrive", 24, tiles="8x6"):
    until(route.d[-1] - 4)
    p.speed = 0.1
    p.at = route.at[-1][:2]


def arrived():
    wait("arrived", lambda: "directions: arrived" in p.logs(), 30)
    p.gone("End directions", 30)


check("arrived, and the directions closed by themselves", arrived)
print("    all that was said:", [l[6:] for l in p.logs() if l.startswith("says: ")], flush=True)
print("    the watch app was opened", len(opened), "times", flush=True)
f.close("cancelled")
check("the watch knows that the meetup is over", lambda: watch_sees("No meetup right now", 30))
w.picture("w8-over")


def switches():
    p.tap("Done", 40)
    p.tap("Settings")
    p.see("Open there when directions start")
    p.see("Buzz before each turn")
    p.picture("p6-settings")


check("the settings offer the switches for the watch", switches)


def no_watch():
    w.adb("reverse", "--remove-all")
    w.sh("am force-stop " + APP)
    p.gone("Open there when directions start", 40)
    assert not any("watch" in t.lower() for t in p.texts()), p.texts()
    p.picture("p7-no-watch")


check("without a watch the app does not speak of one", no_watch)


def whole_and_well():
    for x, name in ((p, "phone"), (w, "watch")):
        c = x.crash()
        assert not c, (name, c[:40])


check("no crash on phone and watch", whole_and_well)


def awake():
    # Android says "isn't responding" after 5 seconds. Once the app waited that long for the map.
    # Only our own app counts: the test phone's other programs stand still for longer now and then.
    ours = "--pid=" + p.sh(f"pidof {APP}").split()[0]
    longest = max([int(n) / 60 for n in re.findall(r"Skipped (\d+) frames", p.adb("logcat", "-d", ours, "-s", "Choreographer:I"))], default=0)
    print(f"    the phone app stood still for {longest:.1f} s at most", flush=True)
    assert longest < 4 and not p.has(re.compile("isn.t responding")), longest


check("the app never stands still for long", awake)
for x, name in ((p, "phone"), (w, "watch")):
    print("   ", name, [l.strip() for l in x.sh("dumpsys gfxinfo app.nearlythere").splitlines() if re.search("Total frames|Janky frames:|percentile", l)][:7])
print("\n".join("LOG " + l[:1100] for l in p.adb("logcat", "-d", "-s", "NearlyThere:I").splitlines()), flush=True)
for x in meet.friends:
    x.bye()
if bad:
    sys.exit(f"{len(bad)} things failed: {bad}")
