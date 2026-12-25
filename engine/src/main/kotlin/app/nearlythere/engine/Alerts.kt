package app.nearlythere.engine

enum class Alert { JOINED, SETTLED, REOPENED, SET_OFF, NEAR, ARRIVED, STOPPED, NO_PERMISSION, OFFLINE, BACK, EXPIRING, EXTENDED }

/** What one phone knows about the other person at one moment. */
data class Scene(val joined: Boolean, val venue: String?, val trip: Trip?, val presence: Presence, val eta: Int?, val ending: Ending, val extended: Boolean = false)

/** Turns changes into alerts. Each change is said once, and what had already happened before the app was opened is not said at all. */
class Alerts {
    private var last: Scene? = null
    private var near = NearAlert(); private var warned = false; private var offline = false

    fun take(s: Scene): List<Alert> {
        val l = last; last = s
        val out = mutableListOf<Alert>()
        val sharing = s.trip == Trip.SHARING
        val close = sharing && s.presence != Presence.OFFLINE && s.eta != null && near.take(s.eta)
        if (s.extended && l?.extended == false) warned = false
        val warn = s.ending == Ending.WARN && !warned
        if (warn) warned = true
        val gone = sharing && s.presence == Presence.OFFLINE
        if (l == null) { offline = gone; return if (warn) listOf(Alert.EXPIRING) else emptyList() }

        if (s.joined && !l.joined) out += Alert.JOINED
        if (s.venue != l.venue) out += if (s.venue != null) Alert.SETTLED else Alert.REOPENED
        if (s.trip != l.trip) when (s.trip) {
            Trip.SHARING -> out += Alert.SET_OFF
            Trip.ARRIVED -> out += Alert.ARRIVED
            Trip.STOPPED -> out += Alert.STOPPED
            Trip.NO_PERMISSION -> out += Alert.NO_PERMISSION
            null -> {}
        }
        if (close) out += Alert.NEAR
        if (gone && !offline) out += Alert.OFFLINE
        if (sharing && offline && s.presence == Presence.LIVE) out += Alert.BACK
        // Still counted as gone while the position is only old, so a shaky line does not cause one alert after another.
        offline = gone || offline && sharing && s.presence != Presence.LIVE
        if (s.extended && !l.extended) out += Alert.EXTENDED
        if (warn) out += Alert.EXPIRING
        return out
    }
}
