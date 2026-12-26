"""Permission withdrawn during a trip, approximate location, favourites. Runs the trial app against a stand-in database on this computer.

usage: TRIAL=1 python3 gaps.py trial.apk pictures
"""
import re
import time

from meet import APP, CENTRAL, friend, ok, p, together, wait

FINE, COARSE = "android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_COARSE_LOCATION"

f = friend("Ka\u202evin\u200b")
me = together(f)
p.tap("Share and start")
p.answer(True, 6)
p.see("Stop sharing", 30)
p.see("Kavin has not set off yet")
ok("a friend's name with signs that turn the text around is shown as plain Kavin")
wait("my position", lambda: f.live(me))
p.sh(f"pm revoke {APP} {FINE}; pm revoke {APP} {COARSE}")
_, took = wait("my position removed", lambda: not f.live(me), 120)
# The position goes first, the notification a moment after it.
wait("the notification gone", lambda: not any("Sharing your position" in t for t in p.notices()), 10)
p.open()
p.see(re.compile("^(Sharing is off|No access to your location)"), 40)
p.picture("1-taken-away")
time.sleep(6)
assert not f.live(me)
ok(f"permission taken away during the trip: position gone after {took:.0f} s, nothing shared afterwards")

p.sh("am force-stop " + APP)
p.sh(f"pm grant {APP} {COARSE}")
p.open()
p.tap("Share again")
p.see("Stop sharing", 30)
x, _ = wait("a rough position", lambda: f.live(me), 60)
assert abs(x["lat"] - CENTRAL[0]) < .04 and abs(x["lon"] - CENTRAL[1]) < .04, x
p.picture("2-rough")
print("    sent:", x)
ok("only an approximate location: sharing works with it")
p.tap("Directions")
p.answer(False, 5)
p.see("Directions need your exact location")
ok("directions say that they need the exact one")

f.close("cancelled")
p.see("Kavin cancelled the meetup")
p.tap("Add Test place to favourites")
p.tap("Done")
p.see("Favourite places")
p.sh("am force-stop " + APP)
p.open()
p.see("Test place")
p.picture("3-favourite")
p.tap("Remove Test place from favourites")
p.gone("Test place")
ok("favourites are kept on the phone and can be removed")

c = p.crash()
print("\n".join("    log: " + l for l in p.logs()[-25:]))
if c:
    raise SystemExit("CRASH\n" + "\n".join(c[:60]))
ok("no crash")
