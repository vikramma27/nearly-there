"""A second phone of the same person, a made-up position and a guest account that no longer exists. Runs the trial app against a stand-in database on this computer.

usage: TRIAL=1 python3 faults.py trial.apk pictures
"""
import re
import time

from friend import AUTH, call, owner
from meet import CENTRAL, T_NAGAR, friend, ok, p, together, wait


def share():
    p.tap("Share and start")
    if p.sdk >= 33:
        p.answer(True, 6)
    p.see("Stop sharing", 30)


f = friend("Kavin")
me = together(f)
share()
wait("my position", lambda: f.live(me))
mine = f.meetup()["people"][me]["device"]
owner(f"meetups/{f.m}/people/{me}/device", "another-phone")
_, took = wait("this phone's position removed", lambda: not f.live(me), 15, 0.3)
p.see("open on another phone of yours")
p.picture("1-other-phone")
time.sleep(12)
assert not f.live(me), "this phone went on sharing"
assert not any("Sharing your position" in t for t in p.notices())
ok(f"another phone took over: this one stopped and its position was gone after {took:.1f} s")
p.tap("Use this phone")
wait("this phone again", lambda: f.meetup()["people"][me]["device"] == mine)
p.see(re.compile("Share (and start|again)"))
assert not f.live(me)
ok("taken back, and nothing is shared without a tap")

p.tap(re.compile("Share (and start|again)"))
p.see("Stop sharing", 30)
wait("my position", lambda: f.live(me))
p.sh("appops set com.android.shell android:mock_location allow")
made_up = (CENTRAL[0] - .05, CENTRAL[1] - .05)
for name in ("fused", "gps", "network"):
    p.sh(f"cmd location providers add-test-provider {name}; cmd location providers set-test-provider-enabled {name} true")
for _ in range(12):
    for name in ("fused", "gps", "network"):
        p.sh(f"cmd location providers set-test-provider-location {name} --location {made_up[0]},{made_up[1]} --accuracy 5")
    x = f.live(me)
    assert not x or abs(x["lat"] - made_up[0]) > .01, "a made-up position was sent"
    time.sleep(1)
p.see("made-up position")
p.picture("2-made-up")
ok("a made-up position is noticed and not sent")
for name in ("fused", "gps", "network"):
    p.sh(f"cmd location providers remove-test-provider {name}")
p.tap("Leave the meetup")
p.tap(re.compile("^Leave$"))
p.see("Hello, Meena")
wait("closed", lambda: f.meetup().get("closed", {}).get("why") == "left")
assert owner(f"live/{f.m}") is None, "a position was left in the database"
ok("left: the last position is deleted, not only hidden")

# What Firebase does to guests after 30 days. Two hours later the phone's old proof has run out as well.
call(AUTH.replace("identitytoolkit.googleapis.com", "emulator/v1/projects/nearly-there-app/accounts"), "DELETE", Authorization="Bearer owner")
p.sh("am force-stop app.nearlythere")
p.adb("root")
time.sleep(3)
p.adb("wait-for-device")
p.sh("settings put global auto_time 0")
p.sh(f"date @{int(time.time()) + 2 * 3600} >/dev/null")
p.open()
p.see("Hello, Meena")
p.tap("Start a meetup")
p.tap("Use my location")
p.answer(True, 4)
p.see("Starting point set")
p.tap("Make the invite")
p.see(re.compile(r"^[2-9A-Z]{4} [2-9A-Z]{4}$"), 60)
p.picture("3-new-guest")
code = p.see(re.compile(r"^[2-9A-Z]{4} [2-9A-Z]{4}$")).get("text").replace(" ", "")
ok("the guest account was deleted by the clean-up: the app made a new one and carried on")

# The anonymous totals. This phone's clock is two hours fast, but the day comes from the server.
def total(k, day=None):
    return sum(d.get(k, 0) for n, d in (owner("counts") or {}).items() if isinstance(d, dict) and (day is None or n == str(day)))
before = total("met")
f = friend("Kavin")
f.join(code)
f.start(T_NAGAR)
me = f.other()
p.see(re.compile("^Like "), 60)
f.like({"id": "n5555555555", "n": "Test place", "lat": 13.0850, "lon": 80.2790})
p.tap(re.compile("^Like Test place"))
p.see("It's settled")
share()
p.tap("I'm here")
p.see("You're here")
f.arrive()
p.see("You both made it", 30)
wait("the meetup counted", lambda: total("met") == before + 1)
today = (int(time.time()) + 19_800) // 86_400
assert total("met", today) == before + 1 and total("people") == total("people", today), owner("counts")
assert set(owner(f"seen/{me}")) == {"d", "m", "l"}, owner(f"seen/{me}")
ok(f"a finished meetup is counted once, on the right day: {owner('counts')}")

c = p.crash()
print("\n".join("    log: " + l for l in p.logs()[-25:]))
if c:
    raise SystemExit("CRASH\n" + "\n".join(c[:60]))
ok("no crash")
