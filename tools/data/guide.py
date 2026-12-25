"""Builds the file for the app's own directions: every bend, name and level of the roads, cut into squares, so that a phone only opens the ones around its trip.

It holds the same roads as roads-all.ntr, from the same extract, and the service roads that run from one of them to another beside a big road:
a driver at a flyover has to be told about them. Nothing in it is guessed: what the map does not know is left out.

File, little-endian, each square packed by itself (raw deflate):
  "NTG1", u32 squares, then for each: i16 row, i16 column (0.1 degree), u32 offset from the start of the file, u32 packed length, u32 open length
  square: ten columns one after the other, each with its length in bytes as u32 before it. Like stands beside like, so it packs well.
    0 texts: varint count, each: varint length + UTF-8 of "name \\t Tamil name \\t number \\t name of the flyover"
    1 points: varint count, each varint(id - last id). A point is listed in the square it lies in
    2 their latitudes, 3 their longitudes: zigzag in 1e-5 degrees since the last point, the first since the south-west corner
    4 signals: varint count, each varint(index - last index): points with a traffic signal within 40 m
    5 roads: varint count, sorted by first point, each: varint(index of the first point - last), varint(zigzag(second id - first id)), varint bends
    6 kinds: u8 each (bits 0-3 class, bit 4 no going back, bit 5 not for motors, bit 6 not on foot, bit 7 slip road)
    7 more: u8 each (bits 0-2 level + 3, bit 3 roundabout, bit 4 tunnel, bits 5-7 lanes, 0 unknown), varint text (0 none)
    8 bends of all roads: zigzag lat, zigzag lon since the bend before; then the second point the same way, but only when it lies in another square
    9 forbidden turns: varint count, each: varint index of the point, varint(zigzag(id before - id)), varint(zigzag(id after - id)), u8 0 forbidden, 1 only this one

usage: python guide.py roads.osm.pbf out_dir
"""
import collections
import math
import os
import re
import struct
import sys
import zlib

import osmium

from roads import CLASSES, NO_BACK, kind_of, metres, varint, zigzag

SQUARE = 10_000  # 1e-5 degrees


def simpler(pts, off):
    """Leaves out bends that move the line by less than `off` metres."""
    if len(pts) < 3:
        return pts
    keep = [False] * len(pts)
    keep[0] = keep[-1] = True
    todo = [(0, len(pts) - 1)]
    squeeze = math.cos(math.radians(pts[0][0]))
    while todo:
        a, b = todo.pop()
        if b - a < 2:
            continue
        ay, ax = pts[a]
        by, bx = pts[b][0] - ay, (pts[b][1] - ax) * squeeze
        n = by * by + bx * bx
        far, at = -1.0, a
        for i in range(a + 1, b):
            y, x = pts[i][0] - ay, (pts[i][1] - ax) * squeeze
            t = max(0.0, min(1.0, (y * by + x * bx) / n)) if n else 0.0
            d = math.hypot(y - t * by, x - t * bx) * 111_195
            if d > far:
                far, at = d, i
        if far > off:
            keep[at] = True
            todo += [(a, at), (at, b)]
    return [p for p, k in zip(pts, keep) if k]


def plain(t):
    return re.sub(r"\s+", " ", t or "").strip()[:80]


def whole(p):
    return round(p[0] * 1e5), round(p[1] * 1e5)


def beside_big(maybe, ways):
    """Of all service roads those with both ends on known roads, one of them big. Car parks, yards and drives to a house do not come through this."""
    known, big = set(), set()
    for _, k, ids, *_ in ways:
        known.update(ids)
        if k & 15 <= 3:
            big.update(ids)
    out = []
    for w, points in maybe:
        a, b = w[2][0], w[2][-1]
        if a != b and a in known and b in known and (a in big or b in big) and sum(metres(p, q) for p, q in zip(points, points[1:])) >= 60:
            out.append(w)
    return out


def gather(src):
    ways, uses, where, signals, bans, maybe = [], collections.Counter(), {}, set(), [], []
    for o in osmium.FileProcessor(src).with_locations():
        if o.is_node():
            if o.tags.get("highway") == "traffic_signals":
                signals.add(o.id)
            continue
        if o.is_relation():
            t = {x.k: x.v for x in o.tags}
            rule = t.get("restriction") or t.get("restriction:motorcar") or ""
            if t.get("type") == "restriction" and rule.startswith(("no_", "only_")):
                m = {"from": [], "via": [], "to": []}
                for x in o.members:
                    if x.role in m:
                        m[x.role].append((x.type, x.ref))
                if len(m["via"]) == 1 and m["via"][0][0] == "n":
                    bans += [(f[1], m["via"][0][1], g[1], rule.startswith("only_")) for f in m["from"] for g in m["to"]]
            continue
        t = {x.k: x.v for x in o.tags}
        k = kind_of(t, "all")
        service = t.get("highway") == "service" and not t.get("service") and t.get("access") not in ("no", "private", "customers", "permit")
        if service:
            # As a small street, which it is for a driver, so that all rules for one-way roads hold; then with its own class.
            k = kind_of({**t, "highway": "residential"}, "all")
            k = k and (k[0] - CLASSES.index("residential") + CLASSES.index("service"), k[1])
        if k is None:
            continue
        refs = [(n.ref, n.lat, n.lon) for n in o.nodes if n.location.valid()]
        if len(refs) < 2:
            continue
        if k[1]:
            refs.reverse()
        for r in refs:
            where[r[0]] = (r[1], r[2])
        h = t["highway"]
        up, down = t.get("bridge", "no") != "no", t.get("tunnel", "no") not in ("no", "building_passage")
        layer = int(t["layer"]) if re.fullmatch(r"-?\d", t.get("layer", "")) else 0
        # Many flyovers carry only the word bridge, and some layers are set on plain ground.
        level = max(1, layer) if up else min(-1, layer) if down else 0
        lanes = int(t["lanes"]) if re.fullmatch(r"\d", t.get("lanes", "")) else 0
        name, tamil = plain(t.get("name:en") or t.get("name")), plain(t.get("name:ta"))
        if not tamil and re.search("[\u0b80-\u0bff]", name):
            name, tamil = "", name
        fly = plain(t.get("bridge:name:en") or t.get("bridge:name")) if up else ""
        text = "\t".join((name, tamil, plain(t.get("ref")).split(";")[0], fly))
        one = ((o.id, k[0] | (128 if h.endswith("_link") else 0), [r[0] for r in refs],
                     max(-3, min(4, level)) + 3 | (8 if t.get("junction") in ("roundabout", "circular") else 0) | (16 if down else 0) | min(lanes, 7) << 5, text if text.strip() else ""))
        if service:
            maybe.append((one, [where[r[0]] for r in refs]))
        else:
            ways.append(one)
    more_ways = beside_big(maybe, ways)
    print(f"service roads beside big roads: {len(more_ways):,} of {len(maybe):,}")
    ways += more_ways
    for w in ways:
        uses.update(w[2])
        uses.update((w[2][0], w[2][-1]))

    joints = [i for i, n in uses.items() if n > 1]
    joints.sort(key=lambda i: (int(where[i][0] * 20), int(where[i][1] * 20), where[i]))
    number = {i: n for n, i in enumerate(joints)}

    roads, touching, near = [], collections.defaultdict(list), set()
    for way, k, ids, more, text in ways:
        a = 0
        for b in range(1, len(ids)):
            if ids[b] not in number:
                continue
            piece = ids[a:b + 1]
            a = b
            if len(piece) < 2 or piece[0] == piece[-1] and len(piece) < 4:
                continue
            shape = simpler([where[i] for i in piece], 1.5 if k & 15 <= 4 else 3.5)
            n = len(roads)
            roads.append((number[piece[0]], number[piece[-1]], k, more, text, shape))
            touching[way, piece[0]].append(n)
            touching[way, piece[-1]].append(n)
            for i, x in enumerate(piece):
                if x in signals:
                    for end, part in ((piece[0], piece[:i + 1]), (piece[-1], piece[i:])):
                        if sum(metres(where[p], where[q]) for p, q in zip(part, part[1:])) <= 40:
                            near.add(number[end])

    # Pieces that touch nothing else would trap a trip.
    group = list(range(len(joints)))

    def root(x):
        while group[x] != x:
            group[x] = group[group[x]]
            x = group[x]
        return x

    for s, e, *_ in roads:
        group[root(s)] = root(e)
    biggest = collections.Counter(map(root, range(len(joints)))).most_common(1)[0][0]
    on = [root(x) == biggest for x in range(len(joints))]

    place = [whole(where[i]) for i in joints]
    square = lambda x: (place[x][0] // SQUARE, place[x][1] // SQUARE)
    points, inside, turns = collections.defaultdict(list), collections.defaultdict(list), collections.defaultdict(list)
    for x in range(len(joints)):
        if on[x]:
            points[square(x)].append(x)
    for r in roads:
        if on[r[0]]:
            inside[square(r[0])].append(r)
    used = 0
    for f, via, g, only in bans:
        if via not in number or not on[number[via]]:
            continue
        x = number[via]
        other = lambda way: [roads[n][1] if roads[n][0] == x else roads[n][0] for n in touching.get((way, via), [])]
        before, after = other(f), other(g)
        # A way that goes on beyond the crossing would make the rule unclear, so such rules are left out.
        if len(before) == 1 and len(after) == 1:
            turns[square(x)].append((x, before[0], after[0], only))
            used += 1

    return roads, on, near, place, points, inside, turns, used, len(bans)


def pack(roads, on, near, place, points, inside, turns, used, rules, out):
    packed, index = [], []
    for sq in sorted(points):
        c = [bytearray() for _ in range(10)]
        texts = {"": 0}
        for r in inside[sq]:
            texts.setdefault(r[4], len(texts))
        varint(c[0], len(texts) - 1)
        for t in list(texts)[1:]:
            b = t.encode()
            varint(c[0], len(b))
            c[0] += b
        mine = points[sq]
        at = {x: n for n, x in enumerate(mine)}
        varint(c[1], len(mine))
        last, y, x0 = 0, sq[0] * SQUARE, sq[1] * SQUARE
        for x in mine:
            varint(c[1], x - last)
            last = x
            varint(c[2], zigzag(place[x][0] - y))
            varint(c[3], zigzag(place[x][1] - x0))
            y, x0 = place[x]
        lit = [at[x] for x in mine if x in near]
        varint(c[4], len(lit))
        for n, i in enumerate(lit):
            varint(c[4], i - (lit[n - 1] if n else 0))
        rs = sorted(inside[sq], key=lambda r: (r[0], r[1], r[2]))
        varint(c[5], len(rs))
        last = 0
        for s, e, k, more, text, shape in rs:
            bends = [whole(p) for p in shape[1:-1]]
            varint(c[5], at[s] - last)
            last = at[s]
            varint(c[5], zigzag(e - s))
            varint(c[5], len(bends))
            c[6].append(k)
            c[7].append(more)
            varint(c[7], texts[text])
            py, px = place[s]
            for qy, qx in bends if e in at else bends + [place[e]]:
                varint(c[8], zigzag(qy - py))
                varint(c[8], zigzag(qx - px))
                py, px = qy, qx
        ts = sorted(turns[sq])
        varint(c[9], len(ts))
        for x, b, a, only in ts:
            varint(c[9], at[x])
            varint(c[9], zigzag(b - x))
            varint(c[9], zigzag(a - x))
            c[9].append(only)
        body = b"".join(struct.pack("<I", len(x)) + bytes(x) for x in c)
        z = zlib.compressobj(9, zlib.DEFLATED, -15)
        b = z.compress(body) + z.flush()
        index.append((sq, len(b), len(body)))
        packed.append(b)
    head = bytearray(b"NTG1" + struct.pack("<I", len(index)))
    offset = 8 + 16 * len(index)
    for (row, col), n, full in index:
        head += struct.pack("<hhIII", row, col, offset, n, full)
        offset += n
    name = f"{out}/guide.ntr"
    with open(name, "wb") as f:
        f.write(head)
        f.writelines(packed)
    kept = [r for r in roads if on[r[0]]]
    big = [r for r in kept if r[2] & 15 <= 4]
    print(f"### Directions\n\nsquares {len(index):,}, points {sum(on):,}, roads {len(kept):,}, bends {sum(len(r[5]) - 2 for r in kept):,}, "
          f"open {sum(i[2] for i in index) / 1e6:.1f} MB, biggest square {max(i[2] for i in index) / 1e3:.0f} KB, **in the app {os.path.getsize(name) / 1e6:.1f} MB**\n")
    print(f"named: big roads {sum(bool(r[4]) for r in big) / len(big):.0%}, streets {sum(bool(r[4]) for r in kept) / len(kept):.0%}. In Tamil: {sum(bool(r[4].split(chr(9))[1]) for r in kept if r[4]):,} pieces")
    print(f"above {sum((r[3] & 7) > 3 for r in kept):,}, below {sum((r[3] & 7) < 3 for r in kept):,}, slip roads {sum(r[2] >> 7 for r in kept):,}, roundabout pieces {sum(r[3] >> 3 & 1 for r in kept):,}, "
          f"points with a signal {sum(on[x] for x in near):,}, lanes known {sum(bool(r[3] >> 5) for r in big):,} of {len(big):,} big ones, forbidden turns {used:,} of {rules:,}")


if __name__ == "__main__":
    pack(*gather(sys.argv[1]), sys.argv[2])
