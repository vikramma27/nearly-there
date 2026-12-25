package app.nearlythere.engine

import java.io.InputStream
import java.util.zip.GZIPInputStream
import kotlin.math.cos

/** How long a trip takes. [rough] is true when no road was found and the time comes from distance alone. [here] is true for someone who has arrived. */
data class Eta(val seconds: Int, val rough: Boolean = false, val here: Boolean = false) {
    val minutes: Int get() = maxOf(1, (seconds + 30) / 60)
    companion object { val HERE = Eta(0, here = true) }
}

/**
 * The roads of Tamil Nadu on the phone. No server is asked, so nobody learns where a trip starts and nothing can run out.
 * Speeds are typical ones for each kind of road, with a short wait at every junction, which makes dense streets slower. On the way, [Pace] adds the real traffic.
 * The file is renewed every two hours by data/roads.py in the repository nearly-there-app.
 */
class Roads private constructor(
    private val lat: IntArray, private val lon: IntArray,
    /** For point p its roads are first[p] until first[p + 1]. Each road is stored at both ends. */
    private val first: IntArray, private val to: IntArray,
    /** Length in metres above 8 bits: class 0-3, no going back 4, not for motors 5, not on foot 6, seen from its far end 7. */
    private val road: IntArray,
) {
    val points get() = lat.size
    private val cells = Cells(lat, lon)

    /** Times from one place to everywhere ([away] true), or from everywhere to one place. The second kind serves a whole trip with one calculation. */
    inner class Reach internal constructor(private val seconds: FloatArray, val centre: Spot, val mode: Mode, private val away: Boolean) {
        /** The way itself in the direction of travel, for drawing. Empty when no road was found. */
        fun way(s: Spot): List<Spot> {
            var p = nearest(s, mode)
            if (p < 0 || seconds[p] == Float.MAX_VALUE) return emptyList()
            val out = arrayListOf(s)
            while (true) {
                out += spot(p)
                // The point before this one is the neighbour whose time plus the road between them gives exactly this time.
                var before = -1; var off = 0.05f
                for (i in first[p] until first[p + 1]) {
                    val r = road[i]; val q = to[i]
                    if (!usable(r, mode) || seconds[q] >= seconds[p]) continue
                    if (mode != Mode.WALK && r and NO_BACK != 0 && (r and FAR_END != 0) != away) continue
                    val d = kotlin.math.abs(seconds[q] + cost(r, mode) - seconds[p])
                    if (d < off) { off = d; before = q }
                }
                if (before < 0) break
                p = before
            }
            out += centre
            return if (away) out.asReversed() else out
        }

        fun eta(s: Spot): Eta {
            val straight = metres(centre, s)
            if (straight < 60) return Eta((straight / WALK).toInt())
            val walk = straight * 1.3 / WALK
            val p = nearest(s, mode)
            if (p < 0 || seconds[p] == Float.MAX_VALUE) return guess(centre, s, mode)
            var t = seconds[p] + access(s, p, mode)
            if (mode == Mode.TRANSIT) t = transit(t, straight)
            // Next door, going round the block by road is slower than walking over.
            return Eta((if (straight < 400) minOf(t, walk) else t).toInt())
        }
    }

    fun from(s: Spot, mode: Mode, atMost: Int = 6 * 3600) = Reach(search(s, mode, atMost, true), s, mode, true)
    fun to(s: Spot, mode: Mode, atMost: Int = 6 * 3600) = Reach(search(s, mode, atMost, false), s, mode, false)

    private fun spot(p: Int) = Spot(lat[p] / 1e5, lon[p] / 1e5)

    /** The bigger roads between two corners as long strokes, for drawing. The wider the area, the fewer kinds of road. */
    fun city(a: Spot, b: Spot): City {
        val origin = Spot((a.lat + b.lat) / 2, (a.lon + b.lon) / 2)
        val c = City(origin, emptyList())
        val halfW = kotlin.math.abs(c.x(a)); val halfH = kotlin.math.abs(c.y(a)); val wide = 2 * maxOf(halfW, halfH)
        val kinds = when { wide > 200_000 -> 1; wide > 90_000 -> 2; wide > 40_000 -> 3; wide > 7_000 -> 4; else -> 6 }
        val step = wide / 1200
        val south = minOf(a.lat, b.lat) * 1e5; val north = maxOf(a.lat, b.lat) * 1e5; val west = minOf(a.lon, b.lon) * 1e5; val east = maxOf(a.lon, b.lon) * 1e5
        fun inside(p: Int) = lat[p] >= south && lat[p] <= north && lon[p] >= west && lon[p] <= east
        val drawn = java.util.BitSet(road.size); val out = List(kinds + 1) { ArrayList<FloatArray>() }
        fun next(p: Int, kind: Int): Int = (first[p] until first[p + 1]).firstOrNull { !drawn[it] && road[it] and 15 == kind && road[it] and NO_MOTOR == 0 && inside(to[it]) } ?: -1
        var line = FloatArray(256)
        for (p in lat.indices) if (inside(p)) for (kind in 0..kinds) while (true) {
            var i = next(p, kind)
            if (i < 0) break
            var at = p; var n = 0
            fun put(q: Int, last: Boolean) {
                val x = c.x(lon[q] / 1e5); val y = c.y(lat[q] / 1e5)
                if (!last && n > 0 && kotlin.math.hypot(x - line[n - 2], y - line[n - 1]) < step) return
                if (n + 2 > line.size) line = line.copyOf(n * 2)
                line[n++] = x; line[n++] = y
            }
            put(p, false)
            while (i >= 0) {
                val q = to[i]; drawn.set(i)
                // Every road is stored at both ends, but must be drawn once.
                for (j in first[q] until first[q + 1]) if (to[j] == at && road[j] == road[i] xor FAR_END && !drawn[j]) { drawn.set(j); break }
                at = q; i = next(at, kind); put(at, i < 0)
            }
            out[kind] += line.copyOf(n)
        }
        return City(origin, out)
    }

    private fun access(s: Spot, p: Int, mode: Mode) = metres(s, Spot(lat[p] / 1e5, lon[p] / 1e5)) * 1.2 / if (mode == Mode.WALK) WALK else 3.6

    private fun nearest(s: Spot, mode: Mode): Int = cells.nearest(s) { p -> (first[p] until first[p + 1]).any { usable(road[it], mode) } }

    private fun search(s: Spot, mode: Mode, atMost: Int, away: Boolean): FloatArray {
        val best = FloatArray(points) { Float.MAX_VALUE }
        val start = nearest(s, mode)
        if (start < 0) return best
        val heap = Heap()
        best[start] = access(s, start, mode).toFloat()
        heap.add(best[start], start)
        while (heap.size > 0) {
            val t = heap.time()
            val p = heap.take()
            if (t > best[p]) continue
            if (t > atMost) break
            for (i in first[p] until first[p + 1]) {
                val r = road[i]
                if (!usable(r, mode)) continue
                if (mode != Mode.WALK && r and NO_BACK != 0 && (r and FAR_END != 0) == away) continue
                val n = t + cost(r, mode)
                if (n < best[to[i]]) { best[to[i]] = n; heap.add(n, to[i]) }
            }
        }
        // Points that were touched but never settled lie beyond the limit and may still have a shorter way.
        for (p in best.indices) if (best[p] > atMost) best[p] = Float.MAX_VALUE
        return best
    }

    /** Points sorted into squares of about 1.1 km, to find the nearest one without looking at all of them. */
    private class Cells(private val lat: IntArray, private val lon: IntArray) {
        private val y0 = (lat.minOrNull() ?: 0) / SIZE; private val x0 = (lon.minOrNull() ?: 0) / SIZE
        private val h = (lat.maxOrNull() ?: 0) / SIZE - y0 + 1; private val w = (lon.maxOrNull() ?: 0) / SIZE - x0 + 1
        private val start = IntArray(h * w + 1); private val sorted = IntArray(lat.size)
        private fun cell(p: Int) = (lat[p] / SIZE - y0) * w + lon[p] / SIZE - x0

        init {
            for (p in lat.indices) start[cell(p) + 1]++
            for (c in 1 until start.size) start[c] += start[c - 1]
            val next = start.copyOf()
            for (p in lat.indices) sorted[next[cell(p)]++] = p
        }

        fun nearest(s: Spot, ok: (Int) -> Boolean): Int {
            val y = (s.lat * 1e5).toInt(); val x = (s.lon * 1e5).toInt(); val squeeze = cos(Math.toRadians(s.lat))
            var best = -1; var found = Double.MAX_VALUE
            for (ring in 0..RINGS) {
                // A point in this ring is at least ring-1 squares away; once we hold something closer, stop.
                if (best >= 0 && found <= ((ring - 1).coerceAtLeast(0) * SIZE * squeeze).let { it * it }) break
                for (cy in y / SIZE - ring..y / SIZE + ring) for (cx in x / SIZE - ring..x / SIZE + ring) {
                    if (maxOf(kotlin.math.abs(cy - y / SIZE), kotlin.math.abs(cx - x / SIZE)) != ring) continue
                    val r = cy - y0; val c = cx - x0
                    if (r !in 0 until h || c !in 0 until w) continue
                    for (i in start[r * w + c] until start[r * w + c + 1]) {
                        val p = sorted[i]; val dy = (lat[p] - y).toDouble(); val dx = (lon[p] - x) * squeeze
                        val d = dy * dy + dx * dx
                        if (d < found && ok(p)) { found = d; best = p }
                    }
                }
            }
            return best
        }
        private companion object { const val SIZE = 1000; const val RINGS = 5 }
    }

    companion object {
        private const val NO_BACK = 16; private const val NO_MOTOR = 32; private const val NO_FOOT = 64; private const val FAR_END = 128
        const val WALK = 1.3 // metres a second

        // km/h on a free stretch, by class: motorway, trunk, primary, secondary, tertiary, unclassified, residential, living street, then unused ones.
        // The wait at every junction does the rest: in a city there is one every 100 m, on a highway far fewer, so the same road is slow in town and fast outside.
        private val CAR = floatArrayOf(92f, 80f, 58f, 46f, 38f, 30f, 20f, 10f, 10f, 10f, 5f)
        private val BIKE = floatArrayOf(0f, 62f, 52f, 44f, 38f, 31f, 21f, 12f, 12f, 12f, 5f)
        private const val CAR_JUNCTION = 5.0f; private const val BIKE_JUNCTION = 3.2f

        private fun usable(r: Int, mode: Mode) = when (mode) {
            Mode.WALK -> r and NO_FOOT == 0
            Mode.TWO_WHEELER -> r and NO_MOTOR == 0 && r and 15 != 0 // expressways are closed to two-wheelers
            else -> r and NO_MOTOR == 0
        }

        private fun cost(r: Int, mode: Mode): Float = seconds(r and 15, (r ushr 8).toFloat(), mode)

        /** From one junction to the next on a road of this kind, with the usual wait at its end. */
        internal fun seconds(kind: Int, m: Float, mode: Mode): Float = when (mode) {
            Mode.WALK -> m / WALK.toFloat()
            Mode.TWO_WHEELER -> m * 3.6f / BIKE[kind].coerceAtLeast(5f) + BIKE_JUNCTION
            else -> m * 3.6f / CAR[kind] + CAR_JUNCTION
        }

        /** Buses stop often and have to be waited for. Short hops are walked. */
        private fun transit(car: Double, straight: Double) = minOf(car * 1.6 + 12 * 60, straight * 1.3 / WALK)

        /** Without a road: distance with a usual detour, at a cautious speed. Always marked as rough. */
        fun guess(a: Spot, b: Spot, mode: Mode): Eta {
            val d = metres(a, b); val road = d * 1.4
            val t = when (mode) {
                Mode.WALK -> road / WALK
                Mode.TRANSIT -> transit(road / 7.0, d)
                Mode.CAR -> road / 7.0
                Mode.TWO_WHEELER -> road / 7.5
            }
            return Eta(t.toInt(), true)
        }

        class Broken(why: String) : Exception(why)

        fun read(zipped: InputStream): Roads = GZIPInputStream(zipped, 1 shl 16).use { parse(it.readBytes()) }

        fun parse(b: ByteArray): Roads {
            var at = 12
            fun varint(): Int {
                var n = 0; var s = 0
                while (true) {
                    if (at >= b.size || s > 28) throw Broken("cut off")
                    val x = b[at++].toInt(); n = n or ((x and 127) shl s); s += 7
                    if (x >= 0) return n
                }
            }
            fun zigzag() = varint().let { (it ushr 1) xor -(it and 1) }
            fun u32(i: Int) = (0..3).sumOf { (b[i + it].toInt() and 255) shl (8 * it) }
            if (b.size < 12 || String(b, 0, 4, Charsets.US_ASCII) != "NTR1") throw Broken("not a road file")
            val n = u32(4); val m = u32(8)
            if (n <= 0 || m < 0 || n > b.size || m > b.size) throw Broken("impossible size")
            val lat = IntArray(n); val lon = IntArray(n)
            var y = 0; var x = 0
            for (p in 0 until n) { y += zigzag(); x += zigzag(); lat[p] = y; lon[p] = x }
            val s = IntArray(m); val e = IntArray(m); val r = IntArray(m)
            var last = 0
            for (i in 0 until m) {
                last += varint(); s[i] = last; e[i] = last + zigzag()
                if (s[i] !in 0 until n || e[i] !in 0 until n) throw Broken("road to nowhere")
                val length = varint()
                if (at >= b.size) throw Broken("cut off")
                r[i] = (length.coerceAtMost(0x7FFFFF) shl 8) or (b[at++].toInt() and 127)
                if (r[i] and 15 >= CAR.size) throw Broken("unknown kind of road")
            }
            if (at != b.size) throw Broken("something left over")
            val first = IntArray(n + 1)
            for (i in 0 until m) { first[s[i] + 1]++; first[e[i] + 1]++ }
            for (p in 1..n) first[p] += first[p - 1]
            val next = first.copyOf(); val to = IntArray(2 * m); val road = IntArray(2 * m)
            for (i in 0 until m) {
                to[next[s[i]]] = e[i]; road[next[s[i]]++] = r[i]
                to[next[e[i]]] = s[i]; road[next[e[i]]++] = r[i] or FAR_END
            }
            return Roads(lat, lon, first, to, road)
        }
    }
}

/** Hands out the point with the smallest time first. */
internal class Heap {
    private var t = FloatArray(1024); private var p = IntArray(1024)
    var size = 0; private set
    fun time() = t[0]
    fun add(time: Float, point: Int) {
        if (size == t.size) { t = t.copyOf(size * 2); p = p.copyOf(size * 2) }
        var i = size++
        while (i > 0) { val u = (i - 1) / 2; if (t[u] <= time) break; t[i] = t[u]; p[i] = p[u]; i = u }
        t[i] = time; p[i] = point
    }
    fun take(): Int {
        val out = p[0]; size--
        val lt = t[size]; val lp = p[size]
        var i = 0
        while (true) {
            var c = 2 * i + 1
            if (c >= size) break
            if (c + 1 < size && t[c + 1] < t[c]) c++
            if (t[c] >= lt) break
            t[i] = t[c]; p[i] = p[c]; i = c
        }
        t[i] = lt; p[i] = lp
        return out
    }
}
