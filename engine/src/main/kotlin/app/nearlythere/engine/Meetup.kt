package app.nearlythere.engine

enum class Trip { SHARING, STOPPED, NO_PERMISSION, ARRIVED }
enum class Why { CANCELLED, LEFT, ENDED }

/** One of the two people, as the database describes them. */
data class Who(val uid: String, val name: String, val device: String, val mode: Mode, val start: Spot?, val rough: Boolean, val trip: Trip?, val arrivedAt: Long?)

data class Closed(val by: String, val why: Why)

/** A meetup as the database holds it. What cannot be read is left out, so a newer or damaged record never breaks the app. */
data class Meetup(
    val id: String, val host: String, val guest: String?, val created: Long, val extended: Boolean, val meetAt: Long?, val wanted: Set<Category>,
    val closed: Closed?, val people: Map<String, Who>, val likes: Map<String, List<Place>>, val venue: Place?,
) {
    /** A place as it travels between the two phones. They may have different venue files, so it carries its own name and spot. */
    data class Place(val id: String, val name: String, val spot: Spot)

    val end get() = Times.end(created, extended)
    fun friendOf(uid: String) = if (uid == host) guest else host
    fun liked(uid: String?) = likes[uid].orEmpty().map { it.id }.toSet()
    fun choice(me: String) = Choice.of(liked(me), liked(friendOf(me)))
    /** The same meetup with [uid] at the place. A phone knows that before the database says it back. */
    fun arrived(uid: String, now: Long): Meetup { val p = people[uid] ?: return this; return if (p.trip == Trip.ARRIVED) this else copy(people = people + (uid to p.copy(trip = Trip.ARRIVED, arrivedAt = p.arrivedAt ?: now))) }
    val firstArrival get() = people.values.mapNotNull { it.arrivedAt }.minOrNull()
    val bothArrived get() = guest != null && listOf(host, guest).all { people[it]?.trip == Trip.ARRIVED }
    /** The place can be changed as long as nobody has set off. */
    val canReopen get() = venue != null && closed == null && people.values.none { it.trip != null }

    companion object {
        private fun map(v: Any?): Map<*, *> = v as? Map<*, *> ?: emptyMap<Any, Any>()
        private inline fun <reified T : Enum<T>> named(v: Any?): T? = enumValues<T>().firstOrNull { it.name.equals(v as? String, true) }
        private fun spot(v: Any?): Spot? {
            val lat = (map(v)["lat"] as? Number)?.toDouble() ?: return null; val lon = (map(v)["lon"] as? Number)?.toDouble() ?: return null
            return if (lat in -90.0..90.0 && lon in -180.0..180.0) Spot(lat, lon) else null
        }
        private fun place(id: Any?, v: Any?): Place? = Place(id as? String ?: return null, map(v)["n"] as? String ?: return null, spot(v) ?: return null)

        fun read(id: String, value: Any?): Meetup? {
            val m = map(value)
            val host = m["host"] as? String ?: return null
            val created = (m["created"] as? Number)?.toLong() ?: return null
            val people = map(m["people"]).mapNotNull { (k, v) ->
                val p = map(v); val uid = k as? String ?: return@mapNotNull null
                Who(uid, (p["name"] as? String ?: return@mapNotNull null).let { n -> Names.tidy(n).ifEmpty { "?" } }, p["device"] as? String ?: return@mapNotNull null, named<Mode>(p["mode"]) ?: Mode.TWO_WHEELER,
                    spot(p["start"]), map(p["start"])["rough"] == true, named<Trip>(p["trip"]), (p["arrivedAt"] as? Number)?.toLong())
            }.associateBy { it.uid }
            val closed = map(m["closed"]).let { c -> Closed(c["by"] as? String ?: return@let null, named<Why>(c["why"]) ?: Why.ENDED) }
            return Meetup(
                id, host, m["guest"] as? String, created, m["extended"] == true, (m["meetAt"] as? Number)?.toLong(),
                (m["cats"] as? String).orEmpty().split(",").mapNotNull { named<Category>(it.trim()) }.toSet(), closed, people,
                map(m["likes"]).mapNotNull { (k, v) -> (k as? String)?.let { it to map(v).mapNotNull { (id, p) -> place(id, p) }.sortedBy { it.id } } }.toMap(),
                m["venue"]?.let { place(map(it)["id"], it) },
            )
        }
    }
}
