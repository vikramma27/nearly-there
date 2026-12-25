"""The newest places and roads: found, checked, taken over, and never replaced by something damaged. Runs the trial app against a stand-in for the place
where they are published, and against a stand-in database, both on this computer.

usage: TRIAL=1 python3 live.py trial.apk pictures
"""
import datetime
import gzip
import hashlib
import http.server
import json
import pathlib
import re
import struct
import threading
import time
import zlib

from meet import APP, CENTRAL, T_NAGAR, friend, ok, p, wait

ASSETS = pathlib.Path(__file__).resolve().parents[2] / "app/src/main/assets"
files, asked = {}, []


class Handler(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        name = self.path.split("?")[0].strip("/")
        b = files.get(name)
        part = re.match(r"bytes=(\d+)-(\d+)$", self.headers.get("Range") or "")
        asked.append((name, bool(part)))
        if b is None:
            return self.send_error(404)
        if part:
            a, z = int(part[1]), int(part[2])
            self.send_response(206)
            self.send_header("Content-Range", f"bytes {a}-{z}/{len(b)}")
            b = b[a:z + 1]
        else:
            self.send_response(200)
        self.send_header("Content-Length", str(len(b)))
        self.end_headers()
        self.wfile.write(b)

    def log_message(self, *a):
        pass


def serve():
    s = http.server.ThreadingHTTPServer(("0.0.0.0", 5700), Handler)
    threading.Thread(target=s.serve_forever, daemon=True).start()
    return s


def other_names(b, end):
    """The road file with other street names, as after a correction on the map: the squares of Chennai are packed anew, all others stay the same."""
    n = struct.unpack_from("<I", b, 4)[0]
    head, body, index = bytearray(b[:8]), bytearray(), bytearray(b"NTI1" + struct.pack("<I", n))
    start, changed = 8 + 16 * n, 0
    rows = [struct.unpack_from("<hhIII", b, 8 + 16 * i) for i in range(n)]
    first = min(r[2] for r in rows)
    gap = b[start:first]
    for row, column, offset, packed, size in rows:
        x = b[offset:offset + packed]
        raw = zlib.decompress(x, -15)
        assert len(raw) == size
        names = struct.unpack_from("<I", raw)[0]
        new = raw[4:4 + names].replace(b"Road", b"Roa" + end).replace(b"Salai", b"Sala" + end).replace(b"Street", b"Stree" + end)
        if (row, column) in NEAR and new != raw[4:4 + names]:
            z = zlib.compressobj(9, zlib.DEFLATED, -15)
            x = z.compress(raw[:4] + new + raw[4 + names:]) + z.flush()
            changed += 1
        at = first + len(body)
        body += x
        head += struct.pack("<hhIII", row, column, at, len(x), size)
        index += struct.pack("<hhIIII", row, column, at, len(x), size, zlib.crc32(x))
    assert changed, "no street of Chennai was renamed"
    return bytes(head) + gap + bytes(body), bytes(index)


def publish(at, places, name="live.json", damage=None, roads=None):
    """Lays the files out as data/publish.py does."""
    files.clear()
    content = {"venues": ("json.gz", gzip.compress(json.dumps(places, ensure_ascii=False).encode())), "all": ("ntr", (ASSETS / "roads-all.ntr").read_bytes()), "main": ("ntr", (ASSETS / "roads-main.ntr").read_bytes()),
               "guide": ("ntr", (roads or ROADS)[0]), "index": ("idx", (roads or ROADS)[1])}
    info = {"v": 1, "id": str(at), "at": at, "from": ["http://10.0.2.2:5700/first/", "http://10.0.2.2:5700/"], "places": len(places), "files": {}}
    for k, (end, b) in content.items():
        f = f"{k}-{at}.{end}"
        info["files"][k] = {"f": f, "n": len(b), "sha": hashlib.sha256(b).hexdigest()}
        files[f] = bytes(len(b)) if k == damage else b
    files[name] = json.dumps(info).encode()


def again():
    p.sh("am force-stop " + APP)
    p.sh("logcat -c")
    p.open()


def log(want, seconds=60):
    return wait(f"in the log: {want}", lambda: next((l for l in p.logs() if want in l), None), seconds)[0]


venues = json.loads((ASSETS / "venues.json").read_text("utf-8"))
HOUR = 3_600_000
now = max(int(time.time() * 1000), int(datetime.datetime.fromisoformat((ASSETS / "map-date.txt").read_text().strip().replace("Z", "+00:00")).timestamp() * 1000) + 6 * HOUR)

# Which squares belong to Chennai is read from the file itself: those with the most streets around the two people.
raw = (ASSETS / "guide.ntr").read_bytes()
rows = [struct.unpack_from("<hhIII", raw, 8 + 16 * i) for i in range(struct.unpack_from("<I", raw, 4)[0])]
NEAR = {(r, c) for r, c, *_ in rows if 128 <= r <= 132 and 799 <= c <= 803}
ROADS = other_names(raw, b"x")

# 1. Without a network at the place where the data is published, the places of the app itself are shown, with their date.
f = friend("Kavin")
p.at = CENTRAL
p.start_as("Meena", link=f"nearlythere://join/m/{f.host(T_NAGAR, 'MALL')}")
p.see("How are you travelling?", 40)
p.tap("Use my location")
p.answer(True, 6)
p.see("Starting point set")
p.tap("Show fair places")
p.see(re.compile("^Like "), 60)
likes = lambda: [w[5:] for w in p.texts() if w.startswith("Like ")]
known = {v["n"]: v for v in venues}
seen = [n for n in likes() if n in known]
assert len(seen) >= 1, likes()
print("    shown:", seen, flush=True)
log("no newer places")
p.see(re.compile("^(Places as of|These places are from)"))
p.picture("1-from-the-app")
ok("nobody answers: the places that came with the app, and their date")

# 2. New ones appear, only at the second address. The list on the screen changes by itself.
first = known[seen[0]]
new = [{**v, "n": "Live " + v["n"]} if v["id"] == first["id"] else v for v in venues]
publish(now, new, "spare.json")
server = serve()
p.see("Like Live " + first["n"], 100)
print("   ", log("newest places are of"), flush=True)
assert "Like " + first["n"] not in p.texts()
p.picture("2-newest")
assert ("live.json", False) in asked and ("spare.json", False) in asked, asked
ok("a place that was renamed on the map changes on the screen without a tap, also when only the second address answers")

print("   ", log("newest roads are here", 90), flush=True)
p.tap("Like Live " + first["n"])
f.like({**{k: first[k] for k in ("id", "lat", "lon")}, "n": "Live " + first["n"]})
p.see("It's settled")
print("   ", log("newest roads for directions", 60), flush=True)
parts = [n for n, part in asked if part and not n.startswith("first/")]
assert any(n.startswith("first/") for n, _ in asked), asked  # there is nothing, so the second source has to give it
assert parts and all(n.startswith("guide-") for n in parts), asked
assert not any(n.startswith("guide-") and not part for n, part in asked), "the whole road file was fetched"
ok(f"settled: the changed squares of the way are fetched at once, {len(parts)} of {len(rows)}")


def directions():
    p.tap("Directions")
    p.answer(True, 4)
    if p.has("Got it"):
        p.tap("Got it", scroll=False)
    wait("a way", lambda: any(l.startswith("route ") for l in p.logs()), 60)
    signs = [l for l in p.logs() if l.startswith("onto ")]
    print("    onto:", signs[:6], flush=True)
    assert any(x in l for l in signs for x in ("Roax", "Salax", "Streex")), signs
    assert not any(re.search(r"\b(Road|Salai|Street)\b", l) for l in signs), signs


directions()
p.picture("3-directions")
p.tap("End directions")
ok("the directions use the newest roads")

# 3. The place disappears from the map.
publish(now + 2 * HOUR, [v for v in new if v["id"] != first["id"]])
again()
p.see("The newest map no longer has this place", 60)
p.picture("4-gone")
ok("a settled place that is no longer on the map: the app says so")

# 4. Something damaged is refused, and the good list stays.
publish(now + 4 * HOUR, venues[:5500], damage="venues")
again()
log("damaged on the way")
publish(now + 5 * HOUR, venues[:900])
again()
log("too few places")
publish(now + 6 * HOUR, new, damage="guide", roads=other_names(raw, b"z"))
again()
p.see("It's settled")
log("no newer roads for directions", 60)
ok("a damaged list, a list that is much too short and a damaged road square are refused")

# 5. Without a network everything that was fetched stays in use.
server.shutdown()
server.server_close()
again()
p.see("It's settled")
log("(fetched) ready in", 60)
directions()
p.tap("End directions")
ok("without a network, the newest data that was fetched before is used")

f.close("cancelled")
p.tap("Done", 40)
p.tap("Settings")
p.see(re.compile("^Places as of"))
p.see(re.compile("^Roads as of"))
p.picture("5-settings")
ok("the settings show the dates")

c = p.crash()
print("\n".join("    log: " + l for l in p.logs()[-25:]))
if c:
    raise SystemExit("CRASH\n" + "\n".join(c[:60]))
ok("no crash")
