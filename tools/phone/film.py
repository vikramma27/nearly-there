"""Films a whole meetup with the phone's animations switched on: does everything move, and does nothing break?

usage: python3 film.py app.apk pictures
The strips it leaves behind show two pictures for every second.
"""
import re
import time

from meet import CENTRAL, T_NAGAR, friend, ok, p, wait
from phone import Take


assert p.sh("settings get global animator_duration_scale").strip() != "0.0", "animations are off"
p.at = CENTRAL
p.fresh()
with Take(p, "1-first-start", 11):
    p.see("Continue", scroll=False)
with Take(p, "2-name-to-home", 12):
    p.type("Meena")
    p.tap("I am 18 or older")
    p.tap(re.compile("^Continue$"))
p.see("Hello, Meena")
p.tap("Start a meetup")
p.tap("Use my location")
p.answer(True)
p.see("Starting point set")
with Take(p, "3-invite", 11):
    p.tap("Make the invite")
code = p.see(re.compile(r"^[2-9A-Z]{4} [2-9A-Z]{4}$"), 40).get("text").replace(" ", "")
f = friend()
with Take(p, "4-friend-joins", 12):
    f.join(code)
    p.see("Kavin has joined", 15)
    f.start(T_NAGAR)
p.see(re.compile("^Like "), 60)
with Take(p, "5-places", 8):
    pass
me = f.other()
with Take(p, "6-settled", 12):
    p.tap(re.compile("^Like "))
    vid, place = wait("my like", lambda: next(iter(f.meetup().get("likes", {}).get(me, {}).items()), None))[0]
    f.like({"id": vid, **place})
p.see("It's settled")
spot = (place["lat"], place["lon"])
p.tap("Share and start")
if p.sdk >= 33:
    p.answer(True)
p.see("Stop sharing", 30)
f.trip("SHARING")
with Take(p, "7-trip", 12):
    for i in range(6):
        k = .1 + i * .1
        p.at = tuple(a + (b - a) * k for a, b in zip(CENTRAL, spot))
        f.send(tuple(a + (b - a) * k for a, b in zip(T_NAGAR, spot)), 900 - 90 * i)
        time.sleep(1.6)
p.at = spot
wait("arrived", lambda: f.meetup()["people"][me].get("trip") == "ARRIVED", 90)
with Take(p, "8-both-here", 12):
    f.arrive()
    p.see("You both made it")
assert "alert SET_OFF" in p.logs() and "alert OFFLINE" not in p.logs(), [l for l in p.logs() if l.startswith("alert")]
f.wipe()
print("   ", [x.strip() for x in p.sh("dumpsys gfxinfo app.nearlythere").splitlines() if re.search("Total frames|Janky frames:|percentile", x)][:7])
c = p.crash()
if c:
    print("\n".join(c[:40]))
    raise SystemExit("The app crashed")
ok("a whole meetup with everything moving, no crash")
