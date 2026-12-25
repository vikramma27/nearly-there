"""Puts the newest published places and roads into the app, so that a new version starts with them. Run it shortly before a new version is built.

usage: python tools/fresh.py
"""
import datetime
import gzip
import hashlib
import json
import pathlib
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app/src/main/assets"
TO = {"venues": ASSETS / "venues.json", "all": ASSETS / "roads-all.ntr", "main": ASSETS / "roads-main.ntr", "guide": ASSETS / "guide.ntr", "forks": ROOT / "engine/src/test/resources/forks.tsv"}


def get(url):
    return urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "NearlyThere"}), timeout=120).read()


found = []
for u in ("https://vikramma27.github.io/nearly-there-app/live.json", "https://github.com/vikramma27/nearly-there-app/releases/download/live/live.json"):
    try:
        found.append(json.loads(get(u)))
    except (OSError, ValueError) as e:
        print(f"{u}: {e}")
# The same map may lie there twice for a while: in the older form the source was one text.
j = max(found, key=lambda x: (x["at"], isinstance(x["from"], list)))
new = {}
for k in TO:
    f = j["files"][k]
    for source in j["from"]:
        try:
            b = get(source + f["f"])
        except OSError as e:
            print(f"{source}: {e}")
            continue
        if len(b) == f["n"] and hashlib.sha256(b).hexdigest() == f["sha"]:
            break
    else:
        raise SystemExit(f"{f['f']} cannot be fetched. Nothing changed.")
    new[k] = gzip.decompress(b) if k == "venues" else b
# Only when all are here and whole. They belong together, because they come from the same map.
for k, b in new.items():
    TO[k].write_bytes(b)
    print(f"{TO[k].relative_to(ROOT)}: {len(b) / 1e6:.2f} MB")
at = datetime.datetime.fromtimestamp(j["at"] / 1000, datetime.timezone.utc)
(ASSETS / "map-date.txt").write_text(f"{at:%Y-%m-%dT%H:%M:%SZ}", encoding="ascii")
print(f"The map as of {at:%d %B %Y, %H:%M} UTC, {j['places']} places")
