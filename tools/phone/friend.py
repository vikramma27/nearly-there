"""The other person: talks to the same database as the app, under the same rules, as a signed-in guest."""
import json
import os
import random
import string
import time
import urllib.error
import urllib.request

# In a trial run everything goes to the stand-in on this computer, where the owner of the test may also turn back the time.
TRIAL = os.environ.get("TRIAL") == "1"
DB = "http://127.0.0.1:9000" if TRIAL else "https://nearly-there-app-default-rtdb.asia-southeast1.firebasedatabase.app"
NS = "&ns=nearly-there-app-default-rtdb" if TRIAL else ""
AUTH = "http://127.0.0.1:9099/identitytoolkit.googleapis.com" if TRIAL else "https://identitytoolkit.googleapis.com"
KEY = os.environ.get("FIREBASE_API_KEY") or "missing"
SIGNS = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
NOW = {".sv": "timestamp"}


class Denied(Exception):
    pass


def call(url, method="GET", body=None, **more):
    r = urllib.request.Request(url, method=method, data=None if body is None else json.dumps(body).encode(), headers={"Content-Type": "application/json", **more})
    try:
        return json.load(urllib.request.urlopen(r, timeout=20))
    except urllib.error.HTTPError as e:
        # The address holds a key, so only the server's own words are passed on.
        text = e.read().decode("utf-8", "replace")
        if e.code in (400, 401) and "ermission" in text:
            raise Denied() from None
        raise RuntimeError(f"{e.code} {text[:200]}") from None


def owner(path, value=None):
    """Only in a trial: reads or writes past the rules, to look at what is really stored or to make a meetup older than it is."""
    assert TRIAL
    return call(f"{DB}/{path}.json?x=1{NS}", "GET" if value is None else "PUT", value, Authorization="Bearer owner")


class Friend:
    def __init__(self, name):
        self.name = name
        r = call(f"{AUTH}/v1/accounts:signUp?key={KEY}", "POST", {"returnSecureToken": True})
        self.uid, self.token = r["localId"], r["idToken"]
        self.m = self.code = None

    def get(self, path):
        return call(f"{DB}/{path}.json?auth={self.token}{NS}")

    def put(self, path, value):
        return call(f"{DB}/{path}.json?auth={self.token}{NS}", "DELETE" if value is None else "PUT", value)

    def update(self, values):
        return call(f"{DB}/.json?auth={self.token}{NS}", "PATCH", values)

    def denied(self, work):
        try:
            work()
        except Denied:
            return True
        return False

    # --- as the host ---
    def host(self, spot, cats="", mode="CAR"):
        self.m = "".join(random.choices(string.ascii_letters + string.digits, k=20))
        self.code = "".join(random.choices(SIGNS, k=8))
        self.put(f"meetups/{self.m}", {"host": self.uid, "created": NOW, **({"cats": cats} if cats else {})})
        self.put(f"codes/{self.code}", {"m": self.m, "until": int(time.time() * 1000) + 170 * 60000})
        self.start(spot, mode)
        return self.code

    # --- as the guest ---
    def join(self, code):
        self.code = code
        self.m = self.get(f"codes/{code}")["m"]
        self.put(f"meetups/{self.m}/guest", self.uid)
        self.put(f"meetups/{self.m}/people/{self.uid}", {"name": self.name, "device": "scripted-friend", "mode": "TWO_WHEELER"})

    # --- both ---
    def start(self, spot, mode="TWO_WHEELER"):
        self.put(f"meetups/{self.m}/people/{self.uid}", {"name": self.name, "device": "scripted-friend", "mode": mode, "start": {"lat": spot[0], "lon": spot[1], "rough": False}})

    def meetup(self):
        return self.get(f"meetups/{self.m}")

    def other(self):
        m = self.meetup()
        return m["guest"] if m["host"] == self.uid else m["host"]

    def like(self, place, on=True):
        self.put(f"meetups/{self.m}/likes/{self.uid}/{place['id']}", {k: place[k] for k in ("n", "lat", "lon")} if on else None)

    def trip(self, state):
        self.put(f"meetups/{self.m}/people/{self.uid}/trip", state)

    def send(self, spot, eta, weak=False):
        self.put(f"live/{self.m}/{self.uid}", {"lat": spot[0], "lon": spot[1], "at": NOW, "d": "scripted-friend", "eta": eta, "weak": weak})

    def live(self, uid):
        return self.get(f"live/{self.m}/{uid}")

    def arrive(self):
        self.update({f"live/{self.m}/{self.uid}": None, f"meetups/{self.m}/people/{self.uid}/trip": "ARRIVED", f"meetups/{self.m}/people/{self.uid}/arrivedAt": NOW})

    def close(self, why):
        self.update({f"meetups/{self.m}/closed": {"by": self.uid, "why": why}, f"live/{self.m}/{self.uid}": None, f"meetups/{self.m}/people/{self.uid}": None, f"meetups/{self.m}/likes/{self.uid}": None})

    def wipe(self):
        self.update({f"live/{self.m}/{self.uid}": None, f"meetups/{self.m}/people/{self.uid}": None, f"meetups/{self.m}/likes/{self.uid}": None})

    def bye(self):
        """Leaves nothing behind, also not the account."""
        try:
            if self.m:
                try:
                    self.update({f"codes/{self.code}": None, f"meetups/{self.m}": None})
                except (Denied, RuntimeError):
                    self.wipe()
        except (Denied, RuntimeError):
            pass
        try:
            call(f"{AUTH}/v1/accounts:delete?key={KEY}", "POST", {"idToken": self.token})
        except RuntimeError:
            pass
