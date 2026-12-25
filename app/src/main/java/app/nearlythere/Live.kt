package app.nearlythere

import android.net.ConnectivityManager
import android.util.Log
import androidx.core.content.edit
import app.nearlythere.engine.Net
import app.nearlythere.engine.NetFile
import app.nearlythere.engine.Spot
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject

/**
 * Keeps places and roads current. Every two hours new ones are made from the newest map, checked and published (repository nearly-there-app, folder data).
 * The app looks for them whenever someone needs places or directions. What comes with the app is only for a phone without a network.
 * Everything that is fetched is compared with its checksum before it is used, and one half-loaded file never replaces a good one.
 */
class Live(private val app: NearlyThere) {
    /** [places] and [roads] say when the map was as it is shown here. [reached] is false when the last look failed. */
    data class Stand(val places: Long, val roads: Long, val looked: Long = 0, val busy: Boolean = false, val reached: Boolean = true)

    private class Piece(val name: String, val size: Int, val sha: String)
    private class News(val at: Long, /** The same files lie in two places. The one that answered last comes first. */ @Volatile var from: List<String>, val files: Map<String, Piece>)

    private val dir = File(app.filesDir, "live").apply { mkdirs() }
    private val prefs = app.getSharedPreferences("live", 0)
    /** The day of the data that comes with the app. */
    private val own = app.assets.open("map-date.txt").use { it.readBytes() }.decodeToString().trim().let { java.time.Instant.parse(it).toEpochMilli() }
    private val placesFile = File(dir, "venues.json"); private val roadsFile = File(dir, "roads.ntr")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val one = Mutex(); private val load = Mutex()
    @Volatile private var news: News? = null; @Volatile private var tried = 0L

    // After an update of the app, its own data may be newer than what was fetched before.
    private val _stand = MutableStateFlow(Stand(if (placesFile.exists()) maxOf(own, prefs.getLong("places", 0)) else own, if (roadsFile.exists()) maxOf(own, prefs.getLong("roads", 0)) else own))
    val stand: StateFlow<Stand> = _stand.asStateFlow()

    /** The newest places on this phone, or null when those of the app are the newest. */
    fun places(): File? = placesFile.takeIf { it.exists() && prefs.getLong("places", 0) > own }
    /** The newest roads on this phone, if they are the kind that fits into it. */
    fun roads(all: Boolean): File? = roadsFile.takeIf { it.exists() && prefs.getLong("roads", 0) > own && prefs.getBoolean("all", false) == all }
    /** A fetched file that cannot be read is worth nothing. */
    fun broken(f: File) { f.delete(); prefs.edit { remove(if (f == placesFile) "places" else "roads") }; _stand.update { if (f == placesFile) it.copy(places = own) else it.copy(roads = own) } }

    /**
     * Looks for newer places and takes them over. Comes back at the latest after [wait] milliseconds, while the work goes on. Not more often than every ten
     * minutes, unless someone asks for it with [now].
     */
    suspend fun look(wait: Long = 4_000, now: Boolean = false) {
        val work = scope.launch { one.withLock { if (now || System.currentTimeMillis() - tried > OFTEN || System.currentTimeMillis() < tried) ask() } }
        withTimeoutOrNull(wait) { work.join() }
    }

    private suspend fun ask() {
        _stand.update { it.copy(busy = true) }
        val t = System.nanoTime()
        try {
            var why: Exception? = null
            suspend fun from(url: String) = try { read(get(url)) } catch (e: Exception) { if (e is CancellationException) throw e; why = e; null }
            // The second address is asked when the first gives nothing, or something that should have been renewed since.
            val a = from(PAGE); val b = if (a == null || System.currentTimeMillis() - a.at > 5 * HOUR) from(SPARE) else null
            val n = listOfNotNull(a, b).maxByOrNull { it.at } ?: throw why!!
            news = n
            val v = n.files.getValue("venues")
            if (n.at > _stand.value.places) {
                if (v.sha != prefs.getString("sha", null) || !placesFile.exists()) {
                    val list = GZIPInputStream(get(n, v).inputStream()).use { it.readBytes() }
                    // A list that this app cannot read, or a strangely short one, is not taken over.
                    if (app.data.parse(list.decodeToString()).size < 5_000) throw IOException("too few places")
                    put(list, placesFile); prefs.edit(commit = true) { putString("sha", v.sha); putLong("places", n.at) }
                    app.data.renew(true)
                } else prefs.edit { putLong("places", n.at) }
                _stand.update { it.copy(places = n.at) }
            }
            tried = System.currentTimeMillis()
            _stand.update { it.copy(looked = tried, reached = true) }
            Log.i("NearlyThere", "newest places are of ${java.time.Instant.ofEpochMilli(_stand.value.places)}, asked in ${(System.nanoTime() - t) / 1_000_000} ms")
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            // Without a network it tries again soon.
            tried = System.currentTimeMillis() - OFTEN + 20_000; Log.w("NearlyThere", "no newer places: $e"); _stand.update { it.copy(reached = false) }
        } finally { _stand.update { it.copy(busy = false) } }
        if (_stand.value.reached) scope.launch { roads(news ?: return@launch) }
    }

    /** The roads for travel times are ten megabytes. On Wi-Fi they are renewed several times a day, on a mobile network every other day. */
    private suspend fun roads(n: News) = load.withLock {
        val metered = app.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered
        if (n.at - _stand.value.roads < if (metered) 44 * HOUR else 5 * HOUR) return@withLock
        val all = app.data.roomy; val f = n.files.getValue(if (all) "all" else "main")
        try {
            put(get(n, f, 60_000), roadsFile); prefs.edit(commit = true) { putLong("roads", n.at); putBoolean("all", all) }
            _stand.update { it.copy(roads = n.at) }; app.data.renew(false); Log.i("NearlyThere", "newest roads are here, ${f.size / 1_000_000} MB")
        } catch (e: Exception) { if (e is CancellationException) throw e; Log.w("NearlyThere", "no newer roads: $e") }
    }

    /**
     * The roads for directions around these spots, as new as they can be had, and when the map was like that. Only the squares that have changed are fetched.
     * Old and new squares are never mixed, because a road may cross from one to the other. After [patience] milliseconds it goes on with what is here.
     */
    suspend fun around(base: NetFile, spots: List<Spot>, origin: Spot, patience: Long): Pair<Net, Long> = withContext(Dispatchers.IO) {
        val t = System.nanoTime(); look()
        val saved = File(dir, "squares.idx"); val savedAt = if (saved.exists()) prefs.getLong("index", 0) else 0L
        val n = news?.takeIf { it.at > maxOf(own, savedAt) }
        if (n != null) try {
            return@withContext withTimeout(patience) {
                val i = n.files.getValue("index"); val b = get(n, i); val file = NetFile.live(b, ::kept); val g = n.files.getValue("guide")
                val four = Semaphore(4); val miss = file.needed(spots).filter { !has(base, it) }
                coroutineScope { for (q in miss) launch { four.withPermit { val x = any(n) { s -> get(s + g.name, q.packed, from = q.offset).also { if (NetFile.sum(it) != q.sum) throw IOException("damaged square") } }; put(x, square(q)) } } }
                val net = withContext(Dispatchers.Default) { file.around(spots, origin) }
                put(b, saved); prefs.edit { putLong("index", n.at) }; tidy()
                Log.i("NearlyThere", "newest roads for directions: ${miss.size} squares, ${miss.sumOf { it.packed } / 1000} KB in ${(System.nanoTime() - t) / 1_000_000} ms"); net to n.at
            }
        } catch (e: Exception) { currentCoroutineContext().ensureActive(); Log.w("NearlyThere", "no newer roads for directions: $e") }
        if (savedAt > own) try {
            val file = NetFile.live(saved.readBytes(), ::kept)
            if (file.needed(spots).all { has(base, it) }) return@withContext file.around(spots, origin) to savedAt
        } catch (e: Exception) { currentCoroutineContext().ensureActive(); Log.w("NearlyThere", "kept roads are damaged: $e"); saved.delete() }
        base.around(spots, origin) to own
    }

    private fun square(q: NetFile.Square) = File(dir, "%08x.sq".format(q.sum))
    private fun kept(q: NetFile.Square): ByteArray = square(q).readBytes().also { square(q).setLastModified(System.currentTimeMillis()) }
    /** Is this square here, in exactly this state? One that came with the app and has not changed is copied over once. */
    private fun has(base: NetFile, q: NetFile.Square): Boolean {
        if (square(q).length() == q.packed.toLong()) return true
        val b = base.packed(q.row, q.column) ?: return false
        if (b.size != q.packed || NetFile.sum(b) != q.sum) return false
        put(b, square(q)); return true
    }
    private fun tidy() { var sum = 0L; dir.listFiles { f -> f.name.endsWith(".sq") }?.sortedByDescending { it.lastModified() }?.forEach { sum += it.length(); if (sum > 40_000_000) it.delete() } }

    private fun put(b: ByteArray, to: File) { val f = File.createTempFile("new", null, dir); try { f.writeBytes(b); if (!f.renameTo(to)) throw IOException("cannot save ${to.name}") } finally { f.delete() } }

    private fun read(b: ByteArray): News {
        val o = JSONObject(b.decodeToString())
        // A later app may need other files. This one then stays with what it has.
        if (o.getInt("v") != 1) throw IOException("made for a newer app")
        val f = o.getJSONObject("files"); val from = o.getJSONArray("from").let { a -> List(a.length()) { a.getString(it) } }
        if (from.isEmpty() || !BuildConfig.TRIAL && from.any { s -> OURS.none { s.startsWith(it) } }) throw IOException("unknown source")
        return News(o.getLong("at"), from, f.keys().asSequence().associateWith { k -> f.getJSONObject(k).let { Piece(it.getString("f"), it.getInt("n"), it.getString("sha")) } })
    }

    private suspend fun get(n: News, p: Piece, slow: Int = 15_000): ByteArray = any(n) { get(it + p.name, p.size, p.sha, slow) }

    /** Tries every source until one gives something whole. Some networks in India do not reach all servers of GitHub. */
    private suspend fun <T> any(n: News, work: suspend (String) -> T): T {
        var last: Exception? = null
        for (s in n.from) try { return work(s).also { if (n.from.first() != s) n.from = listOf(s) + (n.from - s) } } catch (e: Exception) { currentCoroutineContext().ensureActive(); Log.w("NearlyThere", "another source, because $e"); last = e }
        throw last!!
    }

    /** Fetches a file, or the [size] bytes of it that begin at [from]. */
    private suspend fun get(url: String, size: Int = 0, sha: String? = null, slow: Int = 15_000, from: Int = -1): ByteArray = runInterruptible {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            // For each address of the server. When one does not answer, the next is tried.
            c.connectTimeout = 3_000; c.readTimeout = slow; c.useCaches = false; c.setRequestProperty("User-Agent", "NearlyThere")
            // Otherwise the size would be that of a packed answer.
            c.setRequestProperty("Accept-Encoding", "identity")
            if (from >= 0) c.setRequestProperty("Range", "bytes=$from-${from + size - 1}")
            if (c.responseCode != if (from >= 0) 206 else 200) throw IOException("answer ${c.responseCode}")
            val most = if (size > 0) size else 200_000
            val b = c.inputStream.use { s -> val o = java.io.ByteArrayOutputStream(if (size > 0) size else 8_192); val p = ByteArray(1 shl 15); while (true) { val n = s.read(p); if (n < 0) break; o.write(p, 0, n); if (o.size() > most) throw IOException("too much") }; o.toByteArray() }
            if (size > 0 && b.size != size) throw IOException("${b.size} bytes instead of $size")
            if (sha != null && MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) } != sha) throw IOException("damaged on the way")
            b
        } finally { c.disconnect() }
    }

    private companion object {
        const val OFTEN = 600_000L; const val HOUR = 3_600_000L; const val TRIAL = "http://10.0.2.2:5700/"
        val OURS = listOf("https://vikramma27.github.io/nearly-there-app/", "https://github.com/vikramma27/nearly-there-app/")
        val PAGE = if (BuildConfig.TRIAL) TRIAL + "live.json" else "https://vikramma27.github.io/nearly-there-app/live.json"
        val SPARE = if (BuildConfig.TRIAL) TRIAL + "spare.json" else "https://github.com/vikramma27/nearly-there-app/releases/download/live/live.json"
    }
}
