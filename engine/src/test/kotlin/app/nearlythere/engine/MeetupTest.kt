package app.nearlythere.engine

import org.junit.Assert.*
import org.junit.Test

class MeetupTest {
    private fun person(name: String, trip: String? = null, arrived: Long? = null) =
        mapOf("name" to name, "device" to "device-$name", "mode" to "CAR", "start" to mapOf("lat" to 13.08, "lon" to 80L, "rough" to true), "trip" to trip, "arrivedAt" to arrived)
    private fun place(name: String) = mapOf("n" to name, "lat" to 13.0, "lon" to 80.2)
    private val base = mapOf("host" to "h", "guest" to "g", "created" to 1000L, "cats" to "cafe,PARK,spaceport", "people" to mapOf("h" to person("Meena"), "g" to person("Kavin")))

    @Test fun `reads what the database holds`() {
        val m = Meetup.read("id", base + mapOf("likes" to mapOf("h" to mapOf("n1" to place("A"), "n2" to place("B")), "g" to mapOf("n2" to place("B")))))!!
        assertEquals(setOf(Category.CAFE, Category.PARK), m.wanted)
        assertEquals("g", m.friendOf("h")); assertEquals("h", m.friendOf("g"))
        assertEquals(Spot(13.08, 80.0), m.people["g"]!!.start); assertTrue(m.people["g"]!!.rough)
        assertEquals(Choice.Agreed("n2"), m.choice("h")); assertEquals(Choice.Agreed("n2"), m.choice("g"))
    }

    @Test fun `E31 names without signs that nobody sees`() {
        assertEquals("Meena", Names.tidy("  \u202EMeena\u202C\n")); assertEquals("Meena K", Names.tidy("Meena\t\u200B K")); assertEquals("மீனா", Names.tidy("மீனா")); assertEquals("க்\u200Cஷ", Names.tidy("க்\u200Cஷ"))
        for (n in listOf("", "   ", "\u200F", "\u200D\u200C", "\u3164", "\u2066\u2069", "\u2028", "\uFE0F")) assertEquals("", Names.tidy(n))
        val long = Names.tidy("a".repeat(39) + "\uD83D\uDE00\uD83D\uDE00"); assertEquals("half an emoji is none", 39, long.length)
    }

    @Test fun `damaged records are left out and never crash`() {
        assertNull(Meetup.read("id", null)); assertNull(Meetup.read("id", "text")); assertNull(Meetup.read("id", mapOf("host" to 5)))
        val m = Meetup.read("id", base + mapOf("people" to mapOf("h" to "?", "g" to mapOf("name" to 1)), "likes" to mapOf("h" to mapOf("n1" to mapOf("n" to "A", "lat" to 400, "lon" to 1))), "venue" to mapOf("n" to "A"), "closed" to mapOf("why" to "x")))!!
        assertTrue(m.people.isEmpty()); assertTrue(m.liked("h").isEmpty()); assertNull(m.venue); assertNull(m.closed)
    }

    @Test fun `the place can change only until someone sets off`() {
        val v = mapOf("venue" to place("A") + ("id" to "n1"))
        assertFalse(Meetup.read("id", base)!!.canReopen)
        assertTrue(Meetup.read("id", base + v)!!.canReopen)
        assertFalse(Meetup.read("id", base + v + ("people" to mapOf("g" to person("Kavin", "SHARING"))))!!.canReopen)
    }

    @Test fun `both arrived needs both`() {
        fun m(a: String?, b: String?) = Meetup.read("id", base + ("people" to mapOf("h" to person("M", a, 50), "g" to person("K", b, 70))))!!
        assertTrue(m("ARRIVED", "ARRIVED").bothArrived); assertFalse(m("ARRIVED", "SHARING").bothArrived); assertEquals(50L, m("ARRIVED", "ARRIVED").firstArrival)
        assertFalse(Meetup.read("id", (base - "guest") + ("people" to mapOf("h" to person("M", "ARRIVED"))))!!.bothArrived)
    }

    @Test fun `whoever has said that they are there stays there, even when an older state comes in`() {
        fun m(a: String?, at: Long? = null) = Meetup.read("id", base + ("people" to mapOf("h" to person("M", a, at), "g" to person("K", "SHARING"))))!!
        for (old in listOf(m("SHARING"), m("STOPPED"), m(null))) {
            val n = old.arrived("h", 90)
            assertEquals(Trip.ARRIVED, n.people["h"]!!.trip); assertEquals(90L, n.firstArrival); assertEquals(old.people["g"], n.people["g"]); assertFalse(n.bothArrived)
        }
        // What the database says about the time counts, and nobody else is touched.
        assertEquals(m("ARRIVED", 50), m("ARRIVED", 50).arrived("h", 90)); assertEquals(m("SHARING"), m("SHARING").arrived("stranger", 90))
    }

    @Test fun `here is not one minute away`() { assertTrue(Eta.HERE.here); assertFalse(Eta(0).here); assertEquals(1, Eta(0).minutes) }
}

class AlertsTest {
    private val quiet = Scene(false, null, null, Presence.LIVE, null, Ending.NONE)
    private val riding = quiet.copy(joined = true, venue = "n1", trip = Trip.SHARING, eta = 1200)

    @Test fun `what happened before the app was opened is not said`() = assertTrue(Alerts().take(riding).isEmpty())

    @Test fun `a whole meetup says each thing once`() {
        val a = Alerts(); val said = mutableListOf<Alert>()
        for (s in listOf(quiet, quiet.copy(joined = true), riding.copy(trip = null, eta = null), riding, riding.copy(eta = 299), riding.copy(eta = 310), riding.copy(eta = 200), riding.copy(trip = Trip.ARRIVED, eta = null))) repeat(2) { said += a.take(s) }
        assertEquals(listOf(Alert.JOINED, Alert.SETTLED, Alert.SET_OFF, Alert.NEAR, Alert.ARRIVED), said)
    }

    @Test fun `offline is said once, and back once`() {
        val a = Alerts(); a.take(riding); val said = mutableListOf<Alert>()
        for (p in listOf(Presence.STALE, Presence.OFFLINE, Presence.OFFLINE, Presence.STALE, Presence.OFFLINE, Presence.LIVE, Presence.LIVE)) said += a.take(riding.copy(presence = p))
        assertEquals(listOf(Alert.OFFLINE, Alert.BACK), said)
    }

    @Test fun `the end is announced once, and again after an extension`() {
        val a = Alerts(); a.take(riding); val said = mutableListOf<Alert>()
        for (s in listOf(riding.copy(ending = Ending.WARN), riding.copy(ending = Ending.WARN), riding.copy(extended = true), riding.copy(extended = true, ending = Ending.WARN))) said += a.take(s)
        assertEquals(listOf(Alert.EXPIRING, Alert.EXTENDED, Alert.EXPIRING), said)
    }

    @Test fun `opened in the last quarter of an hour still warns`() = assertEquals(listOf(Alert.EXPIRING), Alerts().take(riding.copy(ending = Ending.WARN)))
    @Test fun `stopping and losing the permission are told apart`() {
        val a = Alerts(); a.take(riding)
        assertEquals(listOf(Alert.STOPPED), a.take(riding.copy(trip = Trip.STOPPED))); assertEquals(listOf(Alert.SET_OFF), a.take(riding)); assertEquals(listOf(Alert.NO_PERMISSION), a.take(riding.copy(trip = Trip.NO_PERMISSION)))
    }
}
