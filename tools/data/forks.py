"""Finds the places where a driver on a big road must choose between a flyover and the road beside or below it.

usage: python forks.py roads.osm.pbf [out.json] [test.tsv]
The second file holds the forks of the five cities for the engine tests: what the raw map says, found without the app's own code.
"""
import collections
import json
import math
import sys

import osmium

BIG = {"motorway", "trunk", "primary", "secondary"}
LINK = {b + "_link" for b in BIG}
ANY = BIG | LINK | {"tertiary", "tertiary_link", "unclassified", "residential", "service", "living_street", "road"}
CITIES = {"Chennai": (12.80, 79.98, 13.25, 80.35), "Coimbatore": (10.90, 76.85, 11.12, 77.10), "Madurai": (9.83, 78.02, 10.02, 78.22), "Tiruchirappalli": (10.70, 78.60, 10.90, 78.80), "Salem": (11.57, 78.05, 11.75, 78.25)}

ways, uses, where = [], collections.Counter(), {}
for w in osmium.FileProcessor(sys.argv[1], osmium.osm.NODE | osmium.osm.WAY).with_locations().with_filter(osmium.filter.KeyFilter("highway")):
    if not w.is_way():
        continue
    t = w.tags
    h = t.get("highway")
    if h not in ANY or t.get("access") in ("no", "private"):
        continue
    ids = [n.ref for n in w.nodes if n.location.valid()]
    if len(ids) < 2:
        continue
    for n in w.nodes:
        if n.location.valid():
            where[n.ref] = (n.lat, n.lon)
            uses[n.ref] += 1
    one = t.get("oneway")
    if one == "-1":
        ids.reverse()
    single = one in ("yes", "1", "true", "-1") or h in ("motorway", "motorway_link") or t.get("junction") in ("roundabout", "circular")
    up = t.get("bridge", "no") != "no"
    layer = int(t["layer"]) if "layer" in t and t["layer"].lstrip("-").isdigit() else (1 if up else 0)
    ways.append((ids, h, single, up, layer, t.get("tunnel", "no") != "no", t.get("name:en") or t.get("name") or "", t.get("ref") or "", t.get("destination") or ""))

out = collections.defaultdict(list)
into = collections.defaultdict(list)
for i, w in enumerate(ways):
    ids = w[0]
    for d in (1,) if w[2] else (1, -1):
        s = ids if d == 1 else ids[::-1]
        for k, n in enumerate(s):
            if k < len(s) - 1 and (k == 0 or uses[n] > 1):
                out[n].append((i, d, k))
            if k > 0 and (k == len(s) - 1 or uses[n] > 1):
                into[n].append((i, d, k))


def metres(a, b):
    return math.hypot((a[0] - b[0]) * 111195, (a[1] - b[1]) * 111195 * math.cos(math.radians(a[0])))


def bearing(a, b):
    return math.degrees(math.atan2((b[1] - a[1]) * math.cos(math.radians(a[0])), b[0] - a[0])) % 360


def turn(a, b):
    return (b - a + 180) % 360 - 180


def line(i, d):
    return ways[i][0] if d == 1 else ways[i][0][::-1]


def ahead(i, d, k, far):
    """Follows a choice for some metres, always straight on. Gives the points and what was driven on."""
    pts, kinds, left = [where[line(i, d)[k]]], [[i, 0]], far
    while left > 0:
        s = line(i, d)
        for n in s[k + 1:]:
            left -= metres(pts[-1], where[n])
            kinds[-1][1] += metres(pts[-1], where[n])
            pts.append(where[n])
            if left <= 0:
                return pts, kinds
        b = bearing(pts[-2], pts[-1])
        best = min(((abs(turn(b, bearing(pts[-1], where[line(*x[:2])[x[2] + 1]]))), x) for x in out[s[-1]] if ways[x[0]][1] in ANY), default=None)
        if best is None or best[0] > 50:
            return pts, kinds
        i, d, k = best[1]
        kinds.append([i, 0])
    return pts, kinds


def at(pts, far):
    left = far
    for a, b in zip(pts, pts[1:]):
        m = metres(a, b)
        if m >= left:
            f = left / m
            return a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f
        left -= m
    return pts[-1]


def levels(kinds):
    """Where a choice first goes up and how many metres it stays up; the same for down."""
    out, m = {}, 0
    for j, long in kinds:
        w = ways[j]
        side = "u" if w[3] else "d" if w[5] else ""
        if side:
            a = out.setdefault(side, [round(m), 0])
            a[1] += long
        m += long
    return {k: [a, round(b)] for k, (a, b) in out.items()}


found = []
for n, ins in into.items():
    if len(out[n]) < 2:
        continue
    for i, d, k in ins:
        if ways[i][1] not in BIG | LINK:
            continue
        s = line(i, d)
        back = bearing(where[s[k - 1]], where[n])
        choices = []
        for x in out[n]:
            t = line(*x[:2])
            if t[x[2] + 1] == s[k - 1]:
                continue
            pts, kinds = ahead(*x, 450)
            if len(pts) < 2:
                continue
            a = turn(back, bearing(where[n], at(pts, 60)))
            if abs(a) < 45:
                choices.append((a, x, pts, kinds))
        if len(choices) < 2 or not any(ways[c[1][0]][1] in BIG | LINK for c in choices):
            continue
        choices.sort(key=lambda c: c[0])
        ups = [any(ways[j][3] and ways[j][4] > 0 for j, _ in c[3]) for c in choices]
        unders = [any(ways[j][5] or ways[j][4] < 0 for j, _ in c[3]) for c in choices]
        gap = metres(at(choices[0][2], 200), at(choices[-1][2], 200))
        kind = "flyover" if any(ups) and not all(ups) else "underpass" if any(unders) and not all(unders) else "level"
        found.append({"at": where[n], "kind": kind, "gap": round(gap), "turns": [round(c[0]) for c in choices], "up": ups, "named": [bool(ways[c[1][0]][6] or ways[c[1][0]][7]) for c in choices],
                      "signed": any(ways[j][8] for c in choices for j, _ in c[3][:2]), "roads": [ways[c[1][0]][1] for c in choices], "back": round(back), "paths": [levels(c[3]) for c in choices]})

print(f"{len(ways)} roads, {len(found)} forks met by a driver on a big road")
box = lambda f, b: b[0] <= f["at"][0] <= b[2] and b[1] <= f["at"][1] <= b[3]
rows = {"Tamil Nadu": found, **{c: [f for f in found if box(f, b)] for c, b in CITIES.items()}}
print(f"{'':16}{'forks':>7}{'flyover':>9}{'underpass':>11}{'level':>7}{'fly, roads within 30 m':>24}{'fly, name or number on both':>29}{'signs':>7}")
for c, f in rows.items():
    fly = [x for x in f if x["kind"] == "flyover"]
    print(f"{c:16}{len(f):7}{len(fly):9}{sum(x['kind'] == 'underpass' for x in f):11}{sum(x['kind'] == 'level' for x in f):7}{sum(x['gap'] <= 30 for x in fly):24}{sum(all(x['named']) for x in fly):29}{sum(x['signed'] for x in f):7}")
if len(sys.argv) > 2:
    json.dump(found, open(sys.argv[2], "w"))
if len(sys.argv) > 3:
    with open(sys.argv[3], "w", newline="\n") as f:
        f.write("# city, lat, lon, direction in which one arrives, then for each road ahead: turn, u or d + metres until it goes up or down + metres it stays so, or -. Made by tools/data/forks.py\n")
        for c, b in CITIES.items():
            for x in found:
                if box(x, b) and x["kind"] != "level":
                    f.write("\t".join([c, f"{x['at'][0]:.5f}", f"{x['at'][1]:.5f}", str(x["back"])] + [f"{t}:" + ("".join(f"{k}{a}+{n}" for k, (a, n) in p.items()) or "-") for t, p in zip(x["turns"], x["paths"])]) + "\n")
