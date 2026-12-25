package app.nearlythere

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

/** What this phone knows about its owner. It stays on the phone; only the name is shown to the friend in a meetup. */
class Me(c: Context) {
    private val prefs = c.getSharedPreferences("me", Context.MODE_PRIVATE)
    private val _name = MutableStateFlow(prefs.getString("name", null)?.takeIf { prefs.getBoolean("adult", false) })
    /** Null until the person has given a name and said that they are 18 or older. */
    val name: StateFlow<String?> = _name

    /** Made up by the app, tied to nothing on the phone. It tells apart two phones of the same person. */
    val device: String by lazy { prefs.getString("device", null) ?: UUID.randomUUID().toString().also { prefs.edit { putString("device", it) } } }

    fun start(name: String) {
        val clean = tidy(name)
        require(clean.isNotEmpty())
        prefs.edit { putString("name", clean); putBoolean("adult", true) }
        _name.value = clean
    }

    companion object {
        const val LONGEST = 40
        /** One line, no invisible signs that could turn the text around on the friend's phone. */
        fun tidy(s: String): String {
            val seen = s.filterNot { it.isISOControl() || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' || it == '\u200B' }.trim().replace(Regex("\\s+"), " ")
            var end = minOf(seen.length, LONGEST)
            if (end < seen.length && end > 0 && seen[end - 1].isHighSurrogate()) end--
            return seen.take(end).trim()
        }
    }
}
