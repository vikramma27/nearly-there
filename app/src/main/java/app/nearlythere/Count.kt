package app.nearlythere

import android.os.Build
import android.util.Log
import com.google.firebase.database.ServerValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.ZoneId

/**
 * Adds one to anonymous totals that only the owner of the app can read: people a day, people a month, new people, Google sign-ins and finished meetups.
 * So that nobody counts twice, a marker of one's own holds the last day and month. No name, place or friend is in it, and it goes with the account.
 */
class Count(private val cloud: Cloud) {
    private var uid = ""
    private var seen: Map<*, *>? = null
    // GitHub's test phones are not people. The trial version counts, but only in its own stand-in database.
    private val on = BuildConfig.TRIAL || Build.HARDWARE !in setOf("ranchu", "goldfish")

    /** Once somebody is connected. Counting must never disturb a meetup, so a failure is only written down. */
    suspend fun here(who: String, google: Boolean) {
        if (!on) return
        try {
            // The day must be the server's. A phone with a wrong date would be refused.
            if (!cloud.clock.known) cloud.clock.set((cloud.watch(".info/serverTimeOffset").first { it is Number } as Number).toLong())
            uid = who; val old = cloud.get("seen/$who") as? Map<*, *> ?: emptyMap<String, Any>()
            seen = old
            val more = if (google && old["g"] != true) mapOf("g" to true) else emptyMap()
            val w = writes(old, more, if (more.isEmpty()) null else "google")
            if (w.isNotEmpty()) { cloud.put(*w.toList().toTypedArray()); seen = old + marker(old) + more; Log.i("NearlyThere", "counted ${w.keys.filter { !it.startsWith("seen") }}") }
        } catch (e: Exception) { if (e is CancellationException) throw e; Log.i("NearlyThere", "not counted: $e") }
    }

    /** Both have arrived. Only the host's phone says so, and before it takes the meetup out of the database. */
    fun met(m: String) {
        val old = seen ?: return
        if (!on || old["l"] == m) return
        val more = mapOf("l" to m); seen = old + marker(old) + more
        cloud.send(*writes(old, more, "met").toList().toTypedArray()) { Log.i("NearlyThere", "meetup counted: $it") }
    }

    fun forget() { seen = null }

    private fun today(): Pair<Long, Long> { val t = cloud.clock.now(); val d = Instant.ofEpochMilli(t).atZone(INDIA); return Math.floorDiv(t + 19_800_000, 86_400_000L) to d.year * 100L + d.monthValue }
    private fun number(o: Map<*, *>, k: String) = (o[k] as? Number)?.toLong() ?: 0
    private fun marker(old: Map<*, *>): Map<String, Any> { val (d, m) = today(); return buildMap { if (number(old, "d") != d) put("d", d); if (number(old, "m") < m) put("m", m) } }

    private fun writes(old: Map<*, *>, more: Map<String, Any>, what: String?): Map<String, Any?> {
        val (d, m) = today(); val one = ServerValue.increment(1); val mark = marker(old)
        return buildMap {
            for ((k, v) in mark + more) put("seen/$uid/$k", v)
            if ("d" in mark) put("counts/$d/people", one)
            if ("d" in mark && "d" !in old) put("counts/$d/new", one)
            if ("m" in mark) put("months/$m/people", one)
            if (what != null) put("counts/$d/$what", one)
        }
    }
    private companion object { val INDIA: ZoneId = ZoneId.of("Asia/Kolkata") }
}
