package app.nearlythere

import android.app.ActivityManager
import android.util.Log
import app.nearlythere.engine.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray

/** The places and the roads of Tamil Nadu: the newest that [Live] has fetched, or those that come with the app. Either way they work without a network. */
class Data(private val app: NearlyThere) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loading: Deferred<Roads?>? = null; private var reading: Deferred<List<Venue>>? = null
    private val _stamp = MutableStateFlow(0)
    /** Changes whenever newer places or roads have come, so that a screen can work out its list anew. */
    val stamp: StateFlow<Int> = _stamp

    fun parse(json: String): List<Venue> {
        val a = JSONArray(json)
        return List(a.length()) { i ->
            val o = a.getJSONObject(i)
            fun text(k: String) = o.optString(k).ifEmpty { null }
            Venue(o.getString("id"), Category.valueOf(o.getString("c").uppercase()), o.getString("n"), Spot(o.getDouble("lat"), o.getDouble("lon")), text("ta"), text("a"), text("h"),
                o.optInt("p").takeIf { it in 1..4 }, Trust.entries.getOrElse(o.optInt("t")) { Trust.UNVERIFIED }, text("d"), o.optInt("s") == 1, text("e")?.takeIf { it.length == 7 })
        }
    }

    @Synchronized private fun places(): Deferred<List<Venue>> = reading ?: scope.async {
        app.live.places()?.let { f -> try { return@async parse(f.readText()) } catch (e: Exception) { Log.e("NearlyThere", "fetched places cannot be read", e); app.live.broken(f) } }
        parse(app.assets.open("venues.json").use { it.readBytes() }.decodeToString())
    }.also { reading = it }

    suspend fun venues(): List<Venue> = places().await()

    /** Phones that can hold every small street. */
    val roomy get() = app.getSystemService(ActivityManager::class.java).memoryClass >= 256

    /** Null when even the main roads do not fit into this phone. Then times are worked out from the distance and labelled as rough. */
    @Synchronized fun roads(): Deferred<Roads?> = loading ?: scope.async {
        for (all in if (roomy) listOf(true, false) else listOf(false)) {
            val name = if (all) "roads-all.ntr" else "roads-main.ntr"; val new = app.live.roads(all)
            for (f in if (new != null) listOf(new, null) else listOf(null)) {
                try {
                    val t = System.nanoTime()
                    return@async (f?.inputStream() ?: app.assets.open(name)).use { Roads.read(it) }.also { Log.i("NearlyThere", "$name${if (f != null) " (fetched)" else ""} ready in ${(System.nanoTime() - t) / 1_000_000} ms") }
                } catch (e: OutOfMemoryError) { Log.w("NearlyThere", "$name does not fit"); break }
                catch (e: Exception) { if (e is CancellationException) throw e; Log.e("NearlyThere", "$name cannot be read", e); f?.let(app.live::broken) }
            }
        }
        null
    }.also { loading = it }

    /** Newer ones have come. The next one who asks gets them. */
    @Synchronized fun renew(places: Boolean) { if (places) reading = null else loading = null; _stamp.value++ }
    @Synchronized fun release() { loading?.cancel(); loading = null }
}
