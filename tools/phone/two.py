"""One meetup between two real copies of the app on two Android phones, through the real database.

usage: python3 two.py app.apk pictures serial-a serial-b
"""
import re
import sys
import time
from concurrent.futures import ThreadPoolExecutor

from phone import APP, Phone

APK, OUT, SA, SB = sys.argv[1:]
CENTRAL, T_NAGAR = (13.0827, 80.2757), (13.0418, 80.2341)
a, b = Phone(SA, OUT + "/meena"), Phone(SB, OUT + "/kavin")
T0 = time.time()
pool = ThreadPoolExecutor(4)


def ok(text):
    print(f"ok {time.time() - T0:5.0f}s: {text}", flush=True)


def both(work):
    return [x.result() for x in [pool.submit(work, a), pool.submit(work, b)]]


def finish():
    crash = a.crash() + b.crash()
    for n, x in (("Meena", a), ("Kavin", b)):
        print("\n".join(f"    {n}: {l}" for l in x.logs()[-15:]))
    if crash:
        raise SystemExit("CRASH\n" + "\n".join(crash[:60]))


both(lambda p: (p.adb("install", "-r", APK), p.adb("logcat", "-c")))
a.at, b.at = CENTRAL, T_NAGAR
try:
    pool.submit(b.start_as, "Kavin")
    a.start_as("Meena")
    a.tap("Start a meetup")
    a.tap("Use my location")
    a.answer(True)
    a.see("Starting point set")
    a.tap("Make the invite")
    code = a.see(re.compile(r"^[2-9A-Z]{4} [2-9A-Z]{4}$"), 40).get("text").replace(" ", "")
    b.see("Hello, Kavin", 40)
    t = time.time()
    b.open(f"https://nearly-there-app.web.app/m/{code}")
    b.see("How are you travelling?", 40)
    took = time.time() - t
    ok(f"Kavin joined by the link, {took:.1f} s from the tap to the next screen; {[l for l in b.logs() if 'joined' in l]}")
    assert took < 10, took
    a.see("Kavin has joined", 15)
    b.tap("Use my location")
    b.answer(True)
    b.see("Starting point set")
    b.tap("Show fair places")
    both(lambda p: p.see(re.compile("^Like "), 60))
    ok(f"both see places; {[l for x in (a, b) for l in x.logs() if 'suggestions' in l]}")

    # The same place, liked at the same moment.
    na = a.see(re.compile("^Like "))
    name = next(w for w in a.words(na) if w.startswith("Like "))
    nb = b.see(re.compile("^" + re.escape(name)))
    pool.submit(a.tap, na)
    b.tap(nb)
    both(lambda p: p.see("It's settled", 30))
    assert a.has(name[5:]) and b.has(name[5:])
    both(lambda p: p.picture("1-settled"))
    ok(f"liked at the same moment: {name[5:]} is settled on both phones")

    def go(p):
        p.tap("Share and start")
        if p.sdk >= 33:
            p.answer(True)
        p.see("Stop sharing", 40)

    both(go)
    a.see("Kavin is on the way", 40)
    b.see("Meena is on the way", 40)
    both(lambda p: p.picture("2-trip"))
    ok("each sees the other on the way")

    b.sh("svc wifi disable; svc data disable")
    t = time.time()
    a.see("Kavin is offline", 260)
    a.picture("3-friend-offline")
    ok(f"Kavin's phone lost its connection: Meena was told after {time.time() - t:.0f} s")
    b.sh("svc wifi enable; svc data enable")
    a.see("Kavin is on the way", 120)
    ok("and is back")

    a.tap("I'm here")
    b.see("Meena has arrived", 30)
    a.see("You're here")
    b.tap("I'm here")
    both(lambda p: p.see("You both made it", 30))
    both(lambda p: p.picture("4-both"))
    ok("both arrived, on both phones")
finally:
    finish()
ok("no crash")
