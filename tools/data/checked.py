"""Puts the online checks (tools/data/checked/*.json) into the venue file. Can be run again and again.

usage: python3 checked.py venues.json

A check says: this place, already in OpenStreetMap, was found on an official page on that day.
It never adds a place and never changes where a place is.
"""
import json
import pathlib
import re
import sys

DAY = "2026-12-25"
HERE = pathlib.Path(__file__).parent / "checked"
# Left out by hand on 2026-12-25, because the evidence was thin: the page said "not available", was years old,
# showed no current films, contradicted another official page, or could not be opened at all.
WEAK = [("madurai", "bhima"), ("tiruchirappalli", "ramakrishna"), ("tiruchirappalli", "sona m"), ("tiruchirappalli", "domino"), ("tiruchirappalli", "woodland"),
        ("tiruchirappalli", "butterfly"), ("coimbatore", "lulu"), ("coimbatore", "senthil"), ("salem", "silk farm")]
# The brand's page shows one time for all its shops, which other official pages contradict.
NO_HOURS = ["thalappakat", "chai kings"]
CATEGORIES = {"theatre", "mall", "shopping", "restaurant", "cafe", "hotel", "beach", "park"}
HOURS = re.compile(r"(24/7|((Mo|Tu|We|Th|Fr|Sa|Su)([-,](Mo|Tu|We|Th|Fr|Sa|Su))* (\d\d:\d\d-\d\d:\d\d(,\d\d:\d\d-\d\d:\d\d)*|off)(; ?)?)+)$")

path = pathlib.Path(sys.argv[1])
venues = json.loads(path.read_text("utf-8"))
by = {v["id"]: v for v in venues}
for v in venues:
    v.pop("t", None), v.pop("d", None)
for f in sorted(HERE.glob("*.json")):
    if "missing" in f.stem:
        continue
    done = skipped = hours = 0
    for c in json.loads(f.read_text("utf-8")):
        name = (c["name"] + " " + (c.get("name_fix") or "")).lower()
        williams = f.stem == "tiruchirappalli" and "adyar" in name and "william" in ((c.get("address") or "") + c.get("evidence", "")).lower()
        v = by.get(c["id"])
        if v is None or williams or any(f.stem == city and w in name for city, w in WEAK):
            skipped += 1
            print("  left out:", f.stem, c["name"])
            continue
        assert c["source"].startswith("http"), c
        # "visited" is the day a person stood at the entrance and compared the pin.
        v["t"], v["d"] = (2, c["visited"]) if c.get("visited") else (1, DAY)
        if c.get("address"):
            v["a"] = c["address"].strip()
        if c.get("category"):
            assert c["category"] in CATEGORIES, c
            v["c"] = c["category"]
        if c.get("name_fix"):
            v["n"] = c["name_fix"].strip()
        if c.get("hours") and not any(w in name for w in NO_HOURS):
            if HOURS.match(c["hours"]):
                v["h"] = c["hours"]
                hours += 1
            else:
                print("  hours not understood:", c["name"], c["hours"])
        done += 1
    print(f"{f.stem}: {done} checked online, {hours} with official hours, {skipped} left out")
path.write_text(json.dumps(venues, ensure_ascii=False, separators=(",", ":")), "utf-8", newline="\n")
print("total checked:", sum("t" in v for v in venues))
