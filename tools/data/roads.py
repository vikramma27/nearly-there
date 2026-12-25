"""Builds the road file that lets the phone work out travel times by itself.

Only junctions are kept as points. The bends between two junctions are dropped after their length is measured.

File, little-endian, then gzip:
  "NTR1", u32 points, u32 roads
  points: zigzag varint pairs (lat, lon in 1e-5 degrees), each as the difference from the point before
  roads, sorted by first point: varint(first - previous first), zigzag varint(second - first),
         varint(length in metres), u8 kind (bits 0-3 class, bit 4 no going back, bit 5 not for motors, bit 6 not on foot)

usage: python roads.py roads.osm.pbf out_dir level     level: all | main
"""
import array
import collections
import gzip
import math
import struct
import sys

import osmium

CLASSES = ["motorway", "trunk", "primary", "secondary", "tertiary", "unclassified", "residential", "living_street", "service", "track", "path"]
SAME = {"motorway_link": "motorway", "trunk_link": "trunk", "primary_link": "primary", "secondary_link": "secondary", "tertiary_link": "tertiary",
        "road": "unclassified", "pedestrian": "path", "footway": "path", "steps": "path", "cycleway": "path", "bridleway": "path"}
MAIN = {"motorway", "trunk", "primary", "secondary", "tertiary", "unclassified"}
NO_BACK, NO_MOTOR, NO_FOOT = 16, 32, 64


def kind_of(t, level):
    h = t.get("highway")
    c = SAME.get(h, h)
    if c not in CLASSES or t.get("area") == "yes":
        return None
    if level == "main" and c not in MAIN:
        return None
    if c in ("service", "track", "path") or t.get("access") in ("no", "private") and t.get("motor_vehicle") not in ("yes", "permissive", "designated"):
        return None
    k = CLASSES.index(c)
    one = t.get("oneway")
    if one in ("yes", "1", "true") or one == "-1" or one is None and (h in ("motorway", "motorway_link") or t.get("junction") in ("roundabout", "circular")):
        k |= NO_BACK
    if t.get("motor_vehicle") in ("no", "private") or t.get("vehicle") in ("no", "private"):
        k |= NO_MOTOR
    if h in ("motorway", "motorway_link") or t.get("foot") in ("no", "private"):
        k |= NO_FOOT
    return k, one == "-1"


def metres(a, b):
    y = math.radians((a[0] + b[0]) / 2)
    return math.hypot((a[0] - b[0]) * 111_195, (a[1] - b[1]) * 111_195 * math.cos(y))


def varint(out, n):
    while n > 127:
        out.append(n & 127 | 128)
        n >>= 7
    out.append(n)


def zigzag(n):
    return n << 1 if n >= 0 else (-n << 1) - 1


def main(src, out, level):
    ways, uses, where = [], collections.Counter(), {}
    for w in osmium.FileProcessor(src, osmium.osm.NODE | osmium.osm.WAY).with_locations():
        if not w.is_way():
            continue
        k = kind_of({x.k: x.v for x in w.tags}, level)
        if k is None:
            continue
        refs = [(n.ref, n.lat, n.lon) for n in w.nodes if n.location.valid()]
        if len(refs) < 2:
            continue
        if k[1]:
            refs.reverse()
        ids = array.array("q", (r[0] for r in refs))
        for r in refs:
            where[r[0]] = (r[1], r[2])
            uses[r[0]] += 1
        uses[ids[0]] += 1
        uses[ids[-1]] += 1
        ways.append((k[0], ids))

    # Neighbours first: points sorted along small squares sit close together in the file, which makes the differences small.
    joints = [i for i, n in uses.items() if n > 1]
    joints.sort(key=lambda i: (int(where[i][0] * 20), int(where[i][1] * 20), where[i]))
    number = {i: n for n, i in enumerate(joints)}
    best = {}
    for k, ids in ways:
        start, length = ids[0], 0.0
        for a, b in zip(ids, ids[1:]):
            length += metres(where[a], where[b])
            if b in number:
                s, e = number[start], number[b]
                if s != e:
                    key = (s, e, k)
                    if not k & NO_BACK and s > e:
                        key = (e, s, k)
                    if key not in best or length < best[key]:
                        best[key] = length
                start, length = b, 0.0

    group = list(range(len(joints)))

    def root(x):
        while group[x] != x:
            group[x] = group[group[x]]
            x = group[x]
        return x

    for s, e, _ in best:
        group[root(s)] = root(e)
    sizes = collections.Counter(root(x) for x in range(len(joints)))
    biggest = sizes.most_common(1)[0][0]
    # Pieces that touch nothing else would trap a start point.
    keep = [x for x in range(len(joints)) if root(x) == biggest]
    new = {x: n for n, x in enumerate(keep)}
    roads = sorted((new[s], new[e], round(d), k) for (s, e, k), d in best.items() if s in new)

    body = bytearray(b"NTR1" + struct.pack("<II", len(keep), len(roads)))
    py = px = 0
    for x in keep:
        lat, lon = where[joints[x]]
        y, z = round(lat * 1e5), round(lon * 1e5)
        varint(body, zigzag(y - py))
        varint(body, zigzag(z - px))
        py, px = y, z
    last = 0
    for s, e, d, k in roads:
        varint(body, s - last)
        varint(body, zigzag(e - s))
        varint(body, max(1, d))
        body.append(k)
        last = s
    name = f"{out}/roads-{level}.ntr"  # not .gz: Android's build tools unpack such files and drop the ending
    with gzip.GzipFile(name, "wb", 9, mtime=0) as f:
        f.write(body)
    import os
    km = collections.Counter()
    for _, _, d, k in roads:
        km[CLASSES[k & 15]] += d / 1000
    print(f"### Roads, level {level}\n\npoints {len(keep):,} (left out as islands: {len(joints) - len(keep):,}), roads {len(roads):,}, "
          f"open {len(body) / 1e6:.1f} MB, **in the app {os.path.getsize(name) / 1e6:.1f} MB**\n")
    print("km:", {c: round(v) for c, v in km.most_common()})


if __name__ == "__main__":
    main(*sys.argv[1:])
