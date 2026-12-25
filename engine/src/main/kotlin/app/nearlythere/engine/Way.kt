package app.nearlythere.engine

import kotlin.math.abs
import kotlin.math.hypot

enum class Side { LEFT, RIGHT, NONE }

/** One thing the driver has to do. [at] is where, in metres since the start of the way. */
data class Sign(
    val at: Float, val kind: Kind,
    /** The road that begins here, if the map knows its name. */
    val name: Name = Name.NONE,
    /** Which of the two roads to take where they part, or on which side the place lies. */
    val side: Side = Side.NONE,
    /** Which way out of a roundabout, counted from the one where the driver comes in. */
    val exit: Int = 0,
    val signal: Boolean = false,
    /** The road that is easily taken by mistake, from the fork on. */
    val wrong: List<Int> = emptyList(),
    /** The name of the flyover that goes up here, whether it is taken or not. */
    val flyover: String = "",
    /** The driver is already up on the flyover, or down in the underpass, when the two roads part. */
    val on: Boolean = false,
) {
    enum class Kind {
        LEFT, RIGHT, SLIGHT_LEFT, SLIGHT_RIGHT, SHARP_LEFT, SHARP_RIGHT, U_TURN, ROUNDABOUT,
        /** Take the flyover, or stay on the road below it. */
        UP, BELOW,
        /** Go down into the underpass, or stay on the road above it. */
        DOWN, OVER,
        KEEP_LEFT, KEEP_RIGHT, ARRIVE;
        /** The choice between two roads one above the other. */
        val levels get() = this == UP || this == BELOW || this == DOWN || this == OVER
    }
}

/** A stretch above or below the street. */
data class Stretch(val from: Float, val to: Float, val level: Int, val name: String)

/** The whole way to the place, with everything that has to be said on it. */
class Way internal constructor(val net: Net, val mode: Mode, val halves: List<Int>, private val from: Float, private val to: Float, val place: Spot) {
    /** Metres that the first half was already behind the person, so all distances begin at zero where they are. */
    val track: Track; private val begin: FloatArray; private val time: FloatArray

    init {
        val whole = net.track(halves); val stop = whole.begin[halves.size - 1] + to
        track = whole.cut(from, maxOf(from, stop))
        begin = FloatArray(halves.size + 1) { i -> if (i == halves.size) stop - from else maxOf(0f, whole.begin[i] - from) }
        time = FloatArray(halves.size + 1)
        for (i in halves.indices) time[i + 1] = time[i] + net.seconds(halves[i], mode) * (begin[i + 1] - begin[i]) / net.length(halves[i])
    }
    val long get() = track.long
    val seconds get() = time[halves.size]

    /** Which half is being driven at so many metres. */
    fun index(m: Float): Int { var l = 0; var r = halves.size - 1; while (l < r) { val c = (l + r + 1) ushr 1; if (begin[c] <= m) l = c else r = c - 1 }; return l }
    fun half(m: Float) = halves[index(m)]
    fun left(m: Float): Float { val i = index(m); val l = begin[i + 1] - begin[i]; return seconds - time[i] - (time[i + 1] - time[i]) * (if (l > 0) ((m - begin[i]) / l).coerceIn(0f, 1f) else 0f) }

    val stretches: List<Stretch> = buildList {
        var i = 0
        while (i < halves.size) {
            val l = net.level(halves[i])
            if (l == 0) { i++; continue }
            var j = i; while (j + 1 < halves.size && net.level(halves[j + 1]) * l > 0) j++
            // Shorter ones are bridges over a canal. Nobody calls that a flyover.
            if (begin[j + 1] - begin[i] >= FLYOVER) add(Stretch(begin[i], begin[j + 1], l, (i..j).firstNotNullOfOrNull { flyover(halves[it]).ifEmpty { null } } ?: ""))
            i = j + 1
        }
    }

    val signs: List<Sign> = if (mode == Mode.WALK) merged(walk()) else merged(drive())

    private fun flyover(h: Int): String { val n = net.name(h); return n.flyover.ifEmpty { if (Regex("(?i)fly ?over|over ?bridge|grade separator|elevated|மேம்பாலம்").containsMatchIn(n.latin + n.tamil)) n.latin.ifEmpty { n.tamil } else "" } }

    /** The first name on the way ahead. Slip roads have none, so what counts is the road they lead to. */
    private fun nameAfter(i: Int): Name {
        var m = 0f
        for (j in i until halves.size) { val n = net.name(halves[j]); if (n.any) return n; m += begin[j + 1] - begin[j]; if (m > 250 && !net.slip(halves[j])) break }
        return Name.NONE
    }

    /** What one meets when following a list of halves for some hundred metres. */
    private inner class Path(val halves: List<Int>) {
        private val levels: List<Pair<Float, Float>> = buildList { var m = 0f; for (h in halves) { val l = net.length(h); if (net.level(h) != 0) add(m to if (net.level(h) > 0) l else -l); m += l } }
        /** Some flyovers have a crossing or a roundabout on top. "Straight on" ends there, but the road is still up. A small bridge comes down before the next crossing. */
        private val onTop = halves.last().let { l -> net.level(l) > 0 && net.leaving(net.end(l)).any { it != l xor 1 && net.level(it) > 0 } }
        /** Up or down soon after the fork, and long enough to be more than a small bridge. */
        val up get() = levels.any { it.second > 0 && it.first < SOON } && (onTop || levels.filter { it.second > 0 }.sumOf { it.second.toDouble() } >= FLYOVER)
        val down get() = levels.any { it.second < 0 && it.first < SOON } && levels.filter { it.second < 0 }.sumOf { -it.second.toDouble() } >= 25
        val track = net.track(halves).let { it.cut(0f, minOf(it.long, 450f)) }
        val angle get() = track.at(minOf(track.long, 40f)).let { bearing(it.x - track.x[0], it.y - track.y[0]) }
    }

    private fun drive(): List<Sign> = buildList {
        var i = 0
        while (i < halves.size - 1) {
            val h = halves[i]; val k = halves[i + 1]; val p = net.end(h); val at = begin[i + 1]
            if (net.roundabout(k) && !net.roundabout(h)) {
                var exits = 0; var j = i + 1
                while (j < halves.size && net.roundabout(halves[j])) { if (net.leaving(net.end(halves[j])).any { !net.roundabout(it) && net.usable(it, mode) }) exits++; j++ }
                if (j < halves.size) add(Sign(at, Sign.Kind.ROUNDABOUT, nameAfter(j), exit = maxOf(1, exits), signal = net.signal(p)))
                i = j; continue
            }
            val mine = Path(halves.subList(i + 1, minOf(halves.size, i + 40)).let { l -> var m = 0f; l.takeWhile { x -> (m < 460).also { m += net.length(x) } } })
            val back = driving(i)
            val angle = turn(back, mine.angle)
            val others = net.leaving(p).filter { it != k && it != h xor 1 && net.allowed(h, it, mode) }.map { Path(net.ahead(it, 460f, mode, back)) }
            choice(at, h, k, i, mine, angle, back, others)?.let(::add)
            i++
        }
        add(arrival())
    }

    /** The direction in which one drives at the end of a half. A crooked piece of a few metres says little, so what came before it counts too, but nothing from before a real turn. */
    private fun driving(i: Int): Float {
        var j = i; var m = net.length(halves[i])
        while (m < 25 && j > 0 && abs(turn(net.arriving(halves[j - 1], 15f), net.leavingAt(halves[j], 15f))) < 65) { j--; m += net.length(halves[j]) }
        if (j == i) return net.arriving(halves[i])
        val t = net.track(halves.subList(j, i + 1)); val a = t.at(maxOf(0f, t.long - 25)); val b = t.at(t.long)
        return bearing(b.x - a.x, b.y - a.y)
    }

    /**
     * A way from here that leads up onto a flyover, or down into an underpass, within 300 metres. Ramps often begin with a few metres of plain road and part
     * once more, so what counts is where a road can lead, not only where it leads when one goes straight on.
     */
    private fun leads(h: Int, to: Int, back: Float): Path? {
        val todo = ArrayDeque<Triple<List<Int>, Float, Float>>(); todo += Triple(listOf(h), 0f, back); var tries = 0
        while (todo.isNotEmpty() && tries++ < 60) {
            val (way, m, was) = todo.removeFirst(); val l = way.last()
            if (net.level(l) * to > 0) { val p = Path(way.dropLast(1) + net.ahead(l, 460f - m, mode)); if (if (to > 0) p.up else p.down) return p else continue }
            val next = m + net.length(l)
            if (next > SOON) continue
            for ((k, bend) in net.onward(l, was, mode)) if (bend <= Net.STRAIGHT && k !in way) todo += Triple(way + k, next, net.before(l, was))
        }
        return null
    }

    private fun choice(at: Float, h: Int, k: Int, i: Int, mine: Path, angle: Float, back: Float, others: List<Path>): Sign? {
        val signal = net.signal(net.end(h))
        if (abs(angle) < 50) {
            // Two roads that run on side by side, one of them above or below the other: this is where people go wrong.
            for (straight in others) {
                if (abs(turn(back, straight.angle)) > 75) continue
                val first = straight.halves[0]
                val (kind, o) = when {
                    mine.up -> if (straight.up) null else Sign.Kind.UP to straight
                    mine.down -> if (straight.down) null else Sign.Kind.DOWN to straight
                    else -> leads(first, 1, back)?.let { Sign.Kind.BELOW to it } ?: leads(first, -1, back)?.let { Sign.Kind.OVER to it }
                } ?: continue
                val gap = mine.track.at(150f).let { m -> o.track.at(150f).let { hypot(m.x - it.x, m.y - it.y) } }; val a = turn(back, o.angle)
                // Roads that run on side by side are easily mistaken. Where they part at once, a side street is not, unless it leaves almost straight ahead.
                if (gap > 45 && (abs(a) > 45 || abs(a - angle) > if (net.big(first) || net.slip(first)) 40 else 28)) continue
                val above = if (kind == Sign.Kind.UP || kind == Sign.Kind.OVER) mine else o
                return Sign(at, kind, nameAfter(i + 1), if (beside(mine, o) > 0) Side.RIGHT else Side.LEFT, signal = signal, wrong = o.halves, flyover = above.halves.firstNotNullOfOrNull { flyover(it).ifEmpty { null } } ?: "",
                    on = net.level(h) * (if (kind == Sign.Kind.UP || kind == Sign.Kind.BELOW) 1 else -1) > 0)
            }
        }
        if (others.isEmpty()) return null
        val name = nameAfter(i + 1)
        // Over to the other half of a divided road, and back.
        if (abs(angle) > 100 && net.length(k) < 35 && abs(turn(back, mine.track.at(45f).heading)) > 155) return Sign(at, Sign.Kind.U_TURN, name, signal = signal)
        if (abs(angle) >= 50) return Sign(at, when { angle > 125 -> Sign.Kind.SHARP_RIGHT; angle > 0 -> Sign.Kind.RIGHT; angle < -125 -> Sign.Kind.SHARP_LEFT; else -> Sign.Kind.LEFT }, name, signal = signal)
        // Going on as before needs no words, unless another road looks just as straight.
        val rival = others.filter { abs(turn(back, it.angle)) < 45 }.minByOrNull { abs(turn(back, it.angle)) } ?: return if (abs(angle) > 30 && others.any { abs(turn(back, it.angle)) < 60 }) slight(at, angle, name, signal) else null
        val straighter = abs(angle) - abs(turn(back, rival.angle))
        val weight = { x: Int -> net.kind(x) + if (net.slip(x)) 1 else 0 }
        val same = net.name(h).let { it.any && it.latin == net.name(k).latin && it.number == net.name(k).number }
        if (straighter < -8 && weight(k) <= weight(rival.halves[0]) || same && weight(k) <= weight(rival.halves[0]) && straighter < 12 || weight(k) + 2 <= weight(rival.halves[0]) && straighter < 15) return null
        val right = beside(mine, rival) > 0
        if (abs(angle) > 28 && straighter > 12) return slight(at, angle, name, signal)
        return Sign(at, if (right) Sign.Kind.KEEP_RIGHT else Sign.Kind.KEEP_LEFT, name, if (right) Side.RIGHT else Side.LEFT, signal = signal, wrong = rival.halves)
    }

    private fun slight(at: Float, angle: Float, name: Name, signal: Boolean) = Sign(at, if (angle > 0) Sign.Kind.SLIGHT_RIGHT else Sign.Kind.SLIGHT_LEFT, name, signal = signal)

    /** Above zero when the way to take runs to the right of the other one. */
    private fun beside(mine: Path, other: Path): Float {
        for (m in floatArrayOf(40f, 80f, 150f)) {
            val a = mine.track.at(minOf(m, mine.track.long)); val b = other.track.at(minOf(m, other.track.long)); val off = hypot(a.x - b.x, a.y - b.y)
            if (off < 3 && m < 150) continue
            val t = Math.toRadians(mine.track.at(minOf(m, mine.track.long)).heading.toDouble())
            return ((a.x - b.x) * kotlin.math.cos(t) - (a.y - b.y) * kotlin.math.sin(t)).toFloat()
        }
        return turn(other.angle, mine.angle)
    }

    private fun walk(): List<Sign> = buildList {
        for (i in 0 until halves.size - 1) {
            val h = halves[i]; val k = halves[i + 1]
            if (net.leaving(net.end(h)).size < 3) continue
            val a = turn(net.arriving(h, 15f), net.leavingAt(k, 15f))
            if (abs(a) >= 45) add(Sign(begin[i + 1], when { a > 125 -> Sign.Kind.SHARP_RIGHT; a > 0 -> Sign.Kind.RIGHT; a < -125 -> Sign.Kind.SHARP_LEFT; else -> Sign.Kind.LEFT }, nameAfter(i + 1), signal = net.signal(net.end(h))))
        }
        add(arrival())
    }

    private fun arrival(): Sign {
        val e = track.at(track.long); val dx = net.plane.x(place) - e.x; val dy = net.plane.y(place) - e.y
        val t = turn(e.heading, bearing(dx, dy))
        return Sign(track.long, Sign.Kind.ARRIVE, side = if (hypot(dx, dy) < 8 || abs(t) < 30 || abs(t) > 150) Side.NONE else if (t > 0) Side.RIGHT else Side.LEFT)
    }

    /** Two right turns within a few metres are how one goes round a dividing strip: that is one U-turn, not two turns. */
    private fun merged(all: List<Sign>): List<Sign> {
        val out = ArrayList<Sign>()
        for (s in all) {
            val l = out.lastOrNull()
            // A ramp that parts once more after a few metres: first keep to one side, then go up. The flyover itself is said only once.
            if (l != null && s.kind == l.kind && s.kind.levels && s.at - l.at < 60) out[out.size - 1] = l.copy(kind = if (l.side == Side.RIGHT) Sign.Kind.KEEP_RIGHT else Sign.Kind.KEEP_LEFT)
            else if (l != null && s.at - l.at < 35) {
                val right = setOf(Sign.Kind.RIGHT, Sign.Kind.SHARP_RIGHT); val left = setOf(Sign.Kind.LEFT, Sign.Kind.SHARP_LEFT)
                if (l.kind in right && s.kind in right || l.kind in left && s.kind in left) { val a = turn(track.at(maxOf(0f, l.at - 12)).heading, track.at(minOf(long, s.at + 12)).heading); if (abs(a) > 145) { out[out.size - 1] = l.copy(kind = Sign.Kind.U_TURN, name = s.name); continue } }
                if ((l.kind in right || l.kind in left) && s.kind == Sign.Kind.U_TURN) { out[out.size - 1] = s.copy(at = l.at); continue }
                // What follows on the other half of the road belongs to the U-turn.
                if (l.kind == Sign.Kind.U_TURN && (s.kind == Sign.Kind.U_TURN || s.kind in right || s.kind in left)) continue
                // One corner that the map draws with two bends.
                if (s.at - l.at < 15 && (l.kind in right && s.kind in right || l.kind in left && s.kind in left)) { val a = turn(track.at(maxOf(0f, l.at - 12)).heading, track.at(minOf(long, s.at + 12)).heading); out[out.size - 1] = l.copy(kind = when { a > 125 -> Sign.Kind.SHARP_RIGHT; a > 0 -> Sign.Kind.RIGHT; a < -125 -> Sign.Kind.SHARP_LEFT; else -> Sign.Kind.LEFT }, name = s.name); continue }
                // A small "keep left" right after a turn only confuses.
                if (s.kind == Sign.Kind.KEEP_LEFT || s.kind == Sign.Kind.KEEP_RIGHT) continue
            }
            out += s
        }
        return out
    }

    private companion object { const val FLYOVER = 80f; const val SOON = 300f }
}
