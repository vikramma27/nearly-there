package app.nearlythere.engine

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.hypot

/** Directions on the real roads that go into the app. */
class RealGuideTest {
    companion object {
        private val asset = File("../app/src/main/assets/guide.ntr")
        lateinit var file: NetFile
        @BeforeClass @JvmStatic fun load() { assumeTrue("the road file is not there yet", asset.exists()); val f = RandomAccessFile(asset, "r"); file = NetFile { o, n -> ByteArray(n).also { f.seek(o.toLong()); f.readFully(it) } } }
        val cities = mapOf("Chennai" to (Spot(12.80, 79.98) to Spot(13.25, 80.35)), "Coimbatore" to (Spot(10.90, 76.85) to Spot(11.12, 77.10)), "Madurai" to (Spot(9.83, 78.02) to Spot(10.02, 78.22)), "Tiruchirappalli" to (Spot(10.70, 78.60) to Spot(10.90, 78.80)), "Salem" to (Spot(11.57, 78.05) to Spot(11.75, 78.25)))
        fun net(a: Spot, b: Spot): Net { val spots = ArrayList<Spot>(); var y = a.lat; while (y <= b.lat + .05) { var x = a.lon; while (x <= b.lon + .05) { spots += Spot(y, x); x += .05 }; y += .05 }; return file.around(spots, Spot((a.lat + b.lat) / 2, (a.lon + b.lon) / 2)) }
        /** The roads around a line between two places. */
        fun between(a: Spot, b: Spot): Net { val n = (metres(a, b) / 3000).toInt() + 1; return file.around((0..n).map { Spot(a.lat + (b.lat - a.lat) * it / n, a.lon + (b.lon - a.lon) * it / n) }, a) }
    }

    /** forks.tsv was made from the raw map by a program that shares nothing with the app. At every fork both ways are driven, and the sign must say the right thing. */
    @Test fun `real flyover forks get the right sentence`() {
        var all = 0; var right = 0; var opposite = 0; var unknown = 0; var later = 0; val wrong = ArrayList<String>(); val skipped = ArrayList<String>()
        val rows = File("src/test/resources/forks.tsv").readLines().filter { !it.startsWith("#") }.map { it.split('\t') }
        for ((city, list) in rows.groupBy { it[0] }) {
            val t = System.nanoTime(); val net = cities.getValue(city).let { net(it.first, it.second) }; println("NOTE $city: ${net.roads} roads opened in ${(System.nanoTime() - t) / 1_000_000} ms")
            var good = 0; var asked = 0
            for (r in list) {
                val spot = Spot(r[1].toDouble(), r[2].toDouble()); val back = r[3].toFloat(); val x = net.plane.x(spot); val y = net.plane.y(spot)
                class Choice(val turn: Float, val up: Boolean, val down: Boolean)
                val choices = r.drop(4).map { c -> val (turn, what) = c.split(':'); fun long(k: Char, least: Int) = Regex("$k(\\d+)\\+(\\d+)").find(what)?.let { it.groupValues[1].toInt() < 280 && it.groupValues[2].toInt() >= least } == true
                Choice(turn.toFloat(), long('u', 90), long('d', 40)) }
                // Clear cases only: one goes up and another does not, and neither lies on the border of what counts.
                if (choices.size != 2 || r.drop(4).any { c -> Regex("[ud](\\d+)\\+(\\d+)").findAll(c).any { it.groupValues[1].toInt() in 280..450 || it.groupValues[2].toInt() in 20..90 } }) continue
                val (a, b) = choices; if (a.up == b.up && a.down == b.down || abs(a.turn - b.turn) > 35) continue
                val into = net.hits(x, y, Mode.CAR, 6f).map { it.half }.flatMap { listOf(it, it xor 1) }.distinct().filter { h -> net.usable(h, Mode.CAR) && hypot(net.px[net.end(h)] - x, net.py[net.end(h)] - y) < 3 && abs(turn(net.arriving(h), back)) < 25 }.minByOrNull { hypot(net.px[net.end(it)] - x, net.py[net.end(it)] - y) * 100 + abs(turn(net.arriving(it), back)) } ?: continue
                // The two roads of the fork from left to right, as in the raw map. One that the app does not have cannot be asked about.
                fun angle(h: Int): Float { val t = net.track(net.ahead(h, 80f, Mode.CAR, back)).at(60f); return turn(back, bearing(t.x - net.px[net.end(into)], t.y - net.py[net.end(into)])) }
                val roads = net.leaving(net.end(into)).filter { it != into xor 1 && net.usable(it, Mode.CAR) && abs(angle(it)) < 60 }.sortedBy(::angle)
                if (roads.size != 2) { unknown++; skipped += "$city ${r[1]},${r[2]} from ${r[3]} ${r.drop(4)}: roads at ${net.leaving(net.end(into)).filter { it != into xor 1 && net.usable(it, Mode.CAR) }.map { angle(it).toInt() }}"; continue }
                val pairs = listOf(a, b).sortedBy { it.turn }.zip(roads).let { p -> val q = listOf(p[0].first to p[1].second, p[1].first to p[0].second); listOf(p, q).map { l -> l.map { (c, h) -> c to along(net, h, c.up, c.down, back) } }.firstOrNull { l -> l.all { it.second != null } } }
                if (pairs == null) { unknown++; skipped += "$city ${r[1]},${r[2]} from ${r[3]} ${r.drop(4)}: no such way"; continue }
                // A lay-by leaves the road and comes back to it before the flyover begins. The real fork comes later and has its own line in the file.
                val ways = pairs.map { it.second!! }; val before = ways.map { w -> w.takeWhile { net.level(it) == 0 } }
                if (before[0].map(net::end).any { it in before[1].map(net::end) }) { later++; continue }
                for ((mine, other) in listOf(a to b, b to a)) {
                    val halves = listOf(into) + pairs.first { it.first === mine }.second!!; val w = Way(net, Mode.CAR, halves, 0f, net.length(halves.last()), spot)
                    val from = w.signs.indexOfFirst { abs(it.at - net.length(into)) < 2 && it.kind != Sign.Kind.ARRIVE }; val here = w.signs.getOrNull(from)
                    // "Keep left", and the flyover right after it, is as good.
                    val sign = here?.let { h -> if (h.kind == Sign.Kind.KEEP_LEFT || h.kind == Sign.Kind.KEEP_RIGHT) w.signs.getOrNull(from + 1)?.takeIf { it.kind.levels && it.at - h.at < 60 } ?: h else h }
                    val want = when { mine.up && !other.up -> Sign.Kind.UP; other.up && !mine.up -> Sign.Kind.BELOW; mine.down && !other.down -> Sign.Kind.DOWN; else -> Sign.Kind.OVER }
                    // One goes down and the other up: "take the underpass" is as right as "stay below the flyover".
                    asked++; if (sign?.kind == want || mine.down && other.up && sign?.kind == Sign.Kind.DOWN) good++ else { wrong += "$city ${r[1]},${r[2]} from ${r[3]} ${r.drop(4)}: $want, but got ${sign?.kind}"; if (setOf(sign?.kind, want).let { it == setOf(Sign.Kind.UP, Sign.Kind.BELOW) || it == setOf(Sign.Kind.DOWN, Sign.Kind.OVER) }) opposite++ }
                }
            }
            println("NOTE $city: $good of $asked right"); all += asked; right += good
        }
        println("NOTE all: $right of $all right, $opposite say the opposite, $unknown forks are not in the app's roads, $later part later"); wrong.take(40).forEach { println("NOTE $it") }; skipped.forEach { println("NOTE skipped $it") }
        assertTrue("enough forks: $all", all > 250); assertEquals("never the opposite", 0, opposite); assertTrue("$right of $all", right >= all * .97)
    }

    /** The straightest way that begins with this road and goes up, down or neither, as the raw map says. */
    private fun along(net: Net, first: Int, up: Boolean, down: Boolean, back: Float): List<Int>? {
        var tries = 0
        fun fits(l: List<Int>): Boolean { var m = 0f; var above = 0f; var below = 0f; for (h in l) { if (m < 300 && net.level(h) > 0 || above > 0 && net.level(h) > 0) above += net.length(h); if (m < 300 && net.level(h) < 0) below += net.length(h); m += net.length(h) }; val top = net.level(l.last()) > 0 && above > 0 && net.leaving(net.end(l.last())).any { it != l.last() xor 1 && net.level(it) > 0 }; return (above >= 80 || top) == up && below >= 25 == down }
        fun go(l: List<Int>, m: Float): List<Int>? {
            if (tries++ > 400) return null
            val h = l.last(); val from = net.arriving(h, 15f)
            // After a few crooked metres the direction before them counts as well.
            val old = (if (l.size > 1) net.arriving(l[l.size - 2], 15f) else back).takeIf { net.length(h) < 15 && abs(turn(it, from)) < 65 } ?: from
            fun bend(k: Int) = net.leavingAt(k, 15f).let { minOf(abs(turn(from, it)), abs(turn(old, it))) }
            val next = if (m >= 460 || l.size > 60) emptyList() else net.leaving(net.end(h)).filter { it != h xor 1 && it !in l && net.allowed(h, it, Mode.CAR) && bend(it) <= 50 }.sortedBy(::bend)
            if (next.isEmpty()) return l.takeIf(::fits)
            for (k in next) go(l + k, m + net.length(k))?.let { return it }
            return null
        }
        return go(listOf(first), net.length(first))
    }

    private val central = Spot(13.0825, 80.2750); private val airport = Spot(12.9820, 80.1640); private val koyambedu = Spot(13.0690, 80.2050); private val guindy = Spot(13.0085, 80.2125); private val tambaram = Spot(12.9250, 80.1180)

    @Test fun `ways through Chennai are quick to find, sensible and without gaps`() {
        for ((a, b) in listOf(central to airport, airport to koyambedu, koyambedu to guindy, guindy to central, tambaram to central, Spot(11.0168, 76.9558) to Spot(11.0300, 77.0390), Spot(9.9195, 78.1105) to Spot(9.9252, 78.1198))) for (m in listOf(Mode.CAR, Mode.TWO_WHEELER, Mode.WALK)) {
            val t0 = System.nanoTime(); val net = between(a, b); val t1 = System.nanoTime(); val goal = net.goal(b, m)!!; val t2 = System.nanoTime(); val w = goal.way(a)!!; val t3 = System.nanoTime()
            println("NOTE $m ${(metres(a, b) / 1000).toInt()} km: open ${(t1 - t0) / 1_000_000} ms, goal ${(t2 - t1) / 1_000_000} ms, way ${(t3 - t2) / 1_000_000} ms, ${w.long.toInt()} m, ${(w.seconds / 60).toInt()} min, ${w.signs.size} signs, ${w.stretches.size} flyovers")
            assertTrue("detour", w.long < 2.2 * metres(a, b) + 800); for (i in 1 until w.halves.size) { assertEquals(net.end(w.halves[i - 1]), net.start(w.halves[i])); assertTrue(net.allowed(w.halves[i - 1], w.halves[i], m)) }
            if (m == Mode.CAR) w.signs.forEach { println("     ${it.at.toInt()} m ${it.kind} ${if (it.side == Side.NONE) "" else it.side} ${it.name.latin.ifEmpty { it.name.number }} ${it.flyover}") }
            assertTrue("a sign every ${w.long / w.signs.size} m is too many", m != Mode.CAR || w.long / w.signs.size > 250)
        }
    }

    /** The test phones of GitHub always say "north". On Anna Flyover, where the way bends to the south, this once sent everybody back. */
    @Test fun `no false alarms when the phone's direction is stuck`() {
        for (trip in listOf(Spot(13.0585, 80.2565) to Spot(13.0365, 80.2440), central to airport)) for (stuck in listOf(0f, 135f)) {
            val net = between(trip.first, trip.second); val w = net.goal(trip.second, Mode.CAR)!!.way(trip.first)!!; val d = Drive(net.goal(trip.second, Mode.CAR)!!, w); var m = 0f; var time = 0L; val news = ArrayList<Int>()
            while (m < w.long - 30) {
                val p = w.track.at(m); time += 1300; for (k in 1..5) d.air.take(1008f - p.z * .12f, time - 1300 + k * 260L)
                if (d.take(Fix(net.plane.spot(p.x, p.y), 5f, time, speed = 13f, heading = stuck)) == Drive.News.NEW_WAY) news += m.toInt()
                m += 17f
            }
            assertTrue("$stuck: new ways at $news of ${w.long}", news.isEmpty())
        }
    }

    /** The same drive with the errors that a phone in a city really has. The driver keeps to the way, so any "new way" is a false alarm. */
    @Test fun `no false alarms on long drives with bad positions`() {
        var alarms = 0; var kilometres = 0.0; var levels = 0; var known = 0
        for ((n, trip) in listOf(central to airport, airport to koyambedu, koyambedu to tambaram, tambaram to central, guindy to koyambedu, Spot(13.0585, 80.2565) to Spot(13.0365, 80.2440)).withIndex()) for (error in listOf(5f, 10f, 15f)) {
            val net = between(trip.first, trip.second); val goal = net.goal(trip.second, Mode.CAR)!!; val w = goal.way(trip.first)!!; val d = Drive(goal, w); val r = java.util.Random(n * 100L + error.toInt())
            // Errors do not jump about, they wander.
            var ex = 0.0; var ey = 0.0; var m = 0f; var time = 0L; val here = ArrayList<String>()
            while (m < w.long - 30) {
                val p = w.track.at(m); ex = ex * .93 + r.nextGaussian() * error * .26; ey = ey * .93 + r.nextGaussian() * error * .26; time += 1000
                for (k in 1..4) d.air.take(1008f - p.z / 8.6f + r.nextGaussian().toFloat() * .03f, time - 1000 + k * 250L)
                if (d.take(Fix(net.plane.spot(p.x + ex.toFloat(), p.y + ey.toFloat()), error, time, speed = 11f, heading = ((p.heading + r.nextGaussian() * 8 + 360) % 360).toFloat())) == Drive.News.NEW_WAY) { alarms++; here += "${m.toInt()} m, off ${hypot(ex, ey).toInt()} m at ${net.plane.spot(p.x, p.y)}"; if (d.way !== w) break }
                d.now().on?.let { s -> levels++; if (s.level > 0 == p.z > 0 || abs(p.z) < 1) known++ }
                m += 11f
            }
            kilometres += m / 1000; println("NOTE trip $n, error $error m: $here")
        }
        println("NOTE $alarms false alarms on ${kilometres.toInt()} km; level said $levels times, right $known times")
        assertTrue("$alarms false alarms on ${kilometres.toInt()} km", alarms <= kilometres / 60); assertTrue("$known of $levels", known >= levels * .995)
    }
}
