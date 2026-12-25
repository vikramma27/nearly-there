"""Builds the night city of the landing page from real data: roads with their heights, two routes, a flyover, buildings, coast and rivers of Chennai.

usage: python tools/site/world.py site/assets

Roads and places come from the app's own files. Buildings and water come from the free vector tiles of OpenFreeMap. All of it is OpenStreetMap data.
A building is drawn as a box of the same size, place and direction. Where the map knows no height, the tiles say 5 metres.
"""
import concurrent.futures as cf
import gzip
import heapq
import json
import math
import pathlib
import struct
import sys
import tempfile
import urllib.request
import zlib

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = pathlib.Path(__file__).resolve().parent.parent.parent
OUT = pathlib.Path(sys.argv[1])
ASSETS = ROOT / "app/src/main/assets"
LAT, LON = 13.0, 80.2                       # the middle of the world of this page
DEG = 111195.0
WIDE = DEG * math.cos(math.radians(LAT))
UNIT = 0.6                                  # metres per step of a stored number
HALF = 20000                                # the picture of the ground reaches so far to each side
SPEED = {"car": [92, 80, 58, 46, 38, 30, 20, 10, 10, 10, 5], "bike": [0, 62, 52, 44, 38, 31, 21, 12, 12, 12, 5]}
CENTRAL, TAMBARAM = (13.0827, 80.2757), (12.9249, 80.1275)
RIDE = ((12.9820, 80.1640), (13.0690, 80.2050), 5000, 6560)  # over the Kathipara junction
STEP, SLOPE = 6.5, .07                      # height of a level, and how steep a ramp is, as in the app

xy = lambda p: ((p[1] - LON) * WIDE, (p[0] - LAT) * DEG)


# ---- The road file of the app
B = (ASSETS / "guide.ntr").read_bytes()
SQ = {}
for i in range(struct.unpack_from("<I", B, 4)[0]):
    r, c, o, n, _ = struct.unpack_from("<hhIII", B, 8 + 16 * i)
    SQ[r, c] = (o, n)


def square(r, c):
    o, n = SQ[r, c]
    d, cols, p = zlib.decompress(B[o:o + n], -15), [], 0
    for _ in range(10):
        l = struct.unpack_from("<I", d, p)[0]
        cols.append(p + 4)
        p += 4 + l

    def u8(k):
        v = d[cols[k]]
        cols[k] += 1
        return v

    def vi(k):
        n = s = 0
        while True:
            v = u8(k)
            n |= (v & 127) << s
            s += 7
            if v < 128:
                return n

    def zz(k):
        n = vi(k)
        return (n >> 1) ^ -(n & 1)

    for _ in range(vi(0)):
        l = vi(0)
        cols[0] += l
    ids, pt, last, y, x = [], {}, 0, r * 10000, c * 10000
    for _ in range(vi(1)):
        last += vi(1)
        y += zz(2)
        x += zz(3)
        ids.append(last)
        pt[last] = (y / 1e5, x / 1e5)
    roads, s = [], 0
    for _ in range(vi(5)):
        s += vi(5)
        a = ids[s]
        b, bends, q = a + zz(5), vi(5), pt[a]
        qy, qx, line = round(q[0] * 1e5), round(q[1] * 1e5), [q]
        for i in range(bends + 1):
            if i == bends and b in pt:
                line.append(pt[b])
                continue
            qy += zz(8)
            qx += zz(8)
            line.append((qy / 1e5, qx / 1e5))
        k, m = u8(6), u8(7)
        vi(7)
        roads.append((a, b, k, (m & 7) - 3, line))
    return pt, roads


PT, R = {}, []
for r in range(128, 132):
    for c in range(800, 804):
        if (r, c) in SQ:
            p, q = square(r, c)
            PT.update(p)
            R += q
for a, b, _, _, line in R:
    PT.setdefault(a, line[0])
    PT.setdefault(b, line[-1])
AT = {i: xy(p) for i, p in PT.items()}
LINE = [[xy(p) for p in r[4]] for r in R]
LONG = [sum(math.dist(u, v) for u, v in zip(l, l[1:])) for l in LINE]
LEAVES = {}
for i, r in enumerate(R):
    LEAVES.setdefault(r[0], []).append(2 * i)
    LEAVES.setdefault(r[1], []).append(2 * i + 1)
end = lambda h: R[h >> 1][1 if h & 1 == 0 else 0]
begin = lambda h: R[h >> 1][0 if h & 1 == 0 else 1]
may = lambda h: not R[h >> 1][2] & 32 and (h & 1 == 0 or not R[h >> 1][2] & 16)

# How high every joint lies: a ramp climbs from the nearest ground.
Z = {p: 0. if any(R[h >> 1][3] == 0 for h in hs) else 1e9 for p, hs in LEAVES.items()}
todo = [p for p in Z if Z[p] == 0]
while todo:
    p = todo.pop()
    for h in LEAVES[p]:
        if R[h >> 1][3]:
            q, t = end(h), Z[p] + SLOPE * LONG[h >> 1]
            if t < Z[q] - .01:
                Z[q] = t
                todo.append(q)


def pieces(h, fine=14.):
    """The road as points with a height, bridges in short pieces."""
    line, lv, L = LINE[h >> 1], R[h >> 1][3], LONG[h >> 1]
    line = line if h & 1 == 0 else line[::-1]
    out, d, s, e = [], 0., Z[begin(h)], Z[end(h)]
    for i, (u, v) in enumerate(zip(line, line[1:])):
        g = math.dist(u, v)
        k = max(1, round(g / fine)) if lv > 0 else 1
        for j in range(0 if i == 0 else 1, k + 1):
            f = j / k
            x = d + g * f
            out.append((u[0] + (v[0] - u[0]) * f, u[1] + (v[1] - u[1]) * f, min(lv * STEP, s + SLOPE * x, e + SLOPE * (L - x)) if lv > 0 else 0.))
        d += g
    return out


def near(p, most=8):
    q = xy(p)
    return min((i for i in LEAVES if any(R[h >> 1][2] & 15 <= most for h in LEAVES[i])), key=lambda i: math.dist(AT[i], q))


def way(a, b, speed, wait):
    best, came, heap = {a: 0.}, {}, [(0., a)]
    while heap:
        t, p = heapq.heappop(heap)
        if p == b:
            break
        if t > best[p]:
            continue
        for h in LEAVES[p]:
            k = speed[R[h >> 1][2] & 15]
            if not k or not may(h):
                continue
            u, q = t + LONG[h >> 1] * 3.6 / k + wait, end(h)
            if u < best.get(q, 1e9):
                best[q], came[q] = u, h
                heapq.heappush(heap, (u, q))
    out, p = [], b
    while p != a:
        out.append(came[p])
        p = begin(came[p])
    return out[::-1], best[b]


def join(hs, fine=14.):
    out = []
    for h in hs:
        out += pieces(h, fine)[1 if out else 0:]
    return out


def thin(pts, tol):
    """Drops points that lie on a straight line."""
    keep, todo = {0, len(pts) - 1}, [(0, len(pts) - 1)]
    P3 = [(x, y, z * 3) for x, y, z in pts]
    while todo:
        a, b = todo.pop()
        if b - a < 2:
            continue
        A, C = np.array(P3[a]), np.array(P3[b])
        M = np.array(P3[a + 1:b])
        d = C - A
        l = float(d @ d) or 1.
        t = np.clip((M - A) @ d / l, 0, 1)
        far = np.linalg.norm(M - A - t[:, None] * d, axis=1)
        i = int(far.argmax())
        if far[i] > tol:
            keep.add(a + 1 + i)
            todo += [(a, a + 1 + i), (a + 1 + i, b)]
    return [pts[i] for i in sorted(keep)]


place = next(v for v in json.load(open(ASSETS / "venues.json", encoding="utf-8")) if v["n"] == "Palladium" and v.get("t") and 12.9 < v["lat"] < 13.1)
P = xy((place["lat"], place["lon"]))
goal = near((place["lat"], place["lon"]), 5)
wa, ta = way(near(CENTRAL, 4), goal, SPEED["bike"], 1.5)
wb, tb = way(near(TAMBARAM, 4), goal, SPEED["car"], 2)
a, b = join(wa), join(wb)
print(f"{len(R)} roads; Meena {sum(LONG[h >> 1] for h in wa) / 1000:.1f} km {ta / 60:.0f} min, Kavin {sum(LONG[h >> 1] for h in wb) / 1000:.1f} km {tb / 60:.0f} min; highest {max(q[2] for q in a):.0f} and {max(q[2] for q in b):.0f} m")

# The ride over the flyover, and the road beside it that is easily taken by mistake.
wr, _ = way(near(RIDE[0], 5), near(RIDE[1], 5), SPEED["car"], 5)
ride, m, start, fork, wrong = [], 0., None, None, []
brg = lambda u, v: math.degrees(math.atan2(v[0] - u[0], v[1] - u[1]))


def heading(h, last):
    l = LINE[h >> 1] if h & 1 == 0 else LINE[h >> 1][::-1]
    return brg(l[-2], l[-1]) if last else brg(l[0], l[1])


for i, h in enumerate(wr):
    L = LONG[h >> 1]
    if m + L > RIDE[2] and m < RIDE[3]:
        ride += pieces(h, 10)[1 if ride else 0:]
    m += L
    if m >= RIDE[2] + 100 and i + 1 < len(wr) and not wrong and any(R[x >> 1][3] > 0 for x in wr[i + 1:i + 4]):
        other = [o for o in LEAVES[end(h)] if o not in (wr[i + 1], h ^ 1) and may(o) and R[o >> 1][3] == 0 and abs((heading(o, False) - heading(h, True) + 540) % 360 - 180) < 45]
        if other:
            o = min(other, key=lambda o: abs((heading(o, False) - heading(h, True) + 540) % 360 - 180))
            fork, d = m, 0.
            while d < 420:
                wrong += pieces(o)[1 if wrong else 0:]
                d += LONG[o >> 1]
                nxt = [q for q in LEAVES[end(o)] if q != o ^ 1 and may(q)]
                if not nxt:
                    break
                o = min(nxt, key=lambda q: abs((heading(q, False) - heading(o, True) + 540) % 360 - 180))
fork -= RIDE[2]
cut, out = 0., []
for u, v in zip(ride, ride[1:]):
    out.append(u)
    cut += math.dist(u[:2], v[:2])
print(f"ride {cut:.0f} m, the fork after {fork:.0f} m, highest {max(q[2] for q in ride):.0f} m")

# ---- Which part of the city is seen from close by
CELL = 60


def disc(pts, far):
    s, k = set(), int(far // CELL) + 1
    seen = {(int(x // CELL), int(y // CELL)) for x, y, *_ in pts}
    ring = [(i, j) for i in range(-k, k + 1) for j in range(-k, k + 1) if math.hypot(i, j) * CELL <= far]
    for c in seen:
        s |= {(c[0] + i, c[1] + j) for i, j in ring}
    return s


def dense(pts):
    o = []
    for u, v in zip(pts, pts[1:]):
        k = max(1, int(math.dist(u[:2], v[:2]) / 40))
        o += [(u[0] + (v[0] - u[0]) * i / k, u[1] + (v[1] - u[1]) * i / k) for i in range(k)]
    return o


close = disc(dense(a) + dense(b), 420) | disc([P], 1700) | disc([a[0], b[0]], 1500) | disc(dense(ride), 900)
inside = lambda x, y: (int(x // CELL), int(y // CELL)) in close
cls = lambda r: r[2] & 15


def strokes(pick, tol):
    """Joins pieces of road into long strokes, straight on where roads meet, so that lights can run along them."""
    nb = {}
    left = set()
    for i, r in enumerate(R):
        if pick(i, r):
            left.add(i)
            nb.setdefault(r[0], []).append(2 * i)
            nb.setdefault(r[1], []).append(2 * i + 1)
    out = []
    while left:
        i = left.pop()
        chain = [2 * i]
        for back in (False, True):
            while True:
                h = chain[-1] if not back else chain[0] ^ 1
                f = heading(h, True)
                nxt = [q for q in nb[end(h)] if q >> 1 in left and abs((heading(q, False) - f + 540) % 360 - 180) < 50 and cls(R[q >> 1]) == cls(R[h >> 1])]
                if not nxt:
                    break
                q = min(nxt, key=lambda q: abs((heading(q, False) - f + 540) % 360 - 180))
                left.discard(q >> 1)
                chain.append(q) if not back else chain.insert(0, q ^ 1)
        pts = join(chain)
        one = all(R[h >> 1][2] & 16 for h in chain)
        out.append((cls(R[i]), one, thin(pts, tol)))
    return out


edge = lambda l: all(abs(x) < 19500 and abs(y) < 19500 for x, y in l)  # what fits into two bytes
main = strokes(lambda i, r: cls(r) <= 4 and not r[2] & 64 and edge(LINE[i]) and not inside(*LINE[i][0]), 9.) + strokes(lambda i, r: cls(r) <= 4 and edge(LINE[i]) and inside(*LINE[i][0]), 2.)
main = [s for s in main if len(s[2]) > 1 and (inside(*s[2][0][:2]) or math.dist(s[2][0][:2], s[2][-1][:2]) > 60)]
small = strokes(lambda i, r: 5 <= cls(r) <= 8 and inside(*LINE[i][0]), 3.)
small = [s for s in small if len(s[2]) > 1 and sum(math.dist(u[:2], v[:2]) for u, v in zip(s[2], s[2][1:])) > 25]
print("strokes and points: main", len(main), sum(len(s[2]) for s in main), "small", len(small), sum(len(s[2]) for s in small))


# ---- Vector tiles
def var(b, i):
    r = s = 0
    while True:
        c = b[i]
        i += 1
        r |= (c & 127) << s
        s += 7
        if c < 128:
            return r, i


def fields(b):
    i = 0
    while i < len(b):
        k, i = var(b, i)
        w = k & 7
        if w == 0:
            v, i = var(b, i)
        else:
            n = 4 if w == 5 else 8
            if w == 2:
                n, i = var(b, i)
            v = b[i:i + n]
            i += n
        yield k >> 3, v


def packed(b):
    i, o = 0, []
    while i < len(b):
        v, i = var(b, i)
        o.append(v)
    return o


def number(b):
    for k, v in fields(b):
        return struct.unpack("<f", v)[0] if k == 2 else struct.unpack("<d", v)[0] if k == 3 else (v >> 1) ^ -(v & 1) if k == 6 else v if k in (4, 5, 7) else 0


TILES = pathlib.Path(tempfile.gettempdir(), "nearlythere-tiles")
TILES.mkdir(exist_ok=True)
SOURCE = json.load(urllib.request.urlopen(urllib.request.Request("https://tiles.openfreemap.org/planet", headers={"User-Agent": "NearlyThere"}), timeout=30))["tiles"][0]
VERSION = SOURCE.split("/planet/")[1].split("/")[0]


def tile(x, y):
    f = TILES / f"{VERSION}-{x}-{y}.pbf"
    if not f.exists():
        f.write_bytes(urllib.request.urlopen(urllib.request.Request(SOURCE.format(z=14, x=x, y=y), headers={"User-Agent": "NearlyThere", "Accept-Encoding": "gzip"}), timeout=30).read())
    b = f.read_bytes()
    b = gzip.decompress(b) if b[:2] == b"\x1f\x8b" else b
    out, n = {"building": [], "water": []}, 2 ** 14
    west, north = xy((math.degrees(math.atan(math.sinh(math.pi * (1 - 2 * y / n)))), x / n * 360 - 180))
    south = xy((math.degrees(math.atan(math.sinh(math.pi * (1 - 2 * (y + 1) / n)))), 0))[1]
    east = ((x + 1) / n * 360 - 180 - LON) * WIDE
    for k, l in fields(b):
        name, feats, keys, vals, ext = None, [], [], [], 4096
        for q, v in fields(l) if k == 3 else ():
            if q == 1:
                name = v.decode()
            elif q == 2:
                feats.append(v)
            elif q == 3:
                keys.append(v.decode())
            elif q == 4:
                vals.append(v)
            elif q == 5:
                ext = v
        if name not in out:
            continue
        for ft in feats:
            high, g = 0, []
            for q, v in fields(ft):
                if q == 2:
                    t = packed(v)
                    high = next((number(vals[t[i + 1]]) for i in range(0, len(t), 2) if keys[t[i]] == "render_height"), 0) if name == "building" else 0
                elif q == 4:
                    g = packed(v)
            px = py = i = 0
            ring = []
            while i < len(g):
                c, n_ = g[i] & 7, g[i] >> 3
                i += 1
                if c == 7:
                    s = sum(u[0] * v[1] - v[0] * u[1] for u, v in zip(ring, ring[1:] + ring[:1]))
                    pts = [(west + u / ext * (east - west), north + v / ext * (south - north)) for u, v in ring]
                    mid = (sum(p[0] for p in ring) / len(ring), sum(p[1] for p in ring) / len(ring))
                    if name == "water" or s > 0 and 0 <= mid[0] < ext and 0 <= mid[1] < ext:
                        out[name].append((high, s > 0, pts))
                    continue
                if c == 1:
                    ring = []
                for _ in range(n_):
                    px += (g[i] >> 1) ^ -(g[i] & 1)
                    py += (g[i + 1] >> 1) ^ -(g[i + 1] & 1)
                    i += 2
                    ring.append((px, py))
    return out


n = 2 ** 14
X = lambda lon: int((lon + 180) / 360 * n)
Y = lambda lat: int((1 - math.asinh(math.tan(math.radians(lat))) / math.pi) / 2 * n)
dx, dy = HALF / WIDE, HALF / DEG
want = [(x, y) for x in range(X(LON - dx), X(LON + dx) + 1) for y in range(Y(LAT + dy), Y(LAT - dy) + 1)]
with cf.ThreadPoolExecutor(8) as pool:
    tiles = list(pool.map(lambda t: tile(*t), want))
print(len(tiles), "tiles of", VERSION, sum(len(t["building"]) for t in tiles), "buildings")

# ---- The ground: how far every point is from the water, and how many houses stand there
PX = 2048
pic = lambda p: ((p[0] + HALF) / (2 * HALF) * PX, (HALF - p[1]) / (2 * HALF) * PX)
wet = Image.new("L", (PX, PX), 0)
d = ImageDraw.Draw(wet)
for t in tiles:
    for _, outer, pts in t["water"]:
        d.polygon([pic(p) for p in pts], fill=255 if outer else 0)
wet = np.array(wet) > 127


def far(mask):
    """Distance in pixels to the nearest true one, by jumping."""
    h, w = mask.shape
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    sy, sx = np.where(mask, yy, -1e5).astype(np.float32), np.where(mask, xx, -1e5).astype(np.float32)
    best = (yy - sy) ** 2 + (xx - sx) ** 2
    k = 256
    while k:
        for i, j in ((0, k), (0, -k), (k, 0), (-k, 0), (k, k), (k, -k), (-k, k), (-k, -k)):
            ty, tx = np.full_like(sy, -1e5), np.full_like(sx, -1e5)
            a_, b_ = slice(max(0, i), h + min(0, i)), slice(max(0, j), w + min(0, j))
            c_, d_ = slice(max(0, -i), h + min(0, -i)), slice(max(0, -j), w + min(0, -j))
            ty[a_, b_], tx[a_, b_] = sy[c_, d_], sx[c_, d_]
            q = (yy - ty) ** 2 + (xx - tx) ** 2
            m_ = q < best
            sy, sx, best = np.where(m_, ty, sy), np.where(m_, tx, sx), np.where(m_, q, best)
        k //= 2
    return np.sqrt(best)


sd = (far(~wet) - far(wet)) * (2 * HALF / PX)           # metres, above zero in the water
sd = np.array(Image.fromarray(sd.astype(np.float32), "F").filter(ImageFilter.GaussianBlur(.8))) if False else (sd + np.roll(sd, 1, 0) + np.roll(sd, -1, 0) + np.roll(sd, 1, 1) + np.roll(sd, -1, 1)) / 5
Image.fromarray(np.uint8(np.clip(127.5 + 127.5 * sd / (np.abs(sd) + 160), 0, 255))).save(OUT / "water.webp", quality=72, method=6)
SMALL = 1024
houses = np.zeros((SMALL, SMALL), np.float32)
boxes = []


def box(pts):
    """The smallest box around a building, shrunk to the same area."""
    q = np.array(pts)
    area = abs(float(np.sum(q[:, 0] * np.roll(q[:, 1], -1) - np.roll(q[:, 0], -1) * q[:, 1]))) / 2
    e = np.roll(q, -1, 0) - q
    best = None
    for an in {round(math.atan2(v[1], v[0]) % (math.pi / 2), 3) for v in e if abs(v[0]) + abs(v[1]) > 2}:
        c, s = math.cos(an), math.sin(an)
        u, v = q[:, 0] * c + q[:, 1] * s, q[:, 1] * c - q[:, 0] * s
        w, h = u.max() - u.min(), v.max() - v.min()
        if best is None or w * h < best[0]:
            mu, mv = (u.max() + u.min()) / 2, (v.max() + v.min()) / 2
            best = (w * h, mu * c - mv * s, mu * s + mv * c, w / 2, h / 2, an)
    if best is None:
        return None
    f = math.sqrt(min(1., area / max(best[0], 1.)))
    return best[1], best[2], best[3] * f, best[4] * f, best[5], area


for t in tiles:
    for high, _, pts in t["building"]:
        x, y = sum(p[0] for p in pts) / len(pts), sum(p[1] for p in pts) / len(pts)
        i, j = int((x + HALF) / (2 * HALF) * SMALL), int((HALF - y) / (2 * HALF) * SMALL)
        if 0 <= i < SMALL and 0 <= j < SMALL:
            houses[j, i] += 1
        if inside(x, y):
            q = box(pts)
            if q and q[5] > 38:
                boxes.append((*q[:5], max(3, min(255, high))))
glow = Image.fromarray(np.uint8(np.clip(np.sqrt(houses / 12), 0, 1) * 255)).filter(ImageFilter.GaussianBlur(1.1))
glow.save(OUT / "glow.webp", quality=60, method=6)
print(len(boxes), "boxes,", (OUT / "water.webp").stat().st_size // 1024, "KB water,", (OUT / "glow.webp").stat().st_size // 1024, "KB glow")

# ---- One file: a line of JSON with the sizes, then plain numbers
BLOCK = 480
boxes.sort(key=lambda q: (q[1] // BLOCK, q[0] // BLOCK))
blocks = []
for i, q in enumerate(boxes):
    c = [int(q[0] // BLOCK), int(q[1] // BLOCK)]
    if not blocks or blocks[-1][:2] != c:
        blocks.append(c + [i])
data, head = b"", {"unit": UNIT, "half": HALF, "block": BLOCK, "place": [round(P[0], 1), round(P[1], 1)], "fork": round(fork), "blocks": blocks, "parts": {}}


def part(name, values, kind):
    global data
    v = np.array(values, kind)
    data += b"\0" * (-len(data) % 4)
    head["parts"][name] = [kind, len(data), len(v)]
    data += v.tobytes()


def lines(name, ss):
    """Points as steps from the one before, so that they pack well."""
    xs, ys, zs, info = [], [], [], []
    px = py = 0
    for c, one, pts in ss:
        info += [c | (16 if one else 0), len(pts)]
        for x, y, z in pts:
            x, y = round(x / UNIT), round(y / UNIT)
            xs.append(((x - px + 32768) & 65535) - 32768)
            ys.append(((y - py + 32768) & 65535) - 32768)
            zs.append(min(255, round(z * 8)))
            px, py = x, y
    part(name + "X", xs, "i2")
    part(name + "Y", ys, "i2")
    part(name + "Z", zs, "u1")
    part(name + "I", info, "u2")


lines("main", main)
lines("small", small)
lines("ways", [(0, True, thin(a, .5)), (0, True, thin(b, .5)), (0, True, ride), (0, True, wrong)])
part("bx", [round(q[0] / UNIT) for q in boxes], "i2")
part("by", [round(q[1] / UNIT) for q in boxes], "i2")
part("bw", [max(2, min(255, round(q[2] * 2))) for q in boxes], "u1")
part("bh", [max(2, min(255, round(q[3] * 2))) for q in boxes], "u1")
part("ba", [round(q[4] / (math.pi / 2) * 255) for q in boxes], "u1")
part("bz", [round(q[5]) for q in boxes], "u1")
h = json.dumps(head, separators=(",", ":")).encode()
h += b" " * (-(len(h) + 4) % 4)
raw = struct.pack("<I", len(h)) + h + data
(OUT / "world.bin").write_bytes(gzip.compress(raw, 9, mtime=0))
print("world", len(raw) // 1024, "KB, packed", (OUT / "world.bin").stat().st_size // 1024, "KB")
