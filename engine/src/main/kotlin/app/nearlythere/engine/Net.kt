package app.nearlythere.engine

import java.util.zip.CRC32
import java.util.zip.Inflater
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sign

/** Flat metres around one spot: x to the east, y to the north. */
class Plane(val origin: Spot) {
    private val wide = 111_195.0 * cos(Math.toRadians(origin.lat))
    fun x(s: Spot) = ((s.lon - origin.lon) * wide).toFloat()
    fun y(s: Spot) = ((s.lat - origin.lat) * 111_195.0).toFloat()
    fun spot(x: Float, y: Float) = Spot(origin.lat + y / 111_195.0, origin.lon + x / wide)
}

/** What a road is called. Everything may be empty: most streets have no name in the map. */
data class Name(val latin: String, val tamil: String, val number: String, val flyover: String) {
    val any get() = latin.isNotEmpty() || tamil.isNotEmpty() || number.isNotEmpty()
    companion object { val NONE = Name("", "", "", "") }
}

/** The file with all bends, names and levels. Only the squares around a trip are opened. [read] gives a piece of the file. Written by data/guide.py in nearly-there-app. */
class NetFile private constructor(private val squares: Map<Long, Square>, private val piece: (Square) -> ByteArray) {
    /** A piece of the map, a tenth of a degree wide. [sum] is its checksum, where one is known. */
    class Square(val row: Int, val column: Int, val offset: Int, val packed: Int, val open: Int, val sum: Int? = null)

    constructor(read: (offset: Int, length: Int) -> ByteArray) : this(squares(read(0, 8), "NTG1", 16) { read(8, it) }, { read(it.offset, it.packed) })

    /** The squares that directions around these spots need, with a margin of about two kilometres. */
    fun needed(spots: List<Spot>): List<Square> {
        val wanted = LinkedHashSet<Long>()
        for (s in spots) for (dy in -1..1) for (dx in -1..1) wanted += key(floor((s.lat + dy * MARGIN) * 10).toInt(), floor((s.lon + dx * MARGIN) * 10).toInt())
        return wanted.mapNotNull(squares::get)
    }

    /** A square as it lies in the file, still packed. */
    fun packed(row: Int, column: Int): ByteArray? = squares[key(row, column)]?.let(piece)

    /** The roads around these spots. */
    fun around(spots: List<Spot>, origin: Spot): Net {
        val b = Net.Builder(origin)
        for (q in needed(spots)) {
            val out = ByteArray(q.open); val z = Inflater(true); val packed = piece(q)
            if (q.sum != null && q.sum != sum(packed)) throw Roads.Companion.Broken("damaged on the way")
            try { z.setInput(packed); var n = 0; while (n < out.size) { val m = z.inflate(out, n, out.size - n); if (m <= 0) throw Roads.Companion.Broken("cut off"); n += m } } finally { z.end() }
            b.add(out, q.row, q.column)
        }
        return b.build()
    }

    companion object {
        private const val MARGIN = 0.02
        private fun key(row: Int, column: Int) = (row.toLong() shl 32) or (column.toLong() and 0xFFFFFFFFL)
        private fun u32(b: ByteArray, i: Int) = (0..3).sumOf { (b[i + it].toInt() and 255) shl (8 * it) }
        private fun i16(b: ByteArray, i: Int) = ((b[i].toInt() and 255) or (b[i + 1].toInt() shl 8))
        fun sum(b: ByteArray) = CRC32().apply { update(b) }.value.toInt()

        private fun squares(head: ByteArray, name: String, size: Int, rest: (Int) -> ByteArray): Map<Long, Square> {
            if (head.size < 8 || String(head, 0, 4, Charsets.US_ASCII) != name) throw Roads.Companion.Broken("not a file for directions")
            val n = u32(head, 4)
            if (n !in 1..100_000) throw Roads.Companion.Broken("impossible size")
            val all = rest(size * n)
            if (all.size < size * n) throw Roads.Companion.Broken("cut off")
            val out = HashMap<Long, Square>(2 * n)
            for (i in 0 until n) { val o = size * i; val q = Square(i16(all, o), i16(all, o + 2), u32(all, o + 4), u32(all, o + 8), u32(all, o + 12), if (size > 16) u32(all, o + 16) else null); out[key(q.row, q.column)] = q }
            return out
        }

        /** The newest roads, of which only the list of squares is here. [piece] brings a square from wherever it is. Damaged ones are refused. */
        fun live(index: ByteArray, piece: (Square) -> ByteArray) = NetFile(squares(index, "NTI1", 20) { index.copyOfRange(8, minOf(index.size, 8 + it)) }, piece)
    }
}

/**
 * The roads around one trip, with everything that directions need. A road seen in one direction of travel is a "half": twice its number, plus one when
 * driven from its end to its start.
 */
class Net private constructor(
    val plane: Plane, private val id: IntArray, val px: FloatArray, val py: FloatArray, private val signals: BooleanArray,
    private val a: IntArray, private val b: IntArray, private val kinds: IntArray, private val more: IntArray, private val names: Array<Name>,
    /** x and y of all bends, both ends included. */
    val shapes: Array<FloatArray>,
    private val turns: Map<Int, List<IntArray>>,
) {
    val roads get() = a.size
    val length = FloatArray(a.size) { r -> val s = shapes[r]; var m = 0f; for (i in 2 until s.size step 2) m += hypot(s[i] - s[i - 2], s[i + 1] - s[i - 1]); maxOf(m, 0.5f) }

    fun start(h: Int) = if (h and 1 == 0) a[h shr 1] else b[h shr 1]
    fun end(h: Int) = if (h and 1 == 0) b[h shr 1] else a[h shr 1]
    fun length(h: Int) = length[h shr 1]
    fun kind(h: Int) = kinds[h shr 1] and 15
    fun slip(h: Int) = kinds[h shr 1] and SLIP != 0
    fun big(h: Int) = kind(h) <= 3
    fun level(h: Int) = (more[h shr 1] and 7) - 3
    fun roundabout(h: Int) = more[h shr 1] and 8 != 0
    fun lanes(h: Int) = more[h shr 1] ushr 5
    fun oneWay(h: Int) = kinds[h shr 1] and NO_BACK != 0
    fun name(h: Int) = names[h shr 1]
    fun signal(p: Int) = signals[p]

    /** Halves that leave each point. */
    private val first = IntArray(px.size + 1); private val leaving = IntArray(2 * a.size)
    init {
        for (h in leaving.indices) first[start(h) + 1]++
        for (p in 1..px.size) first[p] += first[p - 1]
        val next = first.copyOf()
        for (h in leaving.indices) leaving[next[start(h)]++] = h
    }
    fun leaving(p: Int): List<Int> = List(first[p + 1] - first[p]) { leaving[first[p] + it] }

    fun usable(h: Int, mode: Mode): Boolean {
        val k = kinds[h shr 1]
        return when (mode) {
            Mode.WALK -> k and NO_FOOT == 0
            else -> k and NO_MOTOR == 0 && (h and 1 == 0 || k and NO_BACK == 0) && (mode != Mode.TWO_WHEELER || k and 15 != 0)
        }
    }

    /** May someone on [h] go on along [k]? Turning back on the spot is only for dead ends. */
    fun allowed(h: Int, k: Int, mode: Mode): Boolean {
        if (!usable(k, mode)) return false
        val p = end(h)
        if (k == h xor 1) return leaving(p).none { it != k && usable(it, mode) }
        if (mode == Mode.WALK) return true
        val rules = turns[p] ?: return true
        val from = id[start(h)]; val to = id[end(k)]
        for (r in rules) if (r[0] == from) { if (r[2] == 0 && r[1] == to) return false; if (r[2] == 1 && r[1] != to) return false }
        return true
    }

    /** x and y in the direction of travel. */
    fun line(h: Int): FloatArray {
        val s = shapes[h shr 1]
        if (h and 1 == 0) return s
        return FloatArray(s.size) { i -> s[s.size - 2 - (i and -2) + (i and 1)] }
    }

    /** The direction in which one arrives at the end, looking back over the last metres, in degrees clockwise from north. */
    fun arriving(h: Int, over: Float = 25f): Float {
        val s = line(h); val n = s.size
        var left = over; var i = n - 2
        while (i > 0) {
            val m = hypot(s[i] - s[i - 2], s[i + 1] - s[i - 1])
            if (m >= left) { val f = left / m; return bearing(s[n - 2] - (s[i] + (s[i - 2] - s[i]) * f), s[n - 1] - (s[i + 1] + (s[i - 1] - s[i + 1]) * f)) }
            left -= m; i -= 2
        }
        return bearing(s[n - 2] - s[0], s[n - 1] - s[1])
    }

    /** Follows a choice, always as straight as possible. [back] is the direction in which one drove before it. */
    fun ahead(h: Int, far: Float, mode: Mode, back: Float? = null): List<Int> {
        val out = arrayListOf(h); var left = far - length(h); var at = h; var was = back
        while (left > 0 && out.size < 60) {
            val (k, bend) = onward(at, was, mode).minByOrNull { it.second } ?: break
            if (bend > STRAIGHT || k in out) break
            was = before(at, was); out += k; left -= length(k); at = k
        }
        return out
    }

    /**
     * The roads that go on from here, each with how much it bends. Roads often part with a few crooked metres and then run on side by side.
     * Such a short piece says little about where the road goes, so the direction before it [was] counts as well. A short piece straight across is a crossing
     * and no such beginning.
     */
    fun onward(at: Int, was: Float?, mode: Mode): List<Pair<Int, Float>> {
        val from = arriving(at, 15f); val old = crooked(at, was)
        return leaving(end(at)).filter { it != at xor 1 && allowed(at, it, mode) }.map { k -> val a = leavingAt(k, 15f); k to minOf(abs(turn(from, a)), if (old == null) 180f else abs(turn(old, a))) }
    }
    /** The direction that counts after a piece: its own, unless it is a short one. */
    fun before(at: Int, was: Float?): Float = crooked(at, was) ?: arriving(at, 15f)
    private fun crooked(at: Int, was: Float?) = was?.takeIf { length(at) < SHORT && abs(turn(it, arriving(at, 15f))) < 65 }

    fun leavingAt(h: Int, over: Float = 25f): Float = track(listOf(h)).let { t -> val p = t.at(over); bearing(p.x - t.x[0], p.y - t.y[0]) }

    // --- heights ---

    /**
     * How high each point is drawn. The map only says "above" or "below", not how high, so this is a picture and no measurement:
     * six and a half metres for each level, reached on a slope of 7 in 100.
     */
    private val tall: FloatArray by lazy {
        val z = FloatArray(px.size) { Float.MAX_VALUE }
        for (h in leaving.indices) { val p = start(h); val t = abs(level(h)) * STOREY; if (t < z[p]) z[p] = t }
        val todo = ArrayDeque<Int>(); for (p in z.indices) if (z[p] < Float.MAX_VALUE) todo += p else z[p] = 0f
        while (todo.isNotEmpty()) { val p = todo.removeFirst(); for (h in leaving(p)) if (level(h) != 0) { val q = end(h); val t = z[p] + SLOPE * length(h); if (t < z[q] - 0.01f) { z[q] = t; todo += q } } }
        z
    }

    /** Height above the street at so many metres along a half. */
    private fun height(h: Int, m: Float): Float {
        val l = level(h)
        if (l == 0) return 0f
        val up = minOf(abs(l) * STOREY, tall[start(h)] + SLOPE * m, tall[end(h)] + SLOPE * (length(h) - m))
        return up * l.sign
    }

    /** One line through several halves, with its length and height at every bend. Slopes get extra bends, so that they look round. */
    fun track(halves: List<Int>, from: Float = 0f, to: Float = Float.MAX_VALUE): Track {
        val x = Floats(); val y = Floats(); val d = Floats(); val z = Floats(); var done = 0f; val begin = FloatArray(halves.size + 1)
        for ((n, h) in halves.withIndex()) {
            begin[n] = done
            val s = line(h); var m = 0f; val steep = level(h) != 0
            if (n == 0) { x.add(s[0]); y.add(s[1]); d.add(0f); z.add(height(h, 0f)) }
            for (i in 2 until s.size step 2) {
                val l = hypot(s[i] - s[i - 2], s[i + 1] - s[i - 1]); val pieces = if (steep) (l / 12).toInt() + 1 else 1
                for (k in 1..pieces) { val f = k / pieces.toFloat(); x.add(s[i - 2] + (s[i] - s[i - 2]) * f); y.add(s[i - 1] + (s[i + 1] - s[i - 1]) * f); d.add(done + m + l * f); z.add(height(h, m + l * f)) }
                m += l
            }
            done += m
        }
        begin[halves.size] = done
        val all = Track(x.done(), y.done(), d.done(), z.done(), begin)
        return if (from <= 0 && to >= done) all else all.cut(from, minOf(to, done))
    }

    // --- finding roads ---

    /** One place on a road: so many metres along the half, so far beside it. */
    class Hit(val half: Int, val along: Float, val off: Float)

    private val grid: Map<Long, IntArray> by lazy {
        val g = HashMap<Long, Ints>()
        for (r in a.indices) {
            val s = shapes[r]; var last = Long.MIN_VALUE
            for (i in 2 until s.size step 2) {
                val steps = (hypot(s[i] - s[i - 2], s[i + 1] - s[i - 1]) / (CELL / 2)).toInt() + 1
                for (k in 0..steps) { val c = cell(s[i - 2] + (s[i] - s[i - 2]) * k / steps, s[i - 1] + (s[i + 1] - s[i - 1]) * k / steps); if (c != last) { last = c; g.getOrPut(c) { Ints() }.let { l -> if (l.size == 0 || l.last() != r) l.add(r) } } }
            }
        }
        g.mapValues { it.value.done() }
    }
    private fun cell(x: Float, y: Float) = (floor(y / CELL).toLong() shl 32) or (floor(x / CELL).toLong() and 0xFFFFFFFFL)

    /** Roads that touch the square of this half width around a spot. */
    fun near(x: Float, y: Float, reach: Float): Set<Int> {
        val out = LinkedHashSet<Int>(); val n = (reach / CELL).toInt() + 1
        for (dy in -n..n) for (dx in -n..n) grid[cell(x + dx * CELL, y + dy * CELL)]?.forEach { out += it }
        return out
    }

    /** The usable halves near a spot, closest first. With a direction of travel, halves that lead the other way are left out. */
    fun hits(x: Float, y: Float, mode: Mode, reach: Float, going: Float? = null): List<Hit> {
        val out = ArrayList<Hit>()
        for (r in near(x, y, reach)) {
            val t = Beside.of(shapes[r], x, y)
            if (t.off > reach) continue
            for (h in intArrayOf(2 * r, 2 * r + 1)) {
                if (!usable(h, mode)) continue
                val way = if (h and 1 == 0) t.heading else (t.heading + 180) % 360
                if (going != null && abs(turn(going, way)) > 60) continue
                out += Hit(h, if (h and 1 == 0) t.along else length(h) - t.along, t.off)
            }
        }
        out.sortBy { it.off }
        return out
    }

    // --- the way ---

    /** Everything that is known about getting to one place: worked out once, then every new way from anywhere takes only a moment. */
    inner class Goal internal constructor(val spot: Spot, val mode: Mode, internal val ends: List<Hit>) {
        /** Seconds from each point to the goal, without any wait for turning. */
        internal val left = FloatArray(px.size) { Float.MAX_VALUE }
        /** Nobody should have to cross a divided road on foot at the end: the far half of the road counts as some hundred metres more. */
        private fun far(e: Hit) = if (mode == Mode.WALK) 0f else (e.off - ends[0].off) * 8
        init {
            val heap = Heap()
            for (e in ends) { val p = start(e.half); val t = far(e) + seconds(e.half, mode) * e.along / length(e.half); if (t < left[p]) { left[p] = t; heap.add(t, p) } }
            while (heap.size > 0) {
                val t = heap.time(); val p = heap.take()
                if (t > left[p]) continue
                for (k in leaving(p)) { val h = k xor 1; if (!usable(h, mode)) continue; val q = start(h); val n = t + seconds(h, mode); if (n < left[q]) { left[q] = n; heap.add(n, q) } }
            }
        }

        /**
         * The way from here. [going] is the direction of travel, if the person is moving: then no way begins with turning round on the spot.
         * [on] is a half on which the person certainly is, for example the road below a flyover.
         */
        fun way(from: Spot, going: Float? = null, on: Int? = null): Way? {
            val x = plane.x(from); val y = plane.y(from)
            var starts = hits(x, y, mode, 45f, going).ifEmpty { hits(x, y, mode, 45f) }
            for (r in listOf(150f, 500f, 2_000f)) if (starts.isEmpty()) starts = hits(x, y, mode, r)
            if (on != null) starts.filter { it.half == on }.let { if (it.isNotEmpty()) starts = it }
            val nearest = starts.firstOrNull()?.off ?: return null
            val best = FloatArray(2 * roads) { Float.MAX_VALUE }; val before = IntArray(2 * roads) { -1 }; val heap = Heap(); val began = HashMap<Int, Hit>()
            var goal = Float.MAX_VALUE; var last: Hit? = null; var via = -1
            for (s in starts) {
                if (s.off > nearest + 25) break
                val late = (s.off - nearest) / 1.5f
                for (e in ends) if (e.half == s.half && e.along >= s.along) { val t = late + far(e) + seconds(s.half, mode) * (e.along - s.along) / length(s.half); if (t < goal) { goal = t; last = e; via = -1; began[-1] = s } }
                val t = late + seconds(s.half, mode) * (1 - s.along / length(s.half)); val more = left[end(s.half)]
                if (more == Float.MAX_VALUE || t >= best[s.half]) continue
                best[s.half] = t; began[s.half] = s; heap.add(t + more, s.half)
            }
            while (heap.size > 0) {
                val f = heap.time(); val h = heap.take()
                if (f >= goal) break
                if (f > best[h] + left[end(h)] + 0.01f) continue
                for (k in leaving(end(h))) {
                    if (!allowed(h, k, mode)) continue
                    val t = best[h] + wait(h, k)
                    for (e in ends) if (e.half == k) { val g = t + far(e) + seconds(k, mode) * e.along / length(k); if (g < goal) { goal = g; last = e; via = h } }
                    val more = left[end(k)]
                    if (more == Float.MAX_VALUE) continue
                    val n = t + seconds(k, mode)
                    if (n < best[k] - 0.001f) { best[k] = n; before[k] = h; heap.add(n + more, k) }
                }
            }
            val e = last ?: return null
            if (via < 0) return Way(this@Net, mode, listOf(e.half), began.getValue(-1).along, e.along, spot)
            val halves = ArrayDeque<Int>(); halves.addFirst(e.half); var h = via
            while (true) { halves.addFirst(h); if (before[h] < 0) break; h = before[h] }
            return Way(this@Net, mode, halves, began.getValue(h).along, e.along, spot)
        }

        /** Seconds that turning costs. India drives on the left, so a right turn waits for those who come towards you. */
        private fun wait(h: Int, k: Int): Float {
            if (mode == Mode.WALK) return 0f
            val t = turn(arriving(h, 15f), leavingAt(k, 15f))
            return when { abs(t) > 150 -> 45f; t > 50 -> 9f; t < -50 -> 4f; else -> 0f }
        }
    }

    fun goal(s: Spot, mode: Mode): Goal? {
        val x = plane.x(s); val y = plane.y(s)
        for (r in listOf(60f, 200f, 600f, 2_000f)) {
            val all = hits(x, y, mode, r)
            // Not the flyover that passes over the place.
            val ends = (all.filter { level(it.half) == 0 && kind(it.half) != 0 }.ifEmpty { all }).let { l -> l.filter { it.off <= l[0].off + 12 } }
            if (ends.isNotEmpty()) return Goal(s, mode, ends)
        }
        return null
    }

    internal fun seconds(h: Int, mode: Mode) = Roads.seconds(kind(h), length(h), mode)

    // --- reading ---

    class Builder(origin: Spot) {
        private val plane = Plane(origin)
        private val number = HashMap<Int, Int>(); private val ids = Ints(); private val x = Floats(); private val y = Floats(); private val signal = Ints()
        private val a = Ints(); private val b = Ints(); private val kinds = Ints(); private val more = Ints(); private val names = ArrayList<Name>(); private val shapes = ArrayList<FloatArray>(); private val turns = HashMap<Int, ArrayList<IntArray>>()

        private fun point(id: Int, lat: Int, lon: Int): Int = number.getOrPut(id) { val s = Spot(lat / 1e5, lon / 1e5); ids.add(id); x.add(plane.x(s)); y.add(plane.y(s)); signal.add(0); ids.size - 1 }

        /** One column of a square. */
        private class Column(private val b: ByteArray, private var at: Int, private val end: Int) {
            fun u8(): Int { if (at >= end) throw Roads.Companion.Broken("cut off"); return b[at++].toInt() and 255 }
            fun varint(): Int { var n = 0; var s = 0; while (true) { if (s > 28) throw Roads.Companion.Broken("too long a number"); val v = u8(); n = n or ((v and 127) shl s); if (v < 128) return n; s += 7 } }
            fun zigzag() = varint().let { (it ushr 1) xor -(it and 1) }
            fun count() = varint().also { if (it > b.size) throw Roads.Companion.Broken("impossible size") }
            fun text(): String { val n = count(); if (at + n > end) throw Roads.Companion.Broken("cut off"); at += n; return String(b, at - n, n, Charsets.UTF_8) }
            fun done() { if (at != end) throw Roads.Companion.Broken("something left over") }
        }

        fun add(bytes: ByteArray, row: Int, column: Int) {
            var o = 0
            val c = List(10) {
                if (o + 4 > bytes.size) throw Roads.Companion.Broken("cut off")
                val n = (0..3).sumOf { i -> (bytes[o + i].toInt() and 255) shl (8 * i) }
                if (n < 0 || n > bytes.size - o - 4) throw Roads.Companion.Broken("cut off")
                Column(bytes, o + 4, o + 4 + n).also { o += 4 + n }
            }
            val texts = arrayListOf(Name.NONE)
            repeat(c[0].count()) { val t = c[0].text().split('\t'); texts += Name(t.getOrElse(0) { "" }, t.getOrElse(1) { "" }, t.getOrElse(2) { "" }, t.getOrElse(3) { "" }) }
            val n = c[1].count(); val here = IntArray(n); val own = IntArray(n); val lat = IntArray(n); val lon = IntArray(n)
            var id = 0; var py = row * 10_000; var px = column * 10_000
            for (i in 0 until n) { id += c[1].varint(); py += c[2].zigzag(); px += c[3].zigzag(); own[i] = id; lat[i] = py; lon[i] = px; here[i] = point(id, py, px) }
            var at = 0
            repeat(c[4].count()) { at += c[4].varint(); signal[here[at]] = 1 }
            var s = 0
            repeat(c[5].count()) {
                s += c[5].varint(); val to = own[s] + c[5].zigzag(); val bends = c[5].count(); val inside = own.binarySearch(to)
                val shape = FloatArray(2 * bends + 4); var qy = lat[s]; var qx = lon[s]
                for (i in 0..bends + 1) {
                    if (i == bends + 1 && inside >= 0) { qy = lat[inside]; qx = lon[inside] } else if (i > 0) { qy += c[8].zigzag(); qx += c[8].zigzag() }
                    val q = Spot(qy / 1e5, qx / 1e5); shape[2 * i] = plane.x(q); shape[2 * i + 1] = plane.y(q)
                }
                a.add(here[s]); b.add(point(to, qy, qx)); kinds.add(c[6].u8()); more.add(c[7].u8()); names += texts[c[7].varint()]; shapes += shape
            }
            repeat(c[9].count()) { val i = c[9].varint(); val from = own[i] + c[9].zigzag(); val to = own[i] + c[9].zigzag(); turns.getOrPut(here[i]) { ArrayList() } += intArrayOf(from, to, c[9].u8()) }
            c.forEach { it.done() }
        }

        fun build() = Net(plane, ids.done(), x.done(), y.done(), signal.done().let { s -> BooleanArray(s.size) { s[it] == 1 } }, a.done(), b.done(), kinds.done(), more.done(), names.toTypedArray(), shapes.toTypedArray(), turns)
    }

    companion object {
        private const val NO_BACK = 16; private const val NO_MOTOR = 32; private const val NO_FOOT = 64; private const val SLIP = 128
        private const val CELL = 200f; const val STOREY = 6.5f; private const val SLOPE = 0.07f
        /** More than so many degrees is a turn and no longer going on. Pieces of fewer metres than [SHORT] do not show where a road goes. */
        const val STRAIGHT = 50f; private const val SHORT = 15f
    }
}

/** A line on the plane: at every bend its place, the metres since the start and the height. [begin] says where each half starts. */
class Track(val x: FloatArray, val y: FloatArray, val d: FloatArray, val z: FloatArray, val begin: FloatArray = FloatArray(0)) {
    class Place(val x: Float, val y: Float, val z: Float, val heading: Float)
    val long get() = d[d.size - 1]

    private fun piece(m: Float): Int { var l = 1; var r = d.size - 1; while (l < r) { val c = (l + r) ushr 1; if (d[c] < m) l = c + 1 else r = c }; return l }

    fun at(m: Float): Place {
        if (d.size < 2) return Place(x[0], y[0], z[0], 0f)
        val i = piece(m); val l = d[i] - d[i - 1]; val f = if (l > 0) ((m - d[i - 1]) / l).coerceIn(0f, 1f) else 0f
        return Place(x[i - 1] + (x[i] - x[i - 1]) * f, y[i - 1] + (y[i] - y[i - 1]) * f, z[i - 1] + (z[i] - z[i - 1]) * f, bearing(x[i] - x[i - 1], y[i] - y[i - 1]))
    }

    fun cut(from: Float, to: Float): Track {
        val a = at(from); val b = at(to); val inside = d.indices.filter { d[it] > from + .01f && d[it] < to - .01f }
        fun take(f: (Int) -> Float, s: Float, e: Float) = FloatArray(inside.size + 2) { i -> if (i == 0) s else if (i > inside.size) e else f(inside[i - 1]) }
        return Track(take({ x[it] }, a.x, b.x), take({ y[it] }, a.y, b.y), take({ d[it] - from }, 0f, maxOf(0f, to - from)), take({ z[it] }, a.z, b.z))
    }
}

/** Where a spot lies beside a line of x and y values. */
class Beside(val along: Float, val off: Float, val heading: Float) {
    companion object {
        fun of(s: FloatArray, x: Float, y: Float): Beside {
            var best = Float.MAX_VALUE; var along = 0f; var heading = 0f; var done = 0f
            for (i in 2 until s.size step 2) {
                val dx = s[i] - s[i - 2]; val dy = s[i + 1] - s[i - 1]; val n = dx * dx + dy * dy
                val f = if (n > 0) (((x - s[i - 2]) * dx + (y - s[i - 1]) * dy) / n).coerceIn(0f, 1f) else 0f
                val off = hypot(x - s[i - 2] - dx * f, y - s[i - 1] - dy * f); val l = hypot(dx, dy)
                if (off < best) { best = off; along = done + l * f; heading = bearing(dx, dy) }
                done += l
            }
            return Beside(along, best, heading)
        }
    }
}

/** Degrees clockwise from north. */
fun bearing(dx: Float, dy: Float): Float = ((Math.toDegrees(atan2(dx.toDouble(), dy.toDouble())) + 360) % 360).toFloat()
/** From one direction to another: to the right is above zero, to the left below. */
fun turn(from: Float, to: Float): Float = (to - from + 540) % 360 - 180

internal class Ints { private var v = IntArray(64); var size = 0; private set
    fun add(n: Int) { if (size == v.size) v = v.copyOf(size * 2); v[size++] = n }
    operator fun get(i: Int) = v[i]; operator fun set(i: Int, n: Int) { v[i] = n }; fun last() = v[size - 1]; fun done(): IntArray = v.copyOf(size) }
internal class Floats { private var v = FloatArray(64); var size = 0; private set
    fun add(n: Float) { if (size == v.size) v = v.copyOf(size * 2); v[size++] = n }
    fun done(): FloatArray = v.copyOf(size) }
