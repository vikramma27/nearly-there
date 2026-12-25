"""Whole meetups on GitHub's Android phone, with a scripted friend on the other side.

usage: python3 meet.py app.apk pictures host|guest|edges
"""
import json
import re
import sys
import time

from friend import Denied, Friend
from phone import APP, Phone

CENTRAL = (13.0827, 80.2757)
MAPS = "com.google.android.apps.maps"
T_NAGAR = (13.0418, 80.2341)
TAMBARAM = (12.9249, 80.1275)
MADURAI = (9.9252, 78.1198)

APK, OUT = sys.argv[1:3]
p = Phone(pictures=OUT)
friends = []
T0 = time.time()


def ok(text):
    print(f"ok {time.time() - T0:5.0f}s: {text}", flush=True)


def friend(name="Kavin"):
    f = Friend(name)
    friends.append(f)
    return f


def wait(what, work, seconds=20, every=0.5):
    """Waits until work() gives something and returns it with the seconds it took."""
    t = time.time()
    while time.time() - t < seconds:
        try:
            r = work()
        except Denied:
            r = None
        if r:
            return r, time.time() - t
        time.sleep(every)
    p.picture("waited-in-vain")
    raise SystemExit(f"Did not happen in {seconds} s: {what}")


def towards(a, b, part):
    return a[0] + (b[0] - a[0]) * part, a[1] + (b[1] - a[1]) * part


def together(f, night=False):
    """A meetup of both, from the link to the settled place. For the trial tests. Returns the app's person."""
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


def host():
    began = time.time()
    p.at = CENTRAL
    p.start_as("Meena")
    p.see("Hello, Meena")
    p.picture("1-home")
    p.tap("Start a meetup")
    p.tap("Use my location")
    assert p.answer(True), "Android did not ask for the location"
    p.see("Starting point set")
    p.picture("2-create")
    p.tap("Café")
    time.sleep(max(0, began + 75 - time.time()))  # Firebase hangs up after a minute without work
    p.tap("Make the invite")
    for turned in (1, 0):  # the phone is turned while the invite is made, so the form is built anew twice
        p.sh(f"settings put system accelerometer_rotation 0; settings put system user_rotation {turned}")
        time.sleep(1.5)
    n = p.see(re.compile(r"^[2-9A-Z]{4} [2-9A-Z]{4}$"), 40)
    code = n.get("text").replace(" ", "")
    p.picture("3-invite")
    ok("invite made from the phone's own position")

    f = friend()
    f.join(code)
    p.see("Kavin has joined", 15)
    me = f.other()
    third = friend("Mallory")
    third.m = f.m
    assert third.denied(lambda: third.get(f"meetups/{f.m}")) and third.denied(lambda: third.put(f"meetups/{f.m}/guest", third.uid)) and third.denied(lambda: third.get(f"live/{f.m}"))
    ok("friend joined, a third person gets nothing")
    t = time.time()
    f.start(T_NAGAR)
    p.see(re.compile("^Like "), 40)
    said = [l for l in p.logs() if "ready in" in l or "suggestions" in l]
    print("   ", said, "on the screen after %.0f s" % (time.time() - t))
    assert any("ready in" in l for l in said), "the roads were not read"
    p.picture("4-places")
    start = f.meetup()["people"][me]["start"]
    assert abs(start["lat"] - CENTRAL[0]) < .001 and abs(start["lon"] - CENTRAL[1]) < .001, start
    p.tap(re.compile("^Like "))
    (vid, place), _ = wait("my like in the database", lambda: next(iter(f.meetup().get("likes", {}).get(me, {}).items()), None))
    place = {"id": vid, **place}
    spot = (place["lat"], place["lon"])
    f.like(place)
    p.see("It's settled")
    v, _ = wait("the settled place", lambda: f.meetup().get("venue"))
    assert v["id"] == vid
    p.picture("5-settled")
    ok(f"both like {place['n']}: settled")

    assert not f.live(me), "a position was shared before the consent"
    p.tap("Share and start")
    if p.sdk >= 33:
        assert p.answer(True), "Android did not ask for notifications"
    p.see("Stop sharing", 30)
    wait("my first position", lambda: f.live(me))
    p.notice("Sharing your position with Kavin")
    ok("sharing, with the notification")

    seen = []
    t = time.time()
    while time.time() - t < 36:
        p.at = towards(CENTRAL, spot, min(0.6, (time.time() - t) / 60))
        x = f.live(me)
        if x and (not seen or seen[-1][1] != x["at"]):
            seen.append((time.time(), x["at"], x["lat"]))
        time.sleep(0.8)
    gaps = [b[1] - a[1] for a, b in zip(seen, seen[1:])]
    assert len(seen) >= 4 and max(gaps) <= 10_000 and seen[-1][2] != seen[0][2], gaps
    ok(f"{len(seen)} positions in 36 s, longest gap {max(gaps) / 1000:.1f} s")

    f.trip("SHARING")
    f.send(T_NAGAR, 1200)
    p.see(re.compile("Kavin: 20 min"))
    p.see("Kavin is on the way")
    p.picture("6-trip")
    p.sh("input keyevent 3")
    time.sleep(4)
    f.send(towards(T_NAGAR, spot, .8), 280)
    p.notice("Kavin is nearly there")
    ok("friend's position and time are shown; told when they are near, with the app in the background")

    p.open()
    p.tap("Stop sharing")
    _, took = wait("my position removed", lambda: not f.live(me), 10, 0.2)
    assert took < 5, took
    assert f.meetup()["people"][me]["trip"] == "STOPPED"
    p.see("Sharing is off")
    p.picture("7-stopped")
    ok(f"Stop removed the position after {took:.1f} s")

    p.tap("Share again")
    p.see("Stop sharing")
    wait("my position again", lambda: f.live(me))
    p.sh("am force-stop " + APP)
    _, took = wait("my position removed by the server", lambda: not f.live(me), 120)
    ok(f"app killed: the server removed the position by itself after {took:.0f} s")
    p.open()
    p.see("Sharing is off", 30)
    time.sleep(6)
    assert not f.live(me) and f.meetup()["people"][me]["trip"] == "STOPPED"
    ok("meetup is back after the restart, and nothing is shared without a tap")

    p.at = spot
    p.tap("Share again")
    _, took = wait("arrived", lambda: f.meetup()["people"][me].get("trip") == "ARRIVED", 75)
    wait("my position removed", lambda: not f.live(me))
    p.see("You're here")
    p.see("You: Here")
    assert not p.has("Share again")
    p.picture("8-arrived")
    ok(f"arrival noticed after {took:.0f} s at the place")
    f.arrive()
    p.see("You both made it")
    p.picture("9-both")
    f.wipe()
    wait("the meetup removed from the database", lambda: f.denied(f.meetup) and f.get(f"codes/{code}") is None, 45, 2)
    ok("both arrived; the meetup is gone from the database")
    p.tap("Done")
    p.see(place["n"])
    ok("it is in the history on the phone")


def guest():
    f = friend("Kavin")
    code = f.host(T_NAGAR, "RESTAURANT")
    p.start_as("Meena", link=f"nearlythere://join/m/{code}")
    p.see("How are you travelling?", 30)
    me = wait("the guest", lambda: f.meetup().get("guest"))[0]
    print("   ", [l for l in p.logs() if "joined in" in l])
    ok("joined by a link on a phone that never had the app open")
    p.tap("Use my location")
    p.answer(False)
    p.see("pick a spot on the map instead")
    p.picture("1-denied")
    p.tap("Pick on the map")
    p.see("Your starting point")
    p.type("Chennai Central")
    p.hide_keyboard()
    time.sleep(3)
    p.picture("2-picker")
    print("    found for 'Chennai Central':", [w for w in p.texts() if w][:12])
    p.see("Not known here", 10, scroll=False)
    p.type("")
    if p.has("Clear"):
        p.tap("Clear")
    p.tap("Chennai", scroll=False)
    time.sleep(2)
    p.tap("Use this spot", scroll=False)
    p.see("Starting point set")
    p.tap("Show fair places")
    p.see(re.compile("^Like "), 40)
    s = f.meetup()["people"][me]["start"]
    assert abs(s["lat"] - 13.0827) < .01 and abs(s["lon"] - 80.2707) < .01, s
    ok("no location permission: started from a pin on the map")

    p.tap(re.compile("^Like "))
    mine, _ = wait("my like", lambda: f.meetup().get("likes", {}).get(me))
    a = next(iter(mine))
    other = {"id": "n5555555555", "n": "Test place of Kavin", "lat": 13.0604, "lon": 80.2496}
    f.like(other)
    p.see("Kavin likes another place")
    p.picture("3-differ")
    time.sleep(3)
    assert "venue" not in f.meetup()
    ok("different likes: both are shown and nothing is chosen by itself")
    p.tap(re.compile("^Like Test place of Kavin"))
    p.see("It's settled")
    assert wait("settled", lambda: f.meetup().get("venue"))[0]["id"] == other["id"]
    p.tap("Choose another place")
    wait("open again", lambda: "venue" not in f.meetup())
    p.see(re.compile("Kavin likes"))
    time.sleep(3)
    assert "venue" not in f.meetup(), "settled again by itself"
    ok("settled by a second like, and opened again")
    f.like({"id": a, **mine[a]})
    p.see("It's settled")
    v = f.meetup()["venue"]
    if MAPS in p.sh("pm list packages -e"):
        p.tap("Open my maps app")
        wait("the maps app in front", lambda: MAPS in p.sh("dumpsys activity activities | grep -E 'ResumedActivity'"))
        print("    handed over:", p.sh("dumpsys activity activities | grep -m1 -oE 'dat=(google.navigation|geo):[^ ]*'").strip())
        p.picture("4-maps")
        ok("the way is handed over to the maps app")
        p.sh("pm disable-user --user 0 " + MAPS)
        p.see("It's settled")
    p.tap("Open my maps app")
    p.see("%.6f,%.6f" % (v["lat"], v["lon"]))
    p.picture("4-no-maps")
    ok("no maps app: the exact spot of the database is shown to copy, to 6 decimals")
    f.close("cancelled")
    p.see("Kavin cancelled the meetup")
    p.picture("5-cancelled")
    p.tap("Done")
    ok("told that the host cancelled")

    p.tap("I have an invite code")
    for text, answer in (("hello", "There is no valid code"), ("2222 2222", "does not exist")):
        p.type(text)
        p.tap(re.compile("^Join$"))
        p.see(answer)
        p.sh("am force-stop " + APP)
        p.open()
        p.tap("I have an invite code")
    g, h = friend("A"), friend("B")
    h.join(g.host(T_NAGAR))
    p.type(g.code)
    p.tap(re.compile("^Join$"))
    p.see("Someone has already joined")
    ok("wrong, unknown and used codes are each explained")


def edges():
    f = friend("Kavin")
    p.at = CENTRAL
    p.start_as("Meena", link=f"nearlythere://join/m/{f.host(MADURAI, 'BEACH')}", night=True)
    p.see("How are you travelling?", 30)
    p.tap("Walk")
    p.tap("Use my location")
    p.answer(True)
    p.see("Starting point set")
    p.tap("Show fair places")
    p.see("too far to walk", 60)
    p.picture("1-far")
    ok("60 km and more: warned, and walking became bus or train")
    f.start((13.0835, 80.2760))
    p.see("almost neighbours", 40)
    p.picture("2-near")
    ok("almost neighbours: places close by")
    p.tap(p.aside("Beach", "Theatre")) if p.has("Show all kinds") else None
    place = {"id": "n5555555555", "n": "Test place", "lat": 13.0850, "lon": 80.2790}
    me = f.other()
    f.like(place)
    p.tap(re.compile("^Like Test place"))
    p.see("It's settled")
    p.tap("Share and start")
    if p.sdk >= 33:
        p.answer(False)
    p.see("Stop sharing", 30)
    if p.sdk >= 33:
        p.see("Notifications are off")
    ok("notifications refused: said on the screen")
    wait("my position", lambda: f.live(me))
    p.sh("svc wifi disable; svc data disable")
    p.see("No internet", 40)
    p.picture("3-offline")
    p.at = (13.0800, 80.2700)
    time.sleep(8)
    p.sh("svc wifi enable; svc data enable")
    x, took = wait("the newest position after the gap", lambda: (lambda l: l and abs(l["lat"] - 13.0800) < .0005 and l)(f.live(me)), 90)
    ok(f"offline and back: only the newest position arrived, {took:.0f} s after the line was back")
    f.trip("SHARING")
    f.send((13.0700, 80.2600), 900)
    p.see("Kavin is on the way")
    p.see(re.compile("seconds old"), 80)
    p.see("Kavin is offline", 80)
    p.picture("4-friend-offline")
    ok("friend's silence: old after 60 s, offline after 120 s")
    p.sh("settings put secure location_mode 0")
    time.sleep(3)
    if p.has("Turn on location"):  # Android 16 puts its own window on top
        p.tap(re.compile("^Close$"), scroll=False)
    p.see("Location is switched off", 40)
    w, _ = wait("the weak sign", lambda: (f.live(me) or {}).get("weak"), 60)
    ok("GPS off: last good position stays, marked as not exact")
    p.sh("settings put secure location_mode 3")
    p.tap("Leave the meetup")
    p.tap(re.compile("^Leave$"))
    wait("closed", lambda: f.meetup().get("closed", {}).get("why") == "left")
    assert f.denied(lambda: f.live(me)), "live positions can be read after the end"
    assert me not in f.meetup().get("people", {})
    p.see("Hello, Meena")
    ok("left: the friend is told and nothing of me is left in the database")
    p.tap("Settings")
    p.see("Delete my account and data")
    assert not any("watch" in t.lower() for t in p.texts()), p.texts()
    p.picture("5-settings")
    ok("someone without a watch reads nothing about one")
    p.tap("Delete my account and data")
    p.tap("Delete everything")
    p.see("Pick a fair place", 40)
    ok("account and data deleted")


def permissions():
    """What Android says this app may do. Two of these would break the promise to the user."""
    have = set(re.findall(r"(\S+permission\.\S+?)(?::|\s|$)", p.sh(f"dumpsys package {APP}")))
    for bad in ("ACCESS_BACKGROUND_LOCATION", "AD_ID", "READ_CONTACTS", "READ_PHONE_STATE", "READ_PHONE_NUMBERS"):
        assert not any(bad in h for h in have), bad
    ok("no background location, advertising ID, contacts or phone number permission")


print(p.adb("install", "-r", APK).strip())
p.adb("logcat", "-c")
if __name__ == "__main__":
    try:
        permissions()
        {"host": host, "guest": guest, "edges": edges}[sys.argv[3]]()
    finally:
        c = p.crash()
        if c:
            print("CRASH\n" + "\n".join(c[:60]))
        print("\n".join("    log: " + l for l in p.logs()[-25:]))
        for x in friends:
            x.bye()
    if c:
        raise SystemExit("The app crashed")
    ok("no crash")
