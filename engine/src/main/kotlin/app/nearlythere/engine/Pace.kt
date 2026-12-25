package app.nearlythere.engine

import kotlin.math.exp

/**
 * How fast this trip really goes. The roads only know typical times. Whoever is stuck in traffic, waits for a bus or has a free road gains on them more slowly or
 * faster, and that is measured here, so the time that both see follows the real traffic. Nobody else is asked, and nothing leaves the phone but the time itself.
 */
class Pace {
    private var from: Spot? = null; private var away = false
    private var at = 0L; private var left = 0
    /** Seconds that have passed, and seconds of the way that were done in them. Older ones slowly count less. */
    private var passed = 0.0; private var done = 0.0

    /** 1 is as the roads say, 2 is twice as long. */
    val factor: Double get() = ((passed + CALM) / (maxOf(0.0, done) + CALM)).coerceIn(.6, 3.0)

    /** A new position [now] (milliseconds) from which the roads say that the way takes [typical] seconds more. */
    fun take(spot: Spot, typical: Int, now: Long) {
        val start = from ?: spot.also { from = it }
        // Someone who is still at home looking for the keys is not in traffic.
        if (!away) { if (metres(start, spot) > 150) away = true }
        else if (now > at) {
            val dt = (now - at) / 1000.0
            val won = left - typical
            // After a long gap nobody knows what happened in between. A big jump is a new way, longer or shorter, and says nothing about the traffic.
            if (dt > 180) { passed = 0.0; done = 0.0 } else if (won > -45 && won < dt * 6 + 30) { val fade = exp(-dt / FADE); passed = passed * fade + dt; done = done * fade + won }
        }
        at = now; left = typical
    }

    /** What is really left of a way that typically takes [typical] seconds. Traffic here says much about the next quarter of an hour and little about the time after it. */
    fun real(typical: Int): Int {
        val f = factor; val near = minOf(typical, NEAR); val far = typical - near
        return (near * f + far * (1 + (f - 1) * .35)).toInt()
    }

    private companion object { const val FADE = 480.0; const val CALM = 150.0; const val NEAR = 900 }
}
