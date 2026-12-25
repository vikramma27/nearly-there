package app.nearlythere.engine

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sin

/** A line on the ground. [wide] is its real width in metres. */
class Strip(val what: What, val xy: FloatArray, val wide: Float, val name: String = "", val tamil: String = "") {
    enum class What { STREET, ROAD, HIGHWAY, SHADOW, TUNNEL, ROUTE, ROUTE_BELOW }
}

/** A solid piece that stands on the ground or floats above it, from [base] to [top] in metres. */
class Block(val what: What, val ring: FloatArray, val base: Float, val top: Float) {
    enum class What { DECK, RAIL, PILLAR, ROUTE, ARROW }
}

/** The name of a street and where it stands. */
class Label(val x: Float, val y: Float, val name: String, val tamil: String)

/**
 * The picture for the directions: real roads as solid things. The flyover stands on pillars, the slope rises, and the way glows on top of it.
 * Where the two roads of a fork run so close together that nobody could tell them apart, the lower one is drawn further to the side. That is the only thing
 * that is not where it really is. How high a road is comes from "above" and "below" in the map, not from a measurement.
 */
class Picture(val way: Way) {
    private val net = way.net

    /** The line of the way as it is drawn, with the same metres as the way itself. */
    val route: Track
    /** Roads that are drawn further to the side: road number to its new line. */
    private val moved = HashMap<Int, FloatArray>()

    init {
        val x = way.track.x.copyOf(); val y = way.track.y.copyOf()
        var line = way.track
        for (s in way.signs) if (s.kind.levels && s.wrong.isNotEmpty()) {
            // Bends every few metres, so that the road can swing out softly.
            line = finer(line, s.at, s.at + REACH)
            val mine = line.cut(s.at, minOf(line.long, s.at + REACH)); val other = finer(net.track(s.wrong).let { it.cut(0f, minOf(it.long, REACH)) }, 0f, REACH)
            val low = if (s.kind == Sign.Kind.UP || s.kind == Sign.Kind.OVER) other else mine; val high = if (low === mine) other else mine
            val left = if (low === mine) s.side == Side.LEFT else s.side == Side.RIGHT
            val aside = aside(low, high, if (left) -1f else 1f)
            if (low === mine) {
                val i0 = line.d.indexOfFirst { it >= s.at - .05f }
                val nx = line.x.copyOf(); val ny = line.y.copyOf()
                for (i in i0 until line.d.size) { val m = line.d[i] - s.at; if (m > REACH) break; val o = Track(aside.first, aside.second, low.d, low.z).at(m); nx[i] = o.x; ny[i] = o.y }
                line = Track(nx, ny, line.d, line.z)
                move(way.halves.subList(way.index(s.at + .5f), way.halves.size), low, aside)
            } else move(s.wrong, low, aside)
        }
        route = if (line === way.track) Track(x, y, way.track.d, way.track.z) else line
    }

    private fun finer(t: Track, from: Float, to: Float): Track {
        val x = Floats(); val y = Floats(); val d = Floats(); val z = Floats()
        fun put(i: Int) { x.add(t.x[i]); y.add(t.y[i]); d.add(t.d[i]); z.add(t.z[i]) }
        put(0)
        for (i in 1 until t.d.size) {
            val a = t.d[i - 1]; val b = t.d[i]
            if (b > from && a < to && b - a > 12) { val n = ((b - a) / 8).toInt() + 1; for (k in 1 until n) { val p = t.at(a + (b - a) * k / n); x.add(p.x); y.add(p.y); d.add(a + (b - a) * k / n); z.add(p.z) } }
            put(i)
        }
        return Track(x.done(), y.done(), d.done(), z.done(), t.begin)
    }

    /** New places for the lower road: far enough beside the upper one to be seen, coming back to the truth where the roads are apart anyway. */
    private fun aside(low: Track, high: Track, side: Float): Pair<FloatArray, FloatArray> {
        val line = FloatArray(high.x.size * 2) { if (it and 1 == 0) high.x[it / 2] else high.y[it / 2] }
        val nx = low.x.copyOf(); val ny = low.y.copyOf()
        for (i in low.x.indices) {
            val m = low.d[i]; val b = Beside.of(line, low.x[i], low.y[i])
            val want = GAP * smooth(m / 75) * smooth((low.long - m) / 90) * smooth((high.long - b.along) / 90)
            val push = want - b.off
            if (push <= 0) continue
            val h = Math.toRadians(low.at(m).heading.toDouble())
            nx[i] = low.x[i] + (cos(h) * push * side).toFloat(); ny[i] = low.y[i] - (sin(h) * push * side).toFloat()
        }
        return nx to ny
    }

    private fun move(halves: List<Int>, low: Track, to: Pair<FloatArray, FloatArray>) {
        val t = Track(to.first, to.second, low.d, low.z); var m = 0f
        for (h in halves) {
            if (m >= low.long - 1) break
            if (net.level(h) != 0) { m += net.length(h); continue }
            val end = m + net.length(h)
            val piece = t.cut(m, minOf(end, low.long)); var xy = FloatArray(piece.x.size * 2) { if (it and 1 == 0) piece.x[it / 2] else piece.y[it / 2] }
            if (end > low.long + 1) { val rest = net.track(listOf(h)).let { it.cut(low.long - m, it.long) }; xy += FloatArray(rest.x.size * 2) { if (it and 1 == 0) rest.x[it / 2] else rest.y[it / 2] } }
            moved[h shr 1] = xy; m = end
        }
    }

    /** All that is drawn around one spot. Made once for every few hundred metres. */
    fun around(x: Float, y: Float, reach: Float): Pair<List<Strip>, List<Block>> {
        val strips = ArrayList<Strip>(); val blocks = ArrayList<Block>()
        for (r in net.near(x, y, reach)) {
            val h = 2 * r; val k = net.kind(h); val s = moved[r] ?: net.shapes[r]
            if (!net.usable(h, Mode.CAR) && !net.usable(h, Mode.TWO_WHEELER) && !net.usable(h xor 1, Mode.WALK)) continue
            val wide = wide(h); val l = net.level(h)
            if (l > 0) deck(net.track(listOf(h)), wide, strips, blocks)
            else strips += Strip(if (l < 0) Strip.What.TUNNEL else if (k <= 2) Strip.What.HIGHWAY else if (k <= 4) Strip.What.ROAD else Strip.What.STREET, s, wide, net.name(h).let { n -> n.latin.ifEmpty { n.number } }, net.name(h).tamil)
        }
        return strips to blocks
    }

    /** The names of the streets that are passed. None lies on the way itself, where it would cover the road, and none comes twice close together. */
    fun labels(strips: List<Strip>): List<Label> {
        val line = FloatArray(route.x.size * 2) { if (it and 1 == 0) route.x[it / 2] else route.y[it / 2] }; val out = ArrayList<Label>(); val used = HashMap<String, ArrayList<Label>>()
        for ((s, long) in strips.filter { it.name.isNotEmpty() && it.what != Strip.What.TUNNEL }.map { it to length(it.xy) }.sortedByDescending { it.second }) {
            if (long < 30) break
            for (part in floatArrayOf(.5f, .3f, .7f)) {
                val (x, y) = along(s.xy, long * part)
                if (used[s.name]?.any { hypot(it.x - x, it.y - y) < 190 } == true || Beside.of(line, x, y).off < 30) continue
                val l = Label(x, y, s.name, s.tamil); out += l; used.getOrPut(s.name) { ArrayList() } += l; break
            }
        }
        return out
    }

    private fun length(xy: FloatArray): Float { var m = 0f; for (i in 2 until xy.size step 2) m += hypot(xy[i] - xy[i - 2], xy[i + 1] - xy[i - 1]); return m }
    private fun along(xy: FloatArray, at: Float): Pair<Float, Float> {
        var m = 0f
        for (i in 2 until xy.size step 2) { val l = hypot(xy[i] - xy[i - 2], xy[i + 1] - xy[i - 1]); if (m + l >= at && l > 0) { val k = (at - m) / l; return xy[i - 2] + (xy[i] - xy[i - 2]) * k to xy[i - 1] + (xy[i + 1] - xy[i - 1]) * k }; m += l }
        return xy[xy.size - 2] to xy[xy.size - 1]
    }

    private fun wide(h: Int): Float {
        val lanes = net.lanes(h); val k = net.kind(h)
        val usual = when { net.slip(h) -> 5.5f; k <= 1 -> 10.5f; k == 2 -> 9.5f; k == 3 -> 8.5f; k == 4 -> 7f; k == 5 -> 6f; k == 6 -> 5f; else -> 3.2f }
        return if (lanes > 0) maxOf(usual * .7f, lanes * 3.3f) else if (!net.oneWay(h) && k <= 2) usual * 1.4f else usual
    }

    private fun deck(t: Track, wide: Float, strips: MutableList<Strip>, blocks: MutableList<Block>) {
        strips += Strip(Strip.What.SHADOW, FloatArray(t.x.size * 2) { if (it and 1 == 0) t.x[it / 2] + 1.5f else t.y[it / 2] - 2.5f }, wide + 3)
        val f = steps(t); val half = wide / 2
        for (i in 1 until f.d.size) {
            val z = (f.z[i - 1] + f.z[i]) / 2
            blocks += Block(Block.What.DECK, quad(f, i, -half, half), maxOf(0f, z - 1.3f), maxOf(.15f, z))
            if (z > .6f) { blocks += Block(Block.What.RAIL, quad(f, i, -half - .45f, -half), maxOf(0f, z - 1.6f), z + .9f); blocks += Block(Block.What.RAIL, quad(f, i, half, half + .45f), maxOf(0f, z - 1.6f), z + .9f) }
        }
        var m = 14f
        while (m < t.long) { val p = t.at(m); if (p.z > 3.2f) blocks += Block(Block.What.PILLAR, box(p.x, p.y, p.heading, 1.7f, minOf(wide * .34f, 3f)), 0f, p.z - 1.3f); m += 28 }
    }

    /** The way from here on: lines on the ground, solid pieces on slopes and flyovers. */
    fun ahead(from: Float, to: Float): Pair<List<Strip>, List<Block>> {
        val strips = ArrayList<Strip>(); val blocks = ArrayList<Block>()
        val t = route.cut(maxOf(0f, from), minOf(route.long, maxOf(from + 1, to))); var i = 0
        fun state(z: Float) = if (z > .05f) 1 else if (z < -.05f) -1 else 0
        while (i < t.d.size - 1) {
            val s = state((t.z[i] + t.z[i + 1]) / 2); var j = i + 1
            while (j < t.d.size - 1 && state((t.z[j] + t.z[j + 1]) / 2) == s) j++
            val part = Track(t.x.copyOfRange(i, j + 1), t.y.copyOfRange(i, j + 1), FloatArray(j + 1 - i) { t.d[i + it] - t.d[i] }, t.z.copyOfRange(i, j + 1))
            if (s > 0) { val f = steps(part); for (k in 1 until f.d.size) { val z = (f.z[k - 1] + f.z[k]) / 2; blocks += Block(Block.What.ROUTE, quad(f, k, -ROUTE / 2, ROUTE / 2), z + .05f, z + .4f) } }
            else strips += Strip(if (s < 0) Strip.What.ROUTE_BELOW else Strip.What.ROUTE, FloatArray(part.x.size * 2) { if (it and 1 == 0) part.x[it / 2] else part.y[it / 2] }, ROUTE)
            i = j
        }
        return strips to blocks
    }

    /** The white arrow that lies on the way at the next turn and shows where it goes. */
    fun arrow(s: Sign): List<Block> {
        if (s.kind == Sign.Kind.ARRIVE) return emptyList()
        val a = maxOf(0f, s.at - 22); val b = minOf(route.long, s.at + if (s.kind.levels) 70f else 32f)
        if (b - a < 12) return emptyList()
        val f = steps(route.cut(a, b - 9)); val out = ArrayList<Block>()
        for (i in 1 until f.d.size) { val z = maxOf(0f, (f.z[i - 1] + f.z[i]) / 2); out += Block(Block.What.ARROW, quad(f, i, -1.1f, 1.1f), z + .45f, z + .9f) }
        val p = route.at(b - 9); val q = route.at(b); val h = Math.toRadians(bearing(q.x - p.x, q.y - p.y).toDouble()); val dx = cos(h).toFloat() * 3.6f; val dy = -sin(h).toFloat() * 3.6f; val z = maxOf(0f, p.z)
        out += Block(Block.What.ARROW, floatArrayOf(p.x - dx, p.y - dy, q.x, q.y, p.x + dx, p.y + dy), z + .45f, z + .9f)
        return out
    }

    /** Slopes in pieces so short that the steps between them cannot be seen. */
    private fun steps(t: Track): Track {
        val x = Floats(); val y = Floats(); val d = Floats(); val z = Floats()
        fun put(p: Track.Place, m: Float) { x.add(p.x); y.add(p.y); d.add(m); z.add(p.z) }
        put(t.at(0f), 0f)
        for (i in 1 until t.d.size) { val l = t.d[i] - t.d[i - 1]; if (l <= 0) continue; val n = if (abs(t.z[i] - t.z[i - 1]) > .15f) (l / 4).toInt() + 1 else 1; for (k in 1..n) { val m = t.d[i - 1] + l * k / n; put(t.at(m), m) } }
        return Track(x.done(), y.done(), d.done(), z.done())
    }

    private fun quad(t: Track, i: Int, left: Float, right: Float): FloatArray {
        // Neighbours share their corners, so that no gaps open in a bend.
        fun side(j: Int): FloatArray {
            val a = maxOf(0, j - 1); val b = minOf(t.x.size - 1, j + 1); val dx = t.x[b] - t.x[a]; val dy = t.y[b] - t.y[a]; val l = hypot(dx, dy).coerceAtLeast(.01f)
            return floatArrayOf(dy / l, -dx / l)
        }
        val a = side(i - 1); val b = side(i); val ax = t.x[i - 1]; val ay = t.y[i - 1]; val bx = t.x[i]; val by = t.y[i]
        return floatArrayOf(ax + a[0] * left, ay + a[1] * left, bx + b[0] * left, by + b[1] * left, bx + b[0] * right, by + b[1] * right, ax + a[0] * right, ay + a[1] * right)
    }

    companion object {
        private const val REACH = 450f; private const val GAP = 17f; const val ROUTE = 4.2f
        fun smooth(t: Float): Float { val x = t.coerceIn(0f, 1f); return x * x * (3 - 2 * x) }

        private fun box(x: Float, y: Float, heading: Float, long: Float, wide: Float): FloatArray {
            val h = Math.toRadians(heading.toDouble()); val s = sin(h).toFloat(); val c = cos(h).toFloat(); val l = long / 2; val w = wide / 2
            return floatArrayOf(x + s * l - c * w, y + c * l + s * w, x + s * l + c * w, y + c * l - s * w, x - s * l + c * w, y - c * l - s * w, x - s * l - c * w, y - c * l + s * w)
        }

        /** The person: a flat arrow, [size] metres long, floating just above the road. */
        fun me(p: Track.Place, size: Float): Pair<Block, Block> {
            val h = Math.toRadians(p.heading.toDouble()); val s = sin(h).toFloat(); val c = cos(h).toFloat()
            fun shape(k: Float) = floatArrayOf(0f, .62f, .46f, -.46f, 0f, -.22f, -.46f, -.46f).let { v -> FloatArray(8) { i -> val side = v[i and -2] * size * k; val on = v[i or 1] * size * k; if (i and 1 == 0) p.x + s * on + c * side else p.y + c * on - s * side } }
            val z = maxOf(0f, p.z) + .6f
            return Block(Block.What.ARROW, shape(1.32f), z, z + .25f) to Block(Block.What.ROUTE, shape(1f), z + .25f, z + size * .09f + .3f)
        }
    }
}

/** Where the picture is taken from. [bearing] in degrees, [tilt] 0 straight down. */
data class Aim(val x: Float, val y: Float, val bearing: Float, val zoom: Float, val tilt: Float)

/** Holds the camera behind the person: further off at speed, close at a turn, and always moving softly. */
class Camera(private val lat: Double) {
    private var bearing = Float.NaN; private var zoom = Float.NaN; private var tilt = 60f

    /** [dt] in seconds since the last picture. */
    fun behind(route: Track, at: Float, speed: Float, sign: Sign?, dt: Float): Aim {
        val p = route.at(at); val f = route.at(minOf(route.long, at + 14 + speed * 1.6f)); val b = if (hypot(f.x - p.x, f.y - p.y) > 2) bearing(f.x - p.x, f.y - p.y) else p.heading
        val gap = sign?.let { it.at - at } ?: Float.MAX_VALUE
        // Near a fork between two levels one has to see both roads at once.
        val near = if (gap > 0) 1 - Picture.smooth((gap - 60) / 220) else 0f
        val want = (18.1f - .055f * speed.coerceIn(0f, 30f)).let { it + (18.35f - it) * near * if (sign?.kind?.levels == true) .75f else .9f }
        if (bearing.isNaN()) { bearing = b; zoom = want }
        val soft = 1 - Math.exp(-dt * 2.6).toFloat()
        bearing = (bearing + turn(bearing, b) * soft + 360) % 360; zoom += (want - zoom) * (1 - Math.exp(-dt * .9).toFloat())
        return Aim(p.x, p.y, bearing, zoom, tilt)
    }

    /** The whole rest of the way from above, for the opening scene and the button "whole way". */
    fun whole(route: Track, from: Float, wide: Float, high: Float): Aim {
        val t = route.cut(minOf(from, route.long - 1).coerceAtLeast(0f), route.long); val x0 = t.x.min(); val x1 = t.x.max(); val y0 = t.y.min(); val y1 = t.y.max()
        val metres = maxOf((x1 - x0) / wide, (y1 - y0) / high, .15f)
        return Aim((x0 + x1) / 2, (y0 + y1) / 2, 0f, zoom(metres).coerceIn(8f, 17f), 0f)
    }

    /** Metres that one point of the screen covers at a zoom, and the other way round. */
    fun metres(zoom: Float) = (78_271.517 * cos(Math.toRadians(lat)) / Math.pow(2.0, zoom.toDouble())).toFloat()
    fun zoom(metres: Float) = (ln(78_271.517 * cos(Math.toRadians(lat)) / metres) / ln(2.0)).toFloat()

    companion object {
        /** From one picture to another, with a small rise in between when they lie far apart, like a bird that takes off first. */
        fun between(a: Aim, b: Aim, t: Float): Aim {
            val s = Picture.smooth(t)
            // Close up, the same step on the ground is a much longer one on the screen. So the place moves with the real scale, not with the zoom number.
            val za = Math.pow(2.0, -a.zoom.toDouble()); val zb = Math.pow(2.0, -b.zoom.toDouble()); val z = a.zoom + (b.zoom - a.zoom) * s
            val k = if (abs(za - zb) < 1e-9) s else ((za - Math.pow(2.0, -z.toDouble())) / (za - zb)).toFloat()
            return Aim(a.x + (b.x - a.x) * k, a.y + (b.y - a.y) * k, (a.bearing + turn(a.bearing, b.bearing) * s + 360) % 360, z, a.tilt + (b.tilt - a.tilt) * Picture.smooth((t - .35f) / .65f))
        }
    }
}
