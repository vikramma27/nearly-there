"""A drive through Chennai with the app's own directions, on a phone with a watch beside it.

usage: TRIAL=1 ANDROID_SERIAL=emulator-5554 python3 drive.py app-trial.apk pictures
The phone follows the way that the app has found, at the speed of city traffic. The test version writes that way into its log.
"""
import math
import re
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
w.sh("settings put global stay_on_while_plugged_in 7; svc power stayon true")


def watch_open():
    w.sh(f"am start -W -n {APP}/.watch.WatchActivity")


def watch_sees(want, seconds=15):
    n = w.see(want, seconds, scroll=False)
    return n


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
                parts.setdefault(m[1], {})[int(m[2])] = [tuple(map(float, x.split(","))) for x in m[4].split()]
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
        return tuple(a + (b - a) * k for a, b in zip(self.at[i - 1], self.at[i]))


watch_open()
watch_sees("Your phone is out of reach", 30)
w.picture("w1-no-phone")
ok("the watch says when it cannot reach the phone")
p.adb("forward", "tcp:5601", "tcp:5601")
w.adb("reverse", "tcp:5601", "tcp:5601")

f = friend("Kavin")
p.at = START
p.start_as("Meena", link=f"nearlythere://join/m/{f.host(meet.T_NAGAR, 'MALL')}")
p.see("How are you travelling?", 40)
me = f.other()
p.tap("Car")
p.tap("Use my location")
p.answer(True, 6)
p.see("Starting point set")
p.tap("Show fair places")
p.see(re.compile("^Like "), 60)
watch_sees("Choose the place on your phone", 30)
w.picture("w2-places")
f.like(PLACE)
p.tap(re.compile("^Like Test place"))
p.see("It's settled")
watch_sees("Test place", 20)
assert not any("Stop" in x or "Share" in x or "Start" in x for x in w.texts() if "phone" not in x), w.texts()
w.picture("w3-settled")
ok("the watch follows the meetup, and offers no way to start sharing")

p.tap("Share and start")
if p.sdk >= 33:
    p.answer(True)
p.see("Stop sharing", 30)
f.trip("SHARING")
f.send(meet.T_NAGAR, 900)
watch_sees(re.compile("^15$"), 20)
w.picture("w4-two-lights")
delays = []
for minutes in (13, 11, 9, 7):
    t = time.time()
    f.send(meet.T_NAGAR, minutes * 60)
    wait(f"{minutes} minutes on the watch", lambda: any(f"theirs={minutes * 60} " in l for l in w.logs()[-12:]), 15, .05)
    delays.append(time.time() - t)
    time.sleep(1)
print("    from the friend's phone to the watch:", " ".join(f"{d:.1f}" for d in delays), "s", flush=True)
assert sorted(delays)[1] < 4, delays
ok("the friend's time reaches the watch in seconds")
assert any("On the way" in t or "Nearly There" in t for t in w.notices()), w.notices()
ok("the trip stands on the watch face")

p.tap("Directions")
with Take(p, "p1-begin", 14):
    p.tap("Got it", scroll=False)
    wait("a way", lambda: any(l.startswith("route ") for l in p.logs()), 60)
    time.sleep(2)
route = Route()
print("    ", [l for l in p.logs() if l.startswith(("directions:", "picture:"))][-4:], f"{route.d[-1]:.0f} m,", route.signs, flush=True)
assert any(s[1] in ("UP", "BELOW") for s in route.signs), "this drive should meet a flyover"
assert p.has("End directions") and p.has("Stop sharing")
ok("the way is found on the phone, and sharing can still be stopped with one tap")
watch_sees(re.compile(r"^\d+(\.\d)? k?m$"), 20)
w.picture("w5-way")

began = time.time() + 1
p.speed = SPEED
p.at = lambda: route.spot((time.time() - began) * SPEED)
place = lambda: (time.time() - began) * SPEED
fork = next(s for s in route.signs if s[1] in ("UP", "BELOW"))
said = "Take the flyover" if fork[1] == "UP" else "Stay below the flyover"
friendly = 420


def until(m):
    global friendly
    while place() < m:
        friendly = max(60, friendly - 4)
        f.send(meet.T_NAGAR, friendly)
        time.sleep(min(4, max(.2, (m - place()) / SPEED)))


until(max(20, fork[0] - 330))
print("    before the flyover:", p.texts()[:12], flush=True)
with Snaps(w, "w6-fork"):
    with Take(p, "p2-fork", 40, tiles="10x8"):
        time.sleep(4)
        watch_sees(said, 10)
        print("    watch:", w.texts(), flush=True)
        p.picture("p2-before")
        assert p.has(said), p.texts()
        until(fork[0] + 160)
ok(f"before the fork phone and watch both say: {said}")
calls = [l[6:] for l in p.logs() if l.startswith("says: ")]
print("    said so far:", calls, "| felt:", [l for l in w.logs() if l.startswith("buzz")], flush=True)
assert any("flyover" in c for c in calls)
wait("the buzz of the flyover", lambda: any(l == ("buzz UP" if fork[1] == "UP" else "buzz BELOW") for l in w.logs()), 5)
ok("the voice says it, and the wrist feels it")
p.tap("See the whole way")
time.sleep(3)
p.picture("p3-whole")
p.tap("Back behind me", scroll=False) if p.has("Back behind me") else None
p.sh("input keyevent 4")
p.see("Back to the directions")
ok("the meetup can be seen while the directions go on")
p.tap("Back to the directions")
time.sleep(2)
p.picture("p4-later")
print("    ", [l for l in p.logs() if "new way" in l], flush=True)
assert not any("new way" in l for l in p.logs()), "a new way although the driver kept to the old one"

# The wrist can stop the sharing.
w.sh("input swipe 225 380 225 90 300")
time.sleep(1)
w.picture("w7-buttons")
w.tap("Stop sharing", scroll=False)
wait("no position any more", lambda: f.live(me) is None, 10)
ok("Stop sharing on the watch: the position is gone from the database")
assert p.has("End directions") and not p.has("Stop sharing"), p.texts()

until(route.d[-1] - 260)
with Take(p, "p5-arrive", 24, tiles="8x6"):
    until(route.d[-1] - 4)
    p.speed = 0.1
    p.at = route.at[-1]
wait("arrived", lambda: "directions: arrived" in p.logs(), 30)
p.gone("End directions", 30)
ok("arrived, and the directions closed by themselves")
print("    all that was said:", [l[6:] for l in p.logs() if l.startswith("says: ")], flush=True)
f.close("cancelled")
watch_sees("No meetup right now", 30)
w.picture("w8-over")
for x, name in ((p, "phone"), (w, "watch")):
    c = x.crash()
    assert not c, (name, c[:40])
print("   ", [x.strip() for x in p.sh("dumpsys gfxinfo app.nearlythere").splitlines() if re.search("Total frames|Janky frames:|percentile", x)][:7])
ok("no crash on phone and watch")
for x in meet.friends:
    x.bye()
