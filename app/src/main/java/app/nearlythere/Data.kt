package app.nearlythere

import android.app.ActivityManager
import android.util.Log
import app.nearlythere.engine.*
import kotlinx.coroutines.*
import org.json.JSONArray

/** The venue list and the roads of Tamil Nadu. Both come with the app, so suggestions work without a network and cost nothing. */
class Data(private val app: NearlyThere) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loading: Deferred<Roads?>? = null

    val venues: Deferred<List<Venue>> = scope.async(start = CoroutineStart.LAZY) {
        val a = JSONArray(app.assets.open("venues.json").use { it.readBytes() }.decodeToString())
        List(a.length()) { i ->
            val o = a.getJSONObject(i)
            fun text(k: String) = o.optString(k).ifEmpty { null }
            Venue(o.getString("id"), Category.valueOf(o.getString("c").uppercase()), o.getString("n"), Spot(o.getDouble("lat"), o.getDouble("lon")), text("ta"), text("a"), text("h"),
                o.optInt("p").takeIf { it in 1..4 }, Trust.entries.getOrElse(o.optInt("t")) { Trust.UNVERIFIED }, text("d"))
        }
    }

    /** Null when even the main roads do not fit into this phone. Then times are worked out from the distance and labelled as rough. */
    @Synchronized fun roads(): Deferred<Roads?> = loading ?: scope.async {
        val heap = app.getSystemService(ActivityManager::class.java).memoryClass
        for (file in if (heap >= 256) listOf("roads-all.ntr", "roads-main.ntr") else listOf("roads-main.ntr")) {
            try {
                val t = System.nanoTime()
                return@async app.assets.open(file).use { Roads.read(it) }.also { Log.i("NearlyThere", "$file ready in ${(System.nanoTime() - t) / 1_000_000} ms, heap limit $heap MB") }
            } catch (e: OutOfMemoryError) { Log.w("NearlyThere", "$file does not fit into $heap MB") }
            catch (e: java.io.IOException) { Log.e("NearlyThere", "$file cannot be read", e) }
        }
        null
    }.also { loading = it }

    @Synchronized fun release() { loading?.cancel(); loading = null }
}
