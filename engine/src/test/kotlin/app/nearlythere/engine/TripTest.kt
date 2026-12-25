package app.nearlythere.engine

import org.junit.Assert.*
import org.junit.Test

class TripTest {
    private val home = Spot(13.0, 80.0)
    private fun north(m: Double) = Spot(13.0 + m / 111_195, 80.0)
    private fun fix(m: Double, s: Int, acc: Float = 10f, mock: Boolean = false) = Fix(north(m), acc, s * 1000L, mock)

    @Test fun `stale after 60 seconds, offline after 120`() {
        assertEquals(Presence.LIVE, Presence.of(0, 60_000)); assertEquals(Presence.STALE, Presence.of(0, 60_001))
        assertEquals(Presence.STALE, Presence.of(0, 120_000)); assertEquals(Presence.OFFLINE, Presence.of(0, 120_001)); assertEquals(Presence.OFFLINE, Presence.of(null, 5))
        assertEquals("a server time slightly ahead is not an error", Presence.LIVE, Presence.of(1_000, 0))
    }

    @Test fun `E25 three hours, one extra hour, a warning 15 minutes before`() {
        val m = Times.MINUTE; val end = Times.end(0, false)
        assertEquals(180 * m, end); assertEquals(240 * m, Times.end(0, true))
        assertEquals(Ending.NONE, Ending.of(165 * m - 1, end, null, false)); assertEquals(Ending.WARN, Ending.of(165 * m, end, null, false))
        assertEquals(Ending.WARN, Ending.of(180 * m - 1, end, null, false)); assertEquals(Ending.EXPIRED, Ending.of(180 * m, end, null, false))
        assertTrue(Times.canExtend(179 * m, 0, false)); assertFalse(Times.canExtend(181 * m, 0, false)); assertFalse(Times.canExtend(170 * m, 0, true))
    }

    @Test fun `ends 30 minutes after the first arrival when the other never comes`() {
        val m = Times.MINUTE; val end = 180 * m
        assertEquals(Ending.NONE, Ending.of(59 * m, end, 30 * m, false)); assertEquals(Ending.OTHER_NEVER_CAME, Ending.of(60 * m, end, 30 * m, false))
        assertEquals(Ending.NONE, Ending.of(90 * m, end, 30 * m, true))
    }

    @Test fun `E4 weak readings and jumps keep the last good one`() {
        val f = Filter()
        assertEquals(Filter.Verdict.GOOD, f.take(fix(0.0, 0))); assertEquals(Filter.Verdict.GOOD, f.take(fix(50.0, 5, 80f)))
        assertEquals(Filter.Verdict.WEAK, f.take(fix(90.0, 10, 80.1f))); assertEquals(Filter.Verdict.WEAK, f.take(fix(90.0, 10, Float.NaN)))
        assertEquals(Filter.Verdict.JUMP, f.take(fix(9_000.0, 15))); assertEquals(north(50.0), f.last!!.spot)
        assertEquals(Filter.Verdict.GOOD, f.take(fix(120.0, 20))); assertEquals(Filter.Verdict.OLD, f.take(fix(130.0, 20)))
    }

    @Test fun `E4 after a tunnel the new place is believed at the third reading`() {
        val f = Filter(); f.take(fix(0.0, 0))
        assertEquals(Filter.Verdict.JUMP, f.take(fix(9_000.0, 5))); assertEquals(Filter.Verdict.JUMP, f.take(fix(9_050.0, 10))); assertEquals(Filter.Verdict.GOOD, f.take(fix(9_100.0, 15)))
        val wild = Filter(); wild.take(fix(0.0, 0))
        for ((i, m) in listOf(9_000.0, -9_000.0, 20_000.0, -20_000.0).withIndex()) assertEquals(Filter.Verdict.JUMP, wild.take(fix(m, 5 + i * 5)))
    }

    @Test fun `a fast train is not a jump`() {
        val f = Filter(); for (i in 0..20) assertEquals(Filter.Verdict.GOOD, f.take(fix(i * 5 * 36.0, i * 5)))
    }

    @Test fun `E5 mock locations are never used`() {
        val f = Filter(); assertEquals(Filter.Verdict.MOCK, f.take(fix(0.0, 0, mock = true))); assertNull(f.last)
    }

    @Test fun `E2 approximate location still works`() {
        val f = Filter(true); assertEquals(Filter.Verdict.GOOD, f.take(fix(0.0, 0, 2000f))); assertEquals(Filter.Verdict.GOOD, f.take(fix(3000.0, 10, 2000f)))
    }

    @Test fun `arrived means within 100 m for 20 seconds without a break`() {
        val a = Arrival(home)
        assertFalse(a.take(fix(99.0, 0))); assertFalse(a.take(fix(50.0, 19))); assertTrue(a.take(fix(50.0, 20))); assertTrue("stays arrived", a.take(fix(500.0, 30)))
        val b = Arrival(home); b.take(fix(50.0, 0)); assertFalse(b.take(fix(101.0, 10))); assertFalse(b.take(fix(50.0, 21))); assertTrue(b.take(fix(50.0, 41)))
        val c = Arrival(home); c.take(fix(50.0, 0)); assertFalse("silence is not staying", c.take(fix(50.0, 300))); assertTrue(c.take(fix(50.0, 320)))
        val d = Arrival(home); for (s in 0..600 step 5) assertFalse("driving past", d.take(fix(-3000.0 + s * 10, s)))
    }

    @Test fun `A4 a moving person is sent at least every 10 seconds, a waiting one before 60`() {
        val s = Sender(); var last = 0; var longest = 0
        for (t in 0..600) { val f = fix(t * 5.0, t); if (s.due(f)) { s.sent(f); longest = maxOf(longest, t - last); last = t } }
        assertTrue("$longest", longest <= 10)
        val w = Sender(); var n = 0; last = 0; longest = 0
        for (t in 0..600) { val f = fix(0.0, t); if (w.due(f)) { w.sent(f); n++; longest = maxOf(longest, t - last); last = t } }
        assertTrue("$longest", longest < 60); assertTrue("waiting costs little: $n", n <= 25)
    }

    @Test fun `friend near is said once and not to someone who starts next door`() {
        val a = NearAlert(); assertEquals(listOf(false, false, true, false, false), listOf(900, 400, 290, 280, 310).map(a::take))
        val b = NearAlert(); assertFalse(b.take(200)); assertFalse(b.take(100))
    }

    @Test fun `A3 the coordinate keeps six decimals in every language`() {
        val old = java.util.Locale.getDefault()
        try { for (l in listOf("ta-IN", "de-DE", "ar-EG", "en-IN")) { java.util.Locale.setDefault(java.util.Locale.forLanguageTag(l)); assertEquals("13.082680,80.270718", Spot(13.08268, 80.270718).text()) } }
        finally { java.util.Locale.setDefault(old) }
    }
}
