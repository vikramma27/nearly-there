package app.nearlythere.engine

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.hypot

/** What goes to the watch. */
class GlanceTest {
    /** A straight road, then a flyover with the old road below it. */
    private fun flyover(): Way {
        val s = Streets(); val a = s.place(0, 0); val f = s.place(0, 400); val top = s.place(0, 800); val end = s.place(0, 1200); val low = s.place(12, 600)
        s.road(a, f, kind = 1).road(f, top, kind = 1, level = 1, flyover = "Test flyover").road(top, end, kind = 1).road(f, low, kind = 3).road(low, top, kind = 3)
        return s.net().goal(s.spot(0, 1200), Mode.CAR)!!.way(s.spot(0, 0), 0f)!!
    }
    private fun turn(w: Way, at: Float): Glance.Turn {
        val r = Picture(w).route; val g = w.signs.first { it.at > at }
        return Glance.Turn(g.kind, g.side, g.exit, (g.at - at).toInt(), "Take the flyover", "Test flyover", (w.long - at).toInt(), 12f, Glance.Ahead.of(r, at), if (g.wrong.isEmpty()) Glance.Ahead.NONE else Glance.Ahead.other(w.net.track(g.wrong), g.at, r, at))
    }

    @Test fun `what is sent is read`() {
        val w = flyover()
        for (g in listOf(Glance(Glance.Phase.NONE), Glance(Glance.Phase.TRIP, "ta", "பிரியா", "செம்மொழிப் பூங்கா", true, Eta(720, true), Eta(60), Glance.How.OLD, "வழியில்", turn(w, 250f), false))) {
            val b = g.bytes(); val r = Glance.read(b)!!
            assertTrue("${b.size} bytes", b.size < 1500)
            assertEquals(g.copy(turn = null), r.copy(turn = null))
            val a = g.turn; val c = r.turn
            if (a == null) assertNull(c) else { assertEquals(a.copy(ahead = Glance.Ahead.NONE, other = Glance.Ahead.NONE), c!!.copy(ahead = Glance.Ahead.NONE, other = Glance.Ahead.NONE)); assertArrayEquals(a.ahead.x, c.ahead.x, .06f); assertArrayEquals(a.ahead.y, c.ahead.y, .06f); assertArrayEquals(a.ahead.z, c.ahead.z, .07f); assertEquals(a.other.size, c.other.size) }
        }
    }

    @Test fun `damaged or foreign messages are left alone`() {
        val good = Glance(Glance.Phase.TRIP, friend = "Priya", turn = turn(flyover(), 250f)).bytes()
        assertNull(Glance.read(ByteArray(0))); assertNull(Glance.read(byteArrayOf(9, 1, 2)))
        for (n in 0 until good.size) assertNull("cut at $n", Glance.read(good.copyOf(n)))
        for (i in good.indices) for (x in listOf(0, 127, 255)) Glance.read(good.copyOf().also { it[i] = x.toByte() })
    }

    @Test fun `nobody can tell from it where on earth it is`() {
        // The same streets in another town: the message is the same, to within the rounding of the map.
        fun of(origin: Spot): Glance.Ahead { val s = Streets(origin); s.road(s.place(0, 0), s.place(0, 400), s.place(300, 400)); val w = s.net().goal(s.spot(300, 400), Mode.CAR)!!.way(s.spot(0, 0), 0f)!!; return Glance.Ahead.of(w.track, 100f) }
        val a = of(Spot(13.05, 80.25)); val b = of(Spot(13.05, 80.21)); assertArrayEquals(a.x, b.x, 2f); assertArrayEquals(a.y, b.y, 2f); assertTrue(a.x.all { abs(it) < 400 } && a.y.all { abs(it) < 400 })
    }

    @Test fun `the person stands at zero and looks ahead`() {
        val w = flyover(); val t = turn(w, 300f); val a = t.ahead
        val i = (a.back / Glance.Ahead.STEP).toInt(); assertEquals(0f, a.x[i], .5f); assertEquals(0f, a.y[i], .5f); assertTrue(a.y.last() > 200)
        assertTrue("the way climbs: ${a.z.max()}", a.z.max() > 4); assertTrue("the wrong road is there", t.other.size > 10); assertTrue("and stays below: ${t.other.z.max()}", t.other.z.max() < 2)
        assertEquals("it begins at the fork", 100f, t.other.y.first(), 6f)
    }

    @Test fun `between two messages the picture moves on`() {
        val w = flyover(); val r = Picture(w).route
        val later = Glance.Ahead.of(r, 250f); val moved = Glance.Ahead.of(r, 230f).after(20f)
        // Compared at the same places of the way.
        for (k in 0..20) { val y = 20f + k * 8; fun x(a: Glance.Ahead): Pair<Float, Float> { val i = a.y.indexOfFirst { it >= y }; return a.x[i] to a.z[i] }; assertTrue(abs(x(later).first - x(moved).first) < 1.5f); assertTrue(abs(x(later).second - x(moved).second) < 1.5f) }
        assertEquals(later.back, 32.5f, .01f); assertEquals(52.5f, moved.back, .01f)
        assertTrue(hypot(moved.x[8], moved.y[8]) < 7)
    }

    @Test fun `at the very end nothing breaks`() {
        val w = flyover(); val r = Picture(w).route
        for (at in listOf(0f, 1f, r.long - 40, r.long - 5, r.long - .5f, r.long)) { val a = Glance.Ahead.of(r, at); assertTrue(a.x.all { it.isFinite() } && a.y.all { it.isFinite() }); val b = a.after(30f); assertTrue(b.x.all { it.isFinite() } && b.y.all { it.isFinite() }) }
    }

    @Test fun `every sign can be felt, and up feels different from below`() {
        for (k in Sign.Kind.entries) if (k != Sign.Kind.ARRIVE) assertNotNull("$k", Buzz.of(Sign(0f, k)))
        assertNotEquals(Buzz.of(Sign(0f, Sign.Kind.UP)), Buzz.of(Sign(0f, Sign.Kind.BELOW)))
        for (b in Buzz.entries) { assertEquals(b.times.size, b.strengths.size); assertTrue(b.times.sum() < 1200); assertTrue(b.strengths.all { it in 0..255 }) }
    }

    @Test fun `the test cable notices when nobody is on the other end`() {
        // Something accepts the line and then says nothing, like a forwarded port whose app has not started.
        val port = 5642; val deaf = java.net.ServerSocket(port, 5, java.net.InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))); val first = LinkedBlockingQueue<java.net.Socket>()
        kotlin.concurrent.thread(isDaemon = true) { runCatching { first += deaf.accept() } }
        val b = Cable(port, false) { _, _ -> }; assertNotNull(first.poll(3, TimeUnit.SECONDS)); Thread.sleep(300); assertFalse(b.on)
        deaf.close(); val heard = LinkedBlockingQueue<String>(); val a = Cable(port, true) { p, _ -> heard += p }
        val until = System.nanoTime() + 15_000_000_000; while (!a.on || !b.on) { assertTrue("still deaf", System.nanoTime() < until); Thread.sleep(100) }
        assertTrue(b.send(Air2Wrist.HELLO, ByteArray(0))); assertEquals(Air2Wrist.HELLO, heard.poll(3, TimeUnit.SECONDS))
    }

    @Test fun `the test cable carries both ways`() {
        val phone = LinkedBlockingQueue<String>(); val watch = LinkedBlockingQueue<Glance>(); val port = 5641
        val a = Cable(port, true) { p, _ -> phone += p }; val b = Cable(port, false) { _, d -> watch += Glance.read(d)!! }
        val until = System.nanoTime() + 5_000_000_000; while (!b.send(Air2Wrist.HELLO, ByteArray(0))) { assertTrue("no line", System.nanoTime() < until); Thread.sleep(50) }
        assertEquals(Air2Wrist.HELLO, phone.poll(3, TimeUnit.SECONDS))
        assertTrue(a.send(Air2Wrist.GLANCE, Glance(Glance.Phase.WAITING).bytes())); assertEquals(Glance.Phase.WAITING, watch.poll(3, TimeUnit.SECONDS)!!.phase)
    }
}
