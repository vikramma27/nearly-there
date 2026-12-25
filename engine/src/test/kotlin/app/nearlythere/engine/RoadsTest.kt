package app.nearlythere.engine

import org.junit.Assert.*
import org.junit.Test

class RoadsTest {
    @Test fun `there and back take the same time on two-way roads`() {
        val r = Town.net(12).build(); val a = Spot(13.0, 80.0); val b = Spot(13.05, 80.05)
        for (m in Mode.entries) {
            val go = r.from(a, m).eta(b); val back = r.to(a, m).eta(b)
            assertFalse(go.rough); assertEquals(go.seconds.toDouble(), back.seconds.toDouble(), 2.0)
        }
    }

    @Test fun `one-way roads are respected in both kinds of search`() {
        // a -> b directly, 1 km. Back only through c, about 5 km.
        val t = Town(); val a = t.place(13.0, 80.0); val b = t.place(13.009, 80.0); val c = t.place(13.0045, 80.02)
        t.road(a, b, 1000, Town.SECONDARY or Town.NO_BACK).road(b, c, 2500).road(c, a, 2500)
        val r = t.build(); val sa = Spot(13.0, 80.0); val sb = Spot(13.009, 80.0)
        val go = r.from(sa, Mode.CAR).eta(sb).seconds; val back = r.from(sb, Mode.CAR).eta(sa).seconds
        assertTrue("$go then $back", back > go * 4)
        assertEquals(go, r.to(sb, Mode.CAR).eta(sa).seconds); assertEquals(back, r.to(sa, Mode.CAR).eta(sb).seconds)
        assertEquals("on foot one-way does not matter", r.from(sa, Mode.WALK).eta(sb).seconds, r.from(sb, Mode.WALK).eta(sa).seconds)
    }

    @Test fun `E22 a river makes a near place far`() {
        // Two banks 600 m apart; the only bridge is 11 km down the road.
        val t = Town(); val n = 21; val west = (0 until n).map { t.place(13.0 + it * .005, 80.0) }; val east = (0 until n).map { t.place(13.0 + it * .005, 80.0055) }
        for (i in 0 until n - 1) { t.road(west[i], west[i + 1]); t.road(east[i], east[i + 1]) }
        t.road(west.last(), east.last())
        val across = t.build().from(Spot(13.0, 80.0), Mode.TWO_WHEELER).eta(Spot(13.0, 80.0055))
        assertTrue("took ${across.seconds}", across.seconds > 30 * 60); assertFalse(across.rough)
    }

    @Test fun `expressways are not for two-wheelers or walkers`() {
        val t = Town(); val a = t.place(13.0, 80.0); val b = t.place(13.05, 80.0); val c = t.place(13.025, 80.04)
        t.road(a, b, 5500, Town.MOTORWAY or Town.NO_FOOT).road(a, c, 6000).road(c, b, 6000)
        val r = t.build(); val s = Spot(13.0, 80.0); val e = Spot(13.05, 80.0)
        val car = r.from(s, Mode.CAR).eta(e).seconds
        assertTrue("$car", car < 300)
        assertTrue("has to go round, more than twice the way", r.from(s, Mode.TWO_WHEELER).eta(e).seconds > car * 3)
        assertTrue(r.from(s, Mode.WALK).eta(e).seconds > 9000)
    }

    @Test fun `a place without roads gets a rough time, never none`() {
        val r = Town.net(4).build(); val far = Spot(9.0, 79.0)
        for (m in Mode.entries) { val e = r.from(far, m).eta(Spot(9.1, 79.1)); assertTrue(e.rough); assertTrue(e.seconds > 0) }
        assertTrue(r.from(Spot(13.0, 80.0), Mode.CAR).eta(far).rough)
    }

    @Test fun `same spot takes no time, next door is walked`() {
        val r = Town.net(4).build(); val s = Spot(13.001, 80.001)
        assertEquals(0, r.from(s, Mode.CAR).eta(s).seconds); assertEquals(1, r.from(s, Mode.CAR).eta(s).minutes)
        assertTrue(r.from(s, Mode.CAR).eta(Spot(13.002, 80.001)).seconds < 180)
    }

    @Test fun `a time limit never gives a wrong time, only a rough one`() {
        val r = Town.net(30).build(); val s = Spot(13.0, 80.0); val all = r.from(s, Mode.CAR); val some = r.from(s, Mode.CAR, 600)
        for (i in 0 until 30) { val p = Spot(13.0 + i * .005, 80.0 + i * .005); val e = some.eta(p); if (!e.rough) assertEquals(all.eta(p).seconds, e.seconds) }
        assertTrue(some.eta(Spot(13.145, 80.145)).rough)
    }

    @Test fun `two-wheelers beat cars in a dense net, public transport is slowest of the three`() {
        val r = Town.net(20, .002).build(); val a = Spot(13.0, 80.0); val b = Spot(13.038, 80.038)
        val bike = r.from(a, Mode.TWO_WHEELER).eta(b).seconds; val car = r.from(a, Mode.CAR).eta(b).seconds; val bus = r.from(a, Mode.TRANSIT).eta(b).seconds
        assertTrue("$bike $car $bus", bike < car && car < bus)
    }

    @Test fun `a damaged file is refused, not half read`() {
        val good = Town.net(5).bytes()
        for (cut in listOf(0, 3, 11, 12, 20, good.size / 2, good.size - 1)) assertThrows(Roads.Companion.Broken::class.java) { Roads.parse(good.copyOf(cut)) }
        assertThrows(Roads.Companion.Broken::class.java) { Roads.parse(good + 1) }
        assertThrows(Roads.Companion.Broken::class.java) { Roads.parse(good.copyOf().also { it[0] = 'X'.code.toByte() }) }
    }

    private fun length(w: List<Spot>) = w.zipWithNext { a, b -> metres(a, b) }.sum()

    @Test fun `the way leads from the first place to the second along the roads`() {
        val r = Town.net(12).build(); val a = Spot(13.0, 80.0); val b = Spot(13.05, 80.05)
        for (m in Mode.entries) for (w in listOf(r.from(a, m).way(b), r.to(b, m).way(a))) {
            assertEquals(a, w.first()); assertEquals(b, w.last())
            // On a square net every shortest way is as long as going along the two sides.
            assertEquals(metres(a, Spot(13.05, 80.0)) + metres(Spot(13.05, 80.0), b), length(w), 60.0)
        }
        assertTrue(r.from(a, Mode.CAR).way(Spot(9.0, 79.0)).isEmpty())
    }

    @Test fun `the way goes round when a road is one-way`() {
        val t = Town(); val a = t.place(13.0, 80.0); val b = t.place(13.009, 80.0); val c = t.place(13.0045, 80.02)
        t.road(a, b, 1000, Town.SECONDARY or Town.NO_BACK).road(b, c, 2500).road(c, a, 2500)
        val r = t.build(); val sa = Spot(13.0, 80.0); val sb = Spot(13.009, 80.0); val sc = Spot(13.0045, 80.02)
        assertFalse(sc in r.from(sa, Mode.CAR).way(sb)); assertFalse(sc in r.to(sb, Mode.CAR).way(sa))
        assertTrue(sc in r.from(sb, Mode.CAR).way(sa)); assertTrue(sc in r.to(sa, Mode.CAR).way(sb))
    }

    @Test fun `the picture of a city holds every road once and nothing outside`() {
        val r = Town.net(12).build(); val c = r.city(Spot(12.99, 79.99), Spot(13.06, 80.06))
        val drawn = c.roads.flatten().sumOf { l -> (2 until l.size step 2).sumOf { kotlin.math.hypot((l[it] - l[it - 2]).toDouble(), (l[it + 1] - l[it - 1]).toDouble()) } }
        val side = metres(Spot(13.0, 80.0), Spot(13.055, 80.0)); val across = metres(Spot(13.0, 80.0), Spot(13.0, 80.055))
        assertEquals(12 * side + 12 * across, drawn, 0.02 * drawn)
        val half = r.city(Spot(12.99, 79.99), Spot(13.0275, 80.06)).roads.flatten()
        assertTrue(half.isNotEmpty()); assertTrue(half.all { l -> l.all { kotlin.math.abs(it) < 8000 } })
    }
}
