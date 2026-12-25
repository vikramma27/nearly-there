package app.nearlythere.engine

/** All times are server times in milliseconds. A phone with a wrong clock corrects its own with the offset the server tells it. */
object Times {
    const val MINUTE = 60_000L
    const val LIFE = 180 * MINUTE; const val EXTENSION = 60 * MINUTE; const val WARN = 15 * MINUTE
    const val STALE = 60_000L; const val OFFLINE = 120_000L
    const val AFTER_FIRST_ARRIVAL = 30 * MINUTE

    fun end(created: Long, extended: Boolean) = created + LIFE + if (extended) EXTENSION else 0
    fun canExtend(now: Long, created: Long, extended: Boolean) = !extended && now < end(created, false)
}

enum class Presence { LIVE, STALE, OFFLINE;
    companion object {
        fun of(last: Long?, now: Long) = when {
            last == null || now - last > Times.OFFLINE -> OFFLINE
            now - last > Times.STALE -> STALE
            else -> LIVE
        }
    }
}

enum class Ending { NONE, WARN, EXPIRED, OTHER_NEVER_CAME;
    companion object {
        fun of(now: Long, end: Long, firstArrival: Long?, bothArrived: Boolean) = when {
            now >= end -> EXPIRED
            firstArrival != null && !bothArrived && now - firstArrival >= Times.AFTER_FIRST_ARRIVAL -> OTHER_NEVER_CAME
            end - now <= Times.WARN -> WARN
            else -> NONE
        }
    }
}

/** One reading of the phone's position. [at] is time since the phone started, which nobody can set wrong. [speed] in metres a second and [heading] in degrees, if the phone knows them. */
data class Fix(val spot: Spot, val accuracy: Float, val at: Long, val mock: Boolean = false, val speed: Float? = null, val heading: Float? = null)

/** Decides which readings to believe. The last good one stays when a bad one comes. */
class Filter(private val approximate: Boolean = false) {
    enum class Verdict { GOOD, WEAK, JUMP, MOCK, OLD }

    var last: Fix? = null; private set
    private var odd: Fix? = null; private var oddCount = 0

    fun take(f: Fix): Verdict {
        if (f.mock) return Verdict.MOCK
        val l = last
        if (l != null && f.at <= l.at) return Verdict.OLD
        if (!f.accuracy.isFinite() || f.accuracy < 0 || f.accuracy > if (approximate) 5000f else WEAK) return Verdict.WEAK
        if (l != null && !reachable(l, f)) {
            // A single wild reading is dropped. Three that agree with each other are the truth, for example after a long tunnel.
            oddCount = if (odd?.let { reachable(it, f) } == true) oddCount + 1 else 1
            odd = f
            if (oddCount < 3) return Verdict.JUMP
        }
        last = f; odd = null; oddCount = 0
        return Verdict.GOOD
    }

    private fun reachable(a: Fix, b: Fix) = metres(a.spot, b.spot) - a.accuracy - b.accuracy <= FASTEST * ((b.at - a.at) / 1000.0).coerceAtLeast(1.0)

    companion object { const val WEAK = 80f; /** 200 km/h, in metres a second. */ const val FASTEST = 55.6 }
}

/** Arrived means within 100 m for 20 seconds without a break, and no longer riding: someone who drives past slowly has not arrived. */
class Arrival(private val venue: Spot) {
    private var since: Long? = null; private var last = 0L
    private val recent = ArrayDeque<Fix>()
    var arrived = false; private set

    fun take(f: Fix): Boolean {
        if (arrived) return true
        recent.addLast(f)
        while (recent.size > 2 && f.at - recent[1].at >= 5_000) recent.removeFirst()
        if (metres(f.spot, venue) > NEAR) { since = null; return false }
        // After a long silence nobody knows where the person was, so the count starts again.
        if (since == null || f.at - last > 45_000) since = f.at
        last = f.at
        if (f.at - since!! >= HOLD && !riding(f)) arrived = true
        return arrived
    }

    private fun riding(f: Fix): Boolean {
        val before = recent.first()
        if (before === f || f.at <= before.at) return false
        return (metres(before.spot, f.spot) - f.accuracy) / ((f.at - before.at) / 1000.0) > RIDING
    }

    companion object { const val NEAR = 100.0; const val HOLD = 20_000L; /** Metres a second, faster than running. */ const val RIDING = 4.0 }
}

/** When to send a position: often while moving, rarely while waiting, but always before the friend's phone calls it old. */
class Sender {
    private var sent: Fix? = null

    fun due(f: Fix): Boolean {
        val s = sent ?: return true
        val waited = f.at - s.at; val moved = metres(s.spot, f.spot)
        return waited >= STILL || waited >= MOVING && moved >= 12
    }
    fun sent(f: Fix) { sent = f }

    companion object { const val MOVING = 5_000L; const val STILL = 25_000L }
}

/** "Friend near" is said once, at five minutes, and not when they started that close. */
class NearAlert {
    private var wasFar = false; private var said = false
    fun take(seconds: Int): Boolean {
        if (seconds > 7 * 60) wasFar = true
        if (said || !wasFar || seconds > 5 * 60) return false
        said = true
        return true
    }
}
