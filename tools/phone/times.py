"""What happens when time runs out, clocks are wrong or the service is busy. Runs the trial app against a stand-in database on this computer.

usage: TRIAL=1 python3 times.py trial.apk pictures
"""
import re
import sys
import time

import meet
from friend import owner
from meet import CENTRAL, T_NAGAR, friend, ok, p, wait

MIN = 60_000


def together(f, night=False):
    """A meetup of both, from the link to the settled place. Returns the app's person."""
    p.at = CENTRAL
    p.start_as("Meena", link=f"nearlythere://join/m/{f.host(T_NAGAR, 'MALL')}", night=night)
    p.see("How are you travelling?", 40)
    me = f.other()
    p.tap("Use my location")
    p.answer(True, 6)
    p.see("Starting point set")
    p.tap("Show fair places")
    p.see(re.compile("^Like "), 60)
    place = {"id": "n5555555555", "n": "Test place", "lat": 13.0850, "lon": 80.2790}
    f.like(place)
    p.tap(re.compile("^Like Test place"))
    p.see("It's settled")
    return me


def age(f, minutes):
    owner(f"meetups/{f.m}/created", int(time.time() * 1000) - int(minutes * MIN))


f = friend("Kavin")
me = together(f)
p.tap("Share and start")
if p.sdk >= 33:
    p.answer(True)
p.see("Stop sharing", 30)
wait("my position", lambda: f.live(me))
p.sh("input keyevent 3")
age(f, 166)
p.notice("This meetup ends in 15 minutes")
p.open()
p.see("ends in less than 15 minutes")
p.picture("1-ends-soon")
p.tap("Add 1 hour")
wait("extended", lambda: f.meetup().get("extended"))
time.sleep(3)
assert not p.has("ends in less than 15 minutes")
ok("warned 15 minutes before the end, extended by one hour")
age(f, 226)
p.see("cannot be made longer again")
ok("a second extension is not offered")

p.adb("root")
time.sleep(3)
p.adb("wait-for-device")
p.sh("settings put global auto_time 0")
real = int(time.time())
p.sh(f"date @{real + 5 * 3600} >/dev/null")
time.sleep(6)
now = int(p.sh("date +%s"))
assert now > real + 4 * 3600, "the phone's clock could not be changed"
f.trip("SHARING")
f.send(T_NAGAR, 900)
p.see("Kavin is on the way")
assert f.live(me) and "closed" not in f.meetup()
p.sh("am force-stop " + meet.APP)
p.open()
p.see("Sharing is off", 40)
assert "closed" not in f.meetup()
ok("the phone's clock is 5 hours fast: the meetup goes on, also after a restart")
p.sh(f"date @{int(time.time())} >/dev/null")

age(f, 241)
p.see("time is up", 30)
p.picture("2-time-is-up")
ok("the meetup ended at its time")
p.tap("Done")

f = friend("Kavin")
me = together(f)
f.trip("SHARING")
f.arrive()
p.see("Kavin has arrived")
owner(f"meetups/{f.m}/people/{f.uid}/arrivedAt", int(time.time() * 1000) - 31 * MIN)
p.see("30 minutes after the first", 30)
p.picture("3-never-came")
ok("ended 30 minutes after the first arrival")
p.tap("Done")

f = friend("Kavin")
me = together(f)
p.tap("Choose another place")
p.see("Fair for both", 40)
for port in (9000,):
    p.sh(f"iptables -I OUTPUT -p tcp --dport {port} -j REJECT --reject-with tcp-reset")
p.see("service is not answering", 60)
p.picture("4-busy")
p.see(re.compile("^Like "), 40)
p.tap("Suggest a place by name")
p.type("Marina")
p.see(re.compile("Marina"), 20)
ok("service cannot be reached: said so, and places still work")
p.sh("iptables -D OUTPUT -p tcp --dport 9000 -j REJECT --reject-with tcp-reset")
c = p.crash()
print("\n".join("    log: " + l for l in p.logs()[-25:]))
if c:
    raise SystemExit("CRASH\n" + "\n".join(c[:60]))
ok("no crash")
