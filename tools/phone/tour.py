"""Every screen by day and by night, in English and in Tamil, with normal and with large letters. The pictures are for people to look at.

usage: TRIAL=1 python3 tour.py app-trial.apk pictures
"""
import re
import sys
import time

import meet
from meet import CENTRAL, OUT, T_NAGAR, friend, ok, p, wait
from friend import owner
from phone import APP

LOOKS = {"1-tamil": (True, False, "1.0"), "2-night": (False, True, "1.0"), "3-tamil-night-large": (True, True, "1.3")}


def dress(tamil=False, night=False, font="1.0"):
    p.sh(f"cmd locale set-app-locales {APP} --locales {'ta' if tamil else 'en'}")
    p.sh(f"settings put system font_scale {font}; cmd uimode night {'yes' if night else 'no'}")
    time.sleep(3)


def looks(name, down=True):
    """The same screen in every dress, from the top and further down. A change of dress must never lose what was entered."""
    for look, how in LOOKS.items():
        dress(*how)
        p.picture(f"{name}-{look}")
        if down:
            for i in range(3):
                p.swipe(True)
            time.sleep(1)
            p.picture(f"{name}-{look}-b")
            for i in range(5):
                p.swipe(False)
    dress()


# The stand-in database tells the phone to come back to 127.0.0.1, which on the phone is the phone. The second meetup needs that way as well.
p.adb("reverse", "tcp:9000", "tcp:9000")
f = friend()
p.at = CENTRAL
p.start_as("Meena", link=f"nearlythere://join/m/{f.host(T_NAGAR, 'MALL')}")
p.see("How are you travelling?", 40)
me = f.other()
p.tap("Use my location")
p.answer(True, 6)
p.see("Starting point set")
looks("a-start")
def total(k):
    return sum(d.get(k, 0) for d in (owner("counts") or {}).values() if isinstance(d, dict))
wait("this person counted", lambda: total("people") == 1 and total("new") == 1 and total("google") == 0)
assert set(owner(f"seen/{me}")) == {"d", "m"}, "the marker holds more than a day and a month"
ok("one person counted, once, and nothing about them is kept but the day and the month")
p.see("Starting point set")
ok("the chosen start is still there in every language and size")
p.tap("Show fair places")
p.see(re.compile("^Like "), 60)
f.like({"id": "n5555555555", "n": "Test place", "lat": 13.0850, "lon": 80.2790})
p.see("Kavin likes")
looks("b-places")
p.tap(re.compile("^Like Test place"))
p.see("It's settled")
looks("c-settled")
p.tap("Share and start")
p.answer(True)
p.see("Stop sharing", 30)
f.trip("SHARING")
f.send(T_NAGAR, 900)
p.see(re.compile("15 min"))
looks("d-trip")
wait("sharing still on", lambda: f.live(me))
ok("sharing went on in every language and size")
p.tap("I'm here")
f.arrive()
p.see("You both made it", 30)
looks("e-both", down=False)
p.tap("Done")
p.see("Hello, Meena")
looks("f-home")
p.tap("Settings")
p.see("Privacy notice")
looks("g-settings")
p.tap("Privacy notice")
time.sleep(2)
looks("h-privacy", down=False)
p.tap("Back", scroll=False)
p.tap("Back", scroll=False)
p.tap("Start a meetup")
p.tap("Use my location")
p.see("Starting point set")
looks("i-create")
p.tap("Make the invite")
p.see(re.compile(r"^[2-9A-Z]{4} [2-9A-Z]{4}$"), 60)
looks("j-invite")
c = p.crash()
assert not c, c[:40]
ok("no crash")
for x in meet.friends:
    x.bye()
