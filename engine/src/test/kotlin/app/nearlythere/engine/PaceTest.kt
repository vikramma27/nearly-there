package app.nearlythere.engine

import org.junit.Assert.*
import org.junit.Test

/** The time that is shown follows the real traffic. */
class PaceTest {
    /** Drives [minutes] at a speed of [part] of the usual one, with a reading every five seconds. Returns what is left by the roads. */
    private class Trip(var left: Double) {
        val p = Pace(); var t = 0L; var far = 0.0
        fun go(minutes: Double, part: Double): Trip { repeat((minutes * 12).toInt()) { t += 5_000; left -= 5 * part; far += 5 * part * 8; p.take(Spot(13.0 + far / 111_195, 80.0), left.toInt(), t) }; return this }
        fun shown() = p.real(left.toInt())
    }

    @Test fun `with usual traffic the time stays as it is`() { val t = Trip(2400.0).go(15.0, 1.0); assertEquals(t.left, t.shown().toDouble(), t.left * .04) }

    @Test fun `in a jam the time grows, and after it the time comes back`() {
        val t = Trip(2400.0).go(5.0, 1.0); val before = t.shown(); t.go(6.0, .15)
        assertTrue("${t.p.factor}", t.p.factor > 1.4); assertTrue("more is left than before, although some of the way is done: $before, ${t.shown()}", t.shown() > before + 120)
        t.go(20.0, 1.0); assertTrue("${t.p.factor}", t.p.factor < 1.1)
    }

    @Test fun `another way is not a jam`() {
        val t = Trip(1500.0).go(8.0, 1.0); t.left += 400; t.go(.1, 1.0); assertEquals(1.0, t.p.factor, .06); t.left -= 700; t.go(.1, 1.0); assertEquals(1.0, t.p.factor, .06)
    }

    @Test fun `one red light changes little`() { val t = Trip(1500.0).go(8.0, 1.0); val before = t.shown(); t.go(1.5, 0.0); assertTrue("$before ${t.shown()}", t.shown() - before in 0..240) }

    @Test fun `who has not left yet is not in traffic`() { val p = Pace(); for (i in 0..200) p.take(Spot(13.0, 80.0), 1200, i * 5000L); assertEquals(1.0, p.factor, 0.0); assertEquals(1200, p.real(1200)) }

    @Test fun `a free road makes it shorter, but never by much`() { val t = Trip(6000.0).go(20.0, 2.5); assertTrue("${t.p.factor}", t.p.factor in .6..(.8)); assertTrue(t.shown() > t.left * .6) }

    @Test fun `a trip of hours does not triple because of ten bad minutes`() { val t = Trip(4 * 3600.0).go(10.0, .1); assertTrue("${t.shown()} of ${t.left}", t.shown() < t.left * 1.7) }

    @Test fun `a long gap is forgotten, and nothing gets negative`() {
        val t = Trip(1800.0).go(5.0, .1); t.t += 600_000; t.p.take(Spot(13.2, 80.0), 300, t.t); assertEquals(1.0, t.p.factor, 0.0)
        val back = Pace(); for (i in 0..60) back.take(Spot(13.0 + i * .001, 80.0), 600 + 20 * i, i * 5000L); assertTrue(back.factor in 1.0..3.0); assertEquals(0, back.real(0))
    }
}
