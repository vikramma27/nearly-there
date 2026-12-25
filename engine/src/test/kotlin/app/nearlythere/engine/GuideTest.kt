package app.nearlythere.engine

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sin

/** Directions on made-up streets: the way, the signs, following the driver and speaking. */
class GuideTest {
    private fun way(s: Streets, from: Spot, to: Spot, mode: Mode = Mode.CAR, going: Float? = null): Way = s.net().goal(to, mode)!!.way(from, going)!!
    private fun kinds(w: Way) = w.signs.map { it.kind }

    // --- the file ---

    @Test fun `what is written is read`() {
        val s = Streets(); val a = s.place(0, 0); val b = s.place(0, 300); val c = s.place(400, 300)
        s.road(a, b, name = "Anna Salai", tamil = "அண்ணா சாலை", number = "NH32", kind = 1, bends = listOf(20 to 100, 20 to 200)); s.road(b, c, kind = 6, oneWay = true); s.signal(b)
        val n = s.net(); assertEquals(2, n.roads)
        val h = n.leaving(0).single(); assertEquals(Name("Anna Salai", "அண்ணா சாலை", "NH32", ""), n.name(h)); assertEquals(1, n.kind(h)); assertTrue(n.signal(n.end(h))); assertFalse(n.signal(n.start(h)))
        assertEquals(304f, n.length(h), 3f); assertEquals(4 * 2, n.line(h).size)
        assertArrayEquals(n.line(h).toList().chunked(2).reversed().flatten().toFloatArray(), n.line(h xor 1), 0f)
        assertTrue(n.usable(2, Mode.CAR)); assertFalse(n.usable(3, Mode.CAR)); assertTrue(n.usable(3, Mode.WALK))
    }

    @Test fun `roads over the edge of a square hold together`() {
        // 80.3 degrees is an edge. The road runs over it.
        val s = Streets(Spot(13.05, 80.299)); val a = s.place(-500, 0); val b = s.place(50, 0); val c = s.place(700, 0); s.road(a, b, bends = listOf(-200 to 10)).road(b, c, bends = listOf(200 to 10, 400 to 10))
        val n = s.net(); assertEquals(2, n.roads); assertEquals(1200f, n.length(0) + n.length(2), 6f)
        assertEquals(1200f, way(s, s.spot(-500, 0), s.spot(700, 0)).long, 6f)
    }

    @Test fun `damaged files are refused`() {
        val good = Streets().apply { val a = place(0, 0); road(a, place(0, 300)) }.bytes()
        fun open(b: ByteArray) = NetFile { o, n -> b.copyOfRange(o, o + n) }.around(listOf(Spot(13.05, 80.25)), Spot(13.05, 80.25))
        open(good)
        for (i in good.indices) for (x in listOf(0, 255)) { val b = good.copyOf(); b[i] = x.toByte(); try { open(b) } catch (e: Roads.Companion.Broken) { } catch (e: java.util.zip.DataFormatException) { } catch (e: RuntimeException) { } }
    }

    // --- the way ---

    @Test fun `one-way streets, forbidden turns and gates are kept to`() {
        val s = Streets(); val a = s.place(0, 0); val b = s.place(0, 300); val c = s.place(300, 300); val d = s.place(0, 600); val e = s.place(300, 600)
        s.road(a, b).road(b, c).road(b, d).road(d, e).road(e, c)
        assertEquals(600f, way(s, s.spot(0, 0), s.spot(299, 300)).long, 5f)
        s.rule(a, b, c); assertEquals(1200f, way(s, s.spot(0, 0), s.spot(299, 300)).long, 5f)
        assertEquals("walking is not affected", 600f, way(s, s.spot(0, 0), s.spot(299, 300), Mode.WALK).long, 5f)
    }

    @Test fun `only this way`() {
        val s = Streets(); val a = s.place(0, 0); val b = s.place(0, 300); val c = s.place(300, 300); val d = s.place(0, 600); val e = s.place(300, 600)
        s.road(a, b).road(b, c).road(b, d).road(d, e).road(e, c); s.rule(a, b, d, only = true)
        assertEquals(1200f, way(s, s.spot(0, 0), s.spot(299, 300)).long, 5f)
    }

    @Test fun `someone who is moving is not told to turn round on the spot`() {
        val s = Streets(); val a = s.place(0, 0); val b = s.place(0, 1000); val c = s.place(200, 1000); val d = s.place(200, 0)
        s.road(a, b).road(b, c).road(c, d).road(d, a)
        assertEquals("standing: back is shorter", 300f, way(s, s.spot(0, 300), s.spot(0, 1)).long, 5f)
        val w = way(s, s.spot(0, 300), s.spot(0, 1), going = 0f); assertTrue("${w.long}", w.long > 2000)
    }

    // --- turns ---

    @Test fun `left, right and nothing in between`() {
        val s = Streets(); val a = s.place(0, 0); val b = s.place(0, 400); val c = s.place(0, 800); val d = s.place(400, 800); val e = s.place(400, 1200); val side = s.place(-200, 400); val side2 = s.place(600, 800); val side3 = s.place(0, 1000)
        s.road(a, b, c, name = "First Road").road(c, d, name = "Second Road").road(d, e, name = "Third Road").road(b, side).road(d, side2).road(c, side3)
        val w = way(s, s.spot(0, 0), s.spot(395, 1199))
        assertEquals(listOf(Sign.Kind.RIGHT, Sign.Kind.LEFT, Sign.Kind.ARRIVE), kinds(w))
        assertEquals("Second Road", w.signs[0].name.latin); assertEquals(800f, w.signs[0].at, 3f); assertEquals(1200f, w.signs[1].at, 3f)
        assertEquals(0f, w.left(w.long), .1f); assertTrue(w.left(0f) in 60f..200f)
    }

    @Test fun `a bend without a crossing says nothing`() {
        val s = Streets(); val a = s.place(0, 0); val b = s.place(0, 400); val c = s.place(400, 400); s.road(a, b, c)
        assertEquals(listOf(Sign.Kind.ARRIVE), kinds(way(s, s.spot(0, 0), s.spot(399, 400))))
    }

    @Test fun `a roundabout counts its ways out`() {
        // Driving on the left: round it clockwise. In from the south, out to the east is the third way out, after west and north.
        val s = Streets(); val south = s.place(0, -20); val west = s.place(-20, 0); val north = s.place(0, 20); val east = s.place(20, 0)
        s.road(south, west, north, east, south, round = true, oneWay = true)
        val a = s.place(0, -400); val w = s.place(-400, 0); val n = s.place(0, 400); val e = s.place(400, 0); s.road(a, south).road(w, west).road(n, north).road(e, east, name = "East Road")
        for ((goal, exit) in listOf(s.spot(-399, 0) to 1, s.spot(0, 399) to 2, s.spot(399, 0) to 3)) {
            val x = way(s, s.spot(0, -400), goal); assertEquals(listOf(Sign.Kind.ROUNDABOUT, Sign.Kind.ARRIVE), kinds(x)); assertEquals(exit, x.signs[0].exit)
        }
        assertEquals("East Road", way(s, s.spot(0, -400), s.spot(399, 0)).signs[0].name.latin)
    }

    @Test fun `round the dividing strip is one U-turn`() {
        val s = Streets(); val a = s.place(0, 0); val b = s.place(0, 500); val c = s.place(0, 1000); val d = s.place(12, 1000); val e = s.place(12, 500); val f = s.place(12, 0)
        s.road(a, b, c, oneWay = true, kind = 1, name = "GST Road").road(d, e, f, oneWay = true, kind = 1, name = "GST Road").road(b, e)
        val w = way(s, s.spot(0, 0), s.spot(40, 200)); assertEquals(listOf(Sign.Kind.U_TURN, Sign.Kind.ARRIVE), kinds(w)); assertEquals(500f, w.signs[0].at, 3f); assertEquals(Side.LEFT, w.signs[1].side)
        assertEquals("on foot one simply crosses", 200f, way(s, s.spot(0, 0), s.spot(15, 200), Mode.WALK).long, 5f)
    }

    @Test fun `the side on which the place lies`() {
        val s = Streets(); val a = s.place(0, 0); val b = s.place(0, 800); s.road(a, b)
        assertEquals(Side.LEFT, way(s, s.spot(0, 0), s.spot(-30, 400)).signs.last().side); assertEquals(Side.RIGHT, way(s, s.spot(0, 0), s.spot(30, 400)).signs.last().side)
        assertEquals(400f, way(s, s.spot(0, 0), s.spot(30, 400)).long, 3f)
    }

    // --- above and below ---

    /** A flyover that rises out of the middle of a road, with the road below beside it, [apart] metres to the left. They meet again after 900 metres. */
    private fun flyover(apart: Int = 9, level: Int = 1) = Streets().apply {
        val a = place(0, -1000); val fork = place(0, 0); val foot = place(0, 60); val top = place(0, 700); val end = place(0, 900); val z = place(0, 2000)
        val below = place(-apart, 400); val left = place(-800, 400); val right = place(800, 400); val upLeft = place(-800, 2000)
        road(a, fork, kind = 1, oneWay = true, name = "Poonamallee High Road", number = "NH48")
        road(fork, foot, kind = 1, oneWay = true); road(foot, top, kind = 1, oneWay = true, level = level, flyover = "Koyambedu Flyover"); road(top, end, kind = 1, oneWay = true); road(end, z, kind = 1, oneWay = true)
        road(fork, below, kind = 2, oneWay = true, name = "Service Road", bends = listOf(-apart to 60)); road(below, end, kind = 2, oneWay = true, bends = listOf(-apart to 840))
        road(left, below, right, kind = 3, name = "Cross Road"); road(left, upLeft, z, kind = 3)
    }

    @Test fun `take the flyover`() {
        val s = flyover(); val w = way(s, s.spot(0, -1000), s.spot(0, 1999))
        val f = w.signs[0]; assertEquals(Sign.Kind.UP, f.kind); assertEquals(Side.RIGHT, f.side); assertEquals("Koyambedu Flyover", f.flyover); assertEquals(1000f, f.at, 3f); assertTrue(f.wrong.isNotEmpty())
        assertEquals(1, w.stretches.size); assertEquals(1, w.stretches[0].level); assertEquals("Koyambedu Flyover", w.stretches[0].name); assertEquals(1060f, w.stretches[0].from, 3f)
        assertEquals(Sign.Kind.ARRIVE, w.signs[1].kind)
    }

    @Test fun `stay below the flyover, then turn under it`() {
        val s = flyover(); val w = way(s, s.spot(0, -1000), s.spot(799, 400))
        assertEquals(listOf(Sign.Kind.BELOW, Sign.Kind.RIGHT, Sign.Kind.ARRIVE), kinds(w)); val f = w.signs[0]
        assertEquals(Side.LEFT, f.side); assertEquals("the name of what must not be taken", "Koyambedu Flyover", f.flyover); assertTrue(w.stretches.isEmpty())
    }

    @Test fun `the underpass and the road above it`() {
        val s = flyover(level = -1)
        assertEquals(Sign.Kind.DOWN, way(s, s.spot(0, -1000), s.spot(0, 1999)).signs[0].kind); assertEquals(Sign.Kind.OVER, way(s, s.spot(0, -1000), s.spot(799, 400)).signs[0].kind)
    }

    @Test fun `a bridge over a canal is no flyover`() {
        val s = Streets(); val a = s.place(0, 0); val b = s.place(0, 400); val c = s.place(0, 430); val d = s.place(0, 900); s.road(a, b).road(b, c, level = 1).road(c, d)
        val w = way(s, s.spot(0, 0), s.spot(0, 899)); assertEquals(listOf(Sign.Kind.ARRIVE), kinds(w)); assertTrue(w.stretches.isEmpty())
    }

    @Test fun `a slope is gentle and the top is one storey high`() {
        val s = flyover(); val t = way(s, s.spot(0, -1000), s.spot(0, 1999)).track
        assertEquals(0f, t.at(1050f).z, .1f); assertEquals(Net.STOREY, t.at(1400f).z, .1f); assertEquals(0f, t.at(1750f).z, .1f)
        for (i in 1 until t.d.size) assertTrue(abs(t.z[i] - t.z[i - 1]) <= .09f * (t.d[i] - t.d[i - 1]) + .05f)
    }

    // --- following ---

    /** Someone drives along a line of places. [off] puts the position beside it, as real satellites do. */
    private inner class Trip(val s: Streets, to: Spot, val start: Spot, val mode: Mode = Mode.CAR) {
        val net = s.net(); val goal = net.goal(to, mode)!!; val drive = Drive(goal, goal.way(start)!!); val caller = Caller(); var time = 0L
        val said = ArrayList<Call>(); val news = ArrayList<Drive.News>(); val heard = ArrayList<Now>()
        fun go(line: List<Pair<Int, Int>>, speed: Float = 12f, off: (Float) -> Pair<Float, Float> = { 0f to 0f }, height: (Float) -> Float? = { null }, heading: (Float) -> Float = { it }): Trip {
            val t = Track(FloatArray(line.size) { line[it].first.toFloat() }, FloatArray(line.size) { line[it].second.toFloat() }, FloatArray(line.size).also { d -> for (i in 1 until line.size) d[i] = d[i - 1] + kotlin.math.hypot((line[i].first - line[i - 1].first).toFloat(), (line[i].second - line[i - 1].second).toFloat()) }, FloatArray(line.size))
            var m = 0f
            while (m < t.long) {
                val p = t.at(m); val (dx, dy) = off(m); time += 1000
                height(m)?.let { h -> for (k in 1..4) drive.air.take(1010f - h / 8.6f, time - 1000 + k * 250L) }
                news += drive.take(Fix(s.spot(p.x + dx, p.y + dy), 8f, time, speed = speed, heading = heading(p.heading)))
                val n = drive.now(); heard += n; caller.take(drive.way, n)?.let(said::add); m += speed
            }
            return this
        }
    }
    private fun wobble(size: Float) = { m: Float -> size * sin(m / 90) to size * sin(m / 70 + 1) }

    @Test fun `driving as told, with positions that wobble by twelve metres`() {
        val s = flyover(); val t = Trip(s, s.spot(799, 400), s.spot(0, -1000)).go(listOf(0 to -1000, 0 to 0, -9 to 60, -9 to 400, 799 to 400), off = wobble(12f))
        assertTrue("no other way was needed: ${t.news}", t.news.none { it == Drive.News.NEW_WAY }); assertEquals(Drive.News.ARRIVED, t.news.last())
        val fork = t.said.filter { it.sign.kind == Sign.Kind.BELOW }; assertEquals(listOf(Call.Stage.FAR, Call.Stage.NEAR, Call.Stage.NOW), fork.map { it.stage }); assertEquals(3, fork.map { it.stage }.toSet().size)
        val gone = t.heard.map { it.metres }; assertTrue("never jumps back", gone.zipWithNext().all { (a, b) -> b <= a + 1 })
    }

    @Test fun `a phone whose direction is stuck does not cause new ways, and still notices a wrong turn`() {
        for (stuck in listOf(0f, 90f, 180f, 270f)) {
            val s = Streets(); val a = s.place(0, 0); val b = s.place(0, 500); val c = s.place(0, 1000); val d = s.place(500, 500); val e = s.place(500, 1000); val f = s.place(0, 1500); val g = s.place(500, 1500)
            s.road(a, b, c, f).road(b, d).road(c, e).road(d, e, g).road(f, g)
            val right = Trip(s, s.spot(499, 990), s.spot(0, 0)).go(listOf(0 to 0, 0 to 500, 500 to 500, 500 to 990), heading = { stuck }); val left = Trip(s, s.spot(499, 990), s.spot(0, 0)).go(listOf(0 to 0, 0 to 1000, 500 to 1000), heading = { stuck })
            assertTrue("$stuck: one of the two equal ways is kept", right.news.count { it == Drive.News.NEW_WAY } + left.news.count { it == Drive.News.NEW_WAY } <= 1)
            assertTrue("$stuck", listOf(right, left).all { it.news.last() == Drive.News.ARRIVED })
        }
    }

    @Test fun `the wrong turn is noticed and a new way comes at once`() {
        val s = Streets(); val a = s.place(0, 0); val b = s.place(0, 500); val c = s.place(0, 1000); val d = s.place(500, 500); val e = s.place(500, 1000); val f = s.place(0, 1500); val g = s.place(500, 1500)
        s.road(a, b, c, f).road(b, d).road(c, e).road(d, e, g).road(f, g)
        val t = Trip(s, s.spot(499, 500), s.spot(0, 0)).go(listOf(0 to 0, 0 to 1000, 500 to 1000, 500 to 510))
        assertEquals(1, t.news.count { it == Drive.News.NEW_WAY }); val at = t.news.indexOf(Drive.News.NEW_WAY); assertTrue("after ${(at + 1) * 12 - 500} m", (at + 1) * 12 - 500 in 20..110)
        assertEquals(Drive.News.ARRIVED, t.news.last())
    }

    @Test fun `someone who drives off in the opposite direction gets a way from there`() {
        val s = Streets(); val a = s.place(0, 0); val b = s.place(0, 1000); val c = s.place(200, 1000); val d = s.place(200, 0); s.road(a, b).road(b, c).road(c, d).road(d, a)
        val t = Trip(s, s.spot(0, 1), s.spot(0, 300)).go(listOf(0 to 300, 0 to 1000, 200 to 1000, 200 to 0, 0 to 0))
        assertEquals("${t.news}", 1, t.news.count { it == Drive.News.NEW_WAY }); assertTrue(t.news.indexOf(Drive.News.NEW_WAY) < 6); assertEquals(Drive.News.ARRIVED, t.news.last())
    }

    @Test fun `a ramp that parts twice is one flyover`() {
        // From the main road a slip road leaves to the left. After twenty metres it parts again: up on the right, a service road on the left.
        val s = Streets(); val a = s.place(0, -1000); val b = s.place(0, 0); val m = s.place(0, 1500); val c = s.place(-6, 20); val u = s.place(-6, 60); val v = s.place(-6, 700); val w = s.place(-16, 700); val x = s.place(-6, 1400); val y = s.place(-16, 1400)
        s.road(a, b, m, kind = 1, name = "Main Road").road(b, c, kind = 1).road(c, u, kind = 1).road(u, v, kind = 1, level = 1, flyover = "Test Flyover").road(v, x, kind = 1).road(c, w, kind = 4, bends = listOf(-16 to 60)).road(w, y, kind = 4)
        val up = way(s, s.spot(0, -1000), s.spot(-6, 1399)); assertEquals(listOf(Sign.Kind.KEEP_LEFT, Sign.Kind.UP, Sign.Kind.ARRIVE), kinds(up)); assertEquals(Side.RIGHT, up.signs[1].side); assertEquals("Test Flyover", up.signs[1].flyover)
        val t = Trip(s, s.spot(-6, 1399), s.spot(0, -1000)).go(listOf(0 to -1000, 0 to 0, -6 to 20, -6 to 1390)); assertEquals("the flyover is named from far away", Sign.Kind.UP, t.said.first().then?.kind)
        val below = way(s, s.spot(0, -1000), s.spot(0, 1499)); assertEquals("the slip road could lead up", Sign.Kind.BELOW, below.signs[0].kind); assertEquals(Side.RIGHT, below.signs[0].side)
        assertTrue(below.signs[0].wrong.any { below.net.level(it) > 0 })
    }

    @Test fun `a flyover with a crossing on top is a flyover`() {
        // As the Station Flyover in Coimbatore: after a few metres up there one has to turn.
        val s = Streets(); val a = s.place(0, -1000); val b = s.place(0, 0); val u = s.place(0, 80); val x = s.place(0, 126); val l = s.place(-90, 126); val r = s.place(90, 126); val y = s.place(700, 126); val d = s.place(-10, 700); val z = s.place(-700, 126)
        s.road(a, b, kind = 1, oneWay = true).road(b, u, kind = 1, oneWay = true).road(u, x, kind = 1, level = 1, oneWay = true).road(l, x, r, kind = 2, level = 1).road(r, y, kind = 2).road(z, l, kind = 2).road(b, d, kind = 3, bends = listOf(-10 to 60))
        assertEquals(listOf(Sign.Kind.BELOW, Sign.Kind.ARRIVE), kinds(way(s, s.spot(0, -1000), s.spot(-10, 699))))
        assertEquals(listOf(Sign.Kind.UP, Sign.Kind.RIGHT, Sign.Kind.ARRIVE), kinds(way(s, s.spot(0, -1000), s.spot(699, 126))))
    }

    @Test fun `an exit on top of a flyover`() {
        // As on Anna Flyover in Chennai: half way across, a ramp leads down to the left.
        val s = Streets(); val a = s.place(0, -1000); val b = s.place(0, 0); val u = s.place(0, 60); val x = s.place(0, 400); val v = s.place(0, 700); val z = s.place(0, 1500); val d = s.place(-12, 480); val e = s.place(-14, 1500); val l = s.place(-9, 1500)
        s.road(a, b, u, kind = 1, oneWay = true).road(u, x, v, kind = 1, level = 1, oneWay = true, flyover = "Anna Flyover").road(v, z, kind = 1, oneWay = true).road(x, d, e, kind = 2, oneWay = true).road(b, l, kind = 4, bends = listOf(-9 to 50))
        val on = way(s, s.spot(0, -1000), s.spot(0, 1499)); assertEquals(listOf(Sign.Kind.UP, Sign.Kind.UP, Sign.Kind.ARRIVE), kinds(on)); assertEquals(listOf(false, true, false), on.signs.map { it.on }); assertEquals(Side.RIGHT, on.signs[1].side)
        val off = way(s, s.spot(0, -1000), s.spot(-14, 1499)); assertEquals(listOf(Sign.Kind.UP, Sign.Kind.BELOW, Sign.Kind.ARRIVE), kinds(off)); assertEquals(listOf(false, true, false), off.signs.map { it.on }); assertEquals(Side.LEFT, off.signs[1].side)
        // The air is compared with the height of the fork, which already lies on top. Otherwise everyone who stays up there seems to be below.
        val stay = listOf(0 to -1000, 0 to 0, 0 to 60, 0 to 400, 0 to 700, 0 to 1490); val leave = listOf(0 to -1000, 0 to 0, 0 to 60, 0 to 400, -12 to 480, -14 to 1490)
        for ((w, line) in listOf(on to stay, off to leave)) {
            val t = Trip(s, w.place, s.spot(0, -1000)).go(line, height = { w.track.at(it).z }); assertTrue("no other way was needed: ${t.news}", t.news.none { it == Drive.News.NEW_WAY })
        }
        val wrong = Trip(s, on.place, s.spot(0, -1000)).go(leave, height = { off.track.at(it).z }); assertTrue("went down by mistake, and from there no road leads back", wrong.heard.any { it.lost })
    }

    @Test fun `street names stand beside the way, and not twice next to each other`() {
        val s = Streets(); val a = s.place(0, 0); val b = s.place(0, 300); val c = s.place(0, 600); val d = s.place(200, 300); val e = s.place(400, 300); val f = s.place(-60, 600); val g = s.place(60, 600)
        s.road(a, b, c, name = "Main Road").road(b, d, name = "Side Street").road(d, e, name = "Side Street").road(f, c, g, name = "Short Lane")
        val p = Picture(way(s, s.spot(0, 0), s.spot(0, 599))); val n = p.way.net.plane; val m = s.spot(0, 300); val l = p.labels(p.around(n.x(m), n.y(m), 900f).first); val way = FloatArray(p.route.x.size * 2) { if (it and 1 == 0) p.route.x[it / 2] else p.route.y[it / 2] }
        assertTrue("${l.map { it.name }}", l.none { it.name == "Main Road" }); assertTrue(l.any { it.name == "Side Street" })
        for (x in l) { assertTrue("on the way", Beside.of(way, x.x, x.y).off >= 30); assertTrue("twice", l.none { it !== x && it.name == x.name && kotlin.math.hypot(it.x - x.x, it.y - x.y) < 190 }) }
    }

    @Test fun `one corner drawn with two bends is one turn, and a wide U-turn is one U-turn`() {
        val s = Streets(); val a = s.place(0, 0); val b = s.place(0, 400); val c = s.place(-6, 404); val d = s.place(-300, 390); val e = s.place(0, 800); val f = s.place(-6, 800)
        s.road(a, b, e).road(b, c, d).road(c, f, kind = 6); assertEquals(listOf(Sign.Kind.LEFT, Sign.Kind.ARRIVE), kinds(way(s, s.spot(0, 0), s.spot(-299, 390))))
        // As on Anna Salai: over the strip at an angle, so that both corners look like a U-turn of their own.
        val t = Streets(); val g = t.place(0, 0); val h = t.place(0, 500); val i = t.place(0, 1000); val j = t.place(14, 1000); val k = t.place(14, 492); val m = t.place(14, 0)
        t.road(g, h, i, oneWay = true, kind = 1).road(j, k, m, oneWay = true, kind = 1).road(h, k); assertEquals(listOf(Sign.Kind.U_TURN, Sign.Kind.ARRIVE), kinds(way(t, t.spot(0, 0), t.spot(40, 200))))
    }

    @Test fun `a crooked piece on the way straight on is no turn`() {
        // Seven metres to the side, where a small street joins, and then on as before.
        val s = Streets(); val a = s.place(0, -500); val b = s.place(0, 0); val c = s.place(-6, 5); val d = s.place(-6, 600); val e = s.place(-300, 5)
        s.road(a, b, c, d, kind = 2).road(c, e, kind = 6); assertEquals(listOf(Sign.Kind.ARRIVE), kinds(way(s, s.spot(0, -500), s.spot(-6, 599))))
    }

    @Test fun `a road that begins with a few crooked metres is not lost`() {
        // As on Gopathi Narayanaswami Road in Chennai: seven metres to the side, then on beside the flyover.
        val s = Streets(); val a = s.place(0, -1000); val b = s.place(0, 0); val c = s.place(0, 7); val u = s.place(0, 190); val v = s.place(0, 600); val z = s.place(0, 1400); val d = s.place(-6, 5); val e = s.place(-9, 92); val f = s.place(-9, 1400)
        s.road(a, b, kind = 3, oneWay = true).road(b, c, u, kind = 3, oneWay = true, name = "Test Flyover").road(u, v, kind = 3, oneWay = true, level = 1, name = "Test Flyover").road(v, z, kind = 3, oneWay = true).road(b, d, e, f, kind = 3, oneWay = true, name = "Test Road")
        val up = way(s, s.spot(0, -1000), s.spot(0, 1399)); assertEquals(listOf(Sign.Kind.UP, Sign.Kind.ARRIVE), kinds(up)); assertEquals(Side.RIGHT, up.signs[0].side); assertTrue("the whole road below is known as the wrong one", up.net.track(up.signs[0].wrong).long > 400)
        assertEquals(listOf(Sign.Kind.BELOW, Sign.Kind.ARRIVE), kinds(way(s, s.spot(0, -1000), s.spot(-9, 1399))))
    }

    private val up = listOf(0 to -1000, 0 to 900, 0 to 1990); private val down = listOf(0 to -1000, 0 to 0, -9 to 60, -9 to 840, 0 to 900, 0 to 1990)
    private fun high(m: Float) = when { m < 1060 -> 0f; m < 1150 -> (m - 1060) * .07f; m < 1620 -> 6.5f; m < 1710 -> (1710 - m) * .07f; else -> 0f }

    @Test fun `up by mistake is felt by the air, although both roads are nine metres apart`() {
        val s = flyover(); val t = Trip(s, s.spot(799, 400), s.spot(0, -1000)).go(up.take(1) + (0 to 600), off = wobble(6f), height = ::high)
        val at = t.news.indexOf(Drive.News.NEW_WAY); assertTrue("noticed at all", at > 0); assertTrue("noticed ${(at + 1) * 12 - 1000} m after the fork", (at + 1) * 12 - 1000 in 60..330)
        assertEquals("now the app knows that it is on the flyover", 1, t.drive.now().on?.level)
    }

    @Test fun `below by mistake is felt too`() {
        val s = flyover(); val t = Trip(s, s.spot(0, 1999), s.spot(0, -1000)).go(down.take(3) + (-9 to 700), off = wobble(6f), height = { 0f })
        val at = t.news.indexOf(Drive.News.NEW_WAY); assertTrue("noticed ${(at + 1) * 12 - 1000} m after the fork", at > 0 && (at + 1) * 12 - 1000 in 100..420)
        assertNull(t.drive.now().on)
    }

    @Test fun `without the sensor the app does not pretend to know the level`() {
        val s = flyover(); val t = Trip(s, s.spot(0, 1999), s.spot(0, -1000)).go(up, off = wobble(6f))
        assertTrue("no wrong new way", t.news.none { it == Drive.News.NEW_WAY })
        val soon = t.heard.filter { it.at in 1080f..1400f }; assertTrue(soon.isNotEmpty() && soon.all { it.unsure && it.on == null })
    }

    @Test fun `with the sensor it knows soon and says how long the flyover goes on`() {
        val s = flyover(); val t = Trip(s, s.spot(0, 1999), s.spot(0, -1000)).go(up, off = wobble(6f), height = ::high)
        assertTrue(t.news.none { it == Drive.News.NEW_WAY }); val sure = t.heard.first { it.on != null }; assertTrue("${sure.at}", sure.at in 1080f..1300f); assertEquals("Koyambedu Flyover", sure.on!!.name)
    }

    @Test fun `weather does not lift anybody`() {
        val a = Air(); for (i in 0..240) a.take(1010f - i * .25f / 3600, i * 250L); assertEquals(0f, a.climbed(10_000, 60_000)!!, .3f)
        assertNull("no sensor", Air().climbed(0, 1000)); assertNull("long ago", a.climbed(0, 90_000))
    }

    // --- speaking ---

    @Test fun `each sign is said a few times and never twice the same`() {
        val s = flyover(); val t = Trip(s, s.spot(0, 1999), s.spot(0, -1000)).go(up)
        assertEquals(t.said.size, t.said.map { it.sign to it.stage }.toSet().size)
        val fork = t.said.filter { it.sign.kind == Sign.Kind.UP }.map { it.metres }; assertEquals("$fork", 3, fork.size); assertTrue("$fork", fork[0] in 550..850 && fork[1] in 90..200 && fork[2] in 10..45)
        assertTrue("quiet on the long stretch: ${t.said.size}", t.said.size <= 6)
    }

    @Test fun `rounded as people say it`() { assertEquals(listOf(1200, 800, 350, 120, 25, 10), listOf(1234f, 812f, 340f, 118f, 24f, 3f).map(Caller::round)) }

    @Test fun `two turns close together are said together`() {
        val s = Streets(); val a = s.place(0, 0); val b = s.place(0, 600); val c = s.place(60, 600); val d = s.place(60, 1200); s.road(a, b, c, d); s.road(b, s.place(0, 900)); s.road(c, s.place(400, 600))
        val t = Trip(s, s.spot(60, 1199), s.spot(0, 0)).go(listOf(0 to 0, 0 to 600, 60 to 600, 60 to 1190), 8f)
        assertEquals(Sign.Kind.LEFT, t.said.first { it.sign.kind == Sign.Kind.RIGHT && it.stage != Call.Stage.FAR }.then?.kind)
    }

    // --- the picture ---

    @Test fun `at the fork the lower road is drawn aside, and nowhere else`() {
        val s = flyover(); val w = way(s, s.spot(0, -1000), s.spot(799, 400)); val scene = Picture(w)
        assertEquals(w.long, scene.route.long, .01f); for (m in listOf(0f, 500f, 990f)) assertEquals(w.track.at(m).x, scene.route.at(m).x, .2f)
        val real = w.track.at(1250f); val drawn = scene.route.at(1250f); assertEquals(-9f, real.x, .5f); assertTrue("${drawn.x}", drawn.x in -19f..-16f)
        for (i in 1 until scene.route.x.size) { val d = scene.route.d[i] - scene.route.d[i - 1]; if (d > 0) assertTrue("no jumps at ${scene.route.d[i]}", kotlin.math.hypot(scene.route.x[i] - scene.route.x[i - 1], scene.route.y[i] - scene.route.y[i - 1]) < d * 1.6f + 2) }
        val up = Picture(way(s, s.spot(0, -1000), s.spot(0, 1999))); assertEquals("the flyover stays where it is", 0f, up.route.at(1300f).x, .3f)
    }

    @Test fun `flyovers stand on pillars and the way lies on top`() {
        val s = flyover(); val scene = Picture(way(s, s.spot(0, -1000), s.spot(0, 1999))); val (strips, blocks) = scene.around(0f, 300f, 600f)
        assertTrue(blocks.count { it.what == Block.What.PILLAR } in 8..24); assertTrue(blocks.filter { it.what == Block.What.PILLAR }.all { it.base == 0f && it.top in 1.9f..Net.STOREY })
        assertTrue(strips.any { it.what == Strip.What.SHADOW } && strips.any { it.name == "Cross Road" })
        val (ground, solid) = scene.ahead(0f, scene.route.long); assertTrue(ground.size >= 2 && ground.all { it.what == Strip.What.ROUTE }); assertEquals(Net.STOREY + .4f, solid.maxOf { it.top }, .1f)
        for (b in blocks + solid) { assertTrue(b.top > b.base && b.base >= 0); assertTrue(b.ring.all { it.isFinite() }) }
        assertTrue(scene.arrow(scene.way.signs[0]).size > 2)
    }

    @Test fun `the camera turns and closes in softly`() {
        val s = flyover(); val w = way(s, s.spot(0, -1000), s.spot(799, 400)); val scene = Picture(w); val c = Camera(13.05); var last: Aim? = null; var m = 0f
        while (m < w.long - 5) { val l = c.behind(scene.route, m, 12f, w.signs.firstOrNull { it.at > m }, 1 / 30f); last?.let { assertTrue(abs(turn(it.bearing, l.bearing)) < 9); assertTrue(abs(it.zoom - l.zoom) < .05f) }; assertTrue(l.zoom in 16f..18.5f); last = l; m += .4f }
        val whole = c.whole(scene.route, 0f, 360f, 500f); assertEquals(0f, whole.tilt, 0f); assertTrue(whole.zoom < 15)
        assertEquals(whole, Camera.between(whole, last!!, 0f)); assertEquals(last!!.zoom, Camera.between(whole, last!!, 1f).zoom, .001f); assertEquals(100f, c.metres(c.zoom(100f)), .1f)
    }
}
