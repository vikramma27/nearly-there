package app.nearlythere

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.core.content.edit
import app.nearlythere.engine.Meetup
import app.nearlythere.engine.Mode
import app.nearlythere.engine.Spot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/** What this phone knows about its owner. It stays on the phone; only the name is shown to the friend in a meetup. */
class Me(private val c: Context) {
    data class Past(val place: Meetup.Place, val friend: String, val on: Long)
    /** Something of an old meetup that is still in the database, for example because the phone was offline at the end. */
    data class Leftover(val id: String, val code: String?, val host: Boolean)

    private val prefs = c.getSharedPreferences("me", Context.MODE_PRIVATE)
    private val _name = MutableStateFlow(prefs.getString("name", null)?.takeIf { prefs.getBoolean("adult", false) })
    private val _favourites = MutableStateFlow(places("favourites"))
    private val _past = MutableStateFlow(array("past").map { Past(place(it), it.getString("friend"), it.getLong("on")) })

    /** Null until the person has given a name and said that they are 18 or older. */
    val name: StateFlow<String?> = _name
    val favourites: StateFlow<List<Meetup.Place>> = _favourites
    val past: StateFlow<List<Past>> = _past

    /** Made up by the app, tied to nothing on the phone. It tells apart two phones of the same person. */
    val device: String by lazy { prefs.getString("device", null) ?: UUID.randomUUID().toString().also { prefs.edit { putString("device", it) } } }
    var mode: Mode
        get() = Mode.entries.firstOrNull { it.name == prefs.getString("mode", null) } ?: Mode.TWO_WHEELER
        set(v) = prefs.edit { putString("mode", v.name) }

    fun start(name: String) {
        val clean = tidy(name)
        require(clean.isNotEmpty())
        prefs.edit { putString("name", clean); putBoolean("adult", true) }
        _name.value = clean
    }

    fun favourite(p: Meetup.Place, on: Boolean) {
        _favourites.value = _favourites.value.filter { it.id != p.id } + if (on) listOf(p) else emptyList()
        prefs.edit { putString("favourites", JSONArray(_favourites.value.map(::json)).toString()) }
    }

    fun remember(p: Past) = keep((listOf(p) + _past.value).take(50))
    fun forgetPast() = keep(emptyList())
    private fun keep(l: List<Past>) {
        _past.value = l
        prefs.edit { putString("past", JSONArray(l.map { json(it.place).put("friend", it.friend).put("on", it.on) }).toString()) }
    }

    var leftovers: List<Leftover>
        get() = array("leftovers").map { Leftover(it.getString("id"), it.optString("code").ifEmpty { null }, it.getBoolean("host")) }
        set(v) = prefs.edit { putString("leftovers", JSONArray(v.map { JSONObject().put("id", it.id).put("code", it.code ?: "").put("host", it.host) }).toString()) }

    /** Everything on this phone, gone. */
    fun forget() {
        prefs.edit { clear() }
        _name.value = null; _favourites.value = emptyList(); _past.value = emptyList()
    }

    private fun array(key: String): List<JSONObject> = runCatching { JSONArray(prefs.getString(key, "[]")).let { a -> List(a.length(), a::getJSONObject) } }.getOrDefault(emptyList())
    private fun places(key: String) = array(key).mapNotNull { runCatching { place(it) }.getOrNull() }
    private fun place(o: JSONObject) = Meetup.Place(o.getString("id"), o.getString("n"), Spot(o.getDouble("lat"), o.getDouble("lon")))
    private fun json(p: Meetup.Place) = JSONObject().put("id", p.id).put("n", p.name).put("lat", p.spot.lat).put("lon", p.spot.lon)

    companion object {
        const val LONGEST = 40
        /** One line, no invisible signs that could turn the text around on the friend's phone. */
        fun tidy(s: String): String {
            val seen = s.filterNot { it.isISOControl() || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' || it == '\u200B' }.trim().replace(Regex("\\s+"), " ")
            var end = minOf(seen.length, LONGEST)
            if (end < seen.length && end > 0 && seen[end - 1].isHighSurrogate()) end--
            return seen.take(end).trim()
        }

        /** Android 13 and later keeps the app's language itself. Before that the app does. */
        fun words(c: Context): Context {
            val tag = if (Build.VERSION.SDK_INT >= 33) null else c.getSharedPreferences("me", Context.MODE_PRIVATE).getString("language", null)
            return if (tag == null) c else c.createConfigurationContext(Configuration(c.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) })
        }

        /** Returns true when the screen has to be drawn again by the app itself. */
        fun speak(c: Context, tag: String): Boolean {
            if (Build.VERSION.SDK_INT >= 33) { c.getSystemService(android.app.LocaleManager::class.java).applicationLocales = LocaleList.forLanguageTags(tag); return false }
            c.getSharedPreferences("me", Context.MODE_PRIVATE).edit(commit = true) { putString("language", tag) }
            return true
        }
    }
}
