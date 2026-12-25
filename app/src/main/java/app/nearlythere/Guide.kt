package app.nearlythere

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.PowerManager
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.nearlythere.engine.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/**
 * Directions of the app's own, worked out on the phone. They have nothing to do with sharing: no position leaves the phone for them, and they can run
 * with or without it. They start only from the screen and always show a notification.
 */
class Guide(private val app: NearlyThere) {
    sealed interface State {
        data object Off : State
        data class Preparing(val place: Meetup.Place) : State
        /** No way was found, or the phone may not know exactly where it is. */
        data class None(val place: Meetup.Place) : State
        /** [since] is when [now] was true, in time since the phone started. */
        data class On(val place: Meetup.Place, val scene: Picture, val now: Now, val since: Long, val weak: Boolean, val arrived: Boolean, /** Seconds still to go at the real pace of this trip. */ val left: Int, /** When the map was like the roads used here. */ val roads: Long) : State
    }

    private val _state = MutableStateFlow<State>(State.Off)
    val state: StateFlow<State> = _state
    var place: Meetup.Place? = null; private set
    var mode = Mode.CAR; private set
    private val prefs = app.getSharedPreferences("guide", Context.MODE_PRIVATE)
    /** The person has read that signs and rules come before anything the app says. */
    var agreed: Boolean get() = prefs.getBoolean("agreed", false); set(v) = prefs.edit().putBoolean("agreed", v).apply()
    /** The directions fill the screen. They go on, with voice and notification, when the person looks at something else. */
    val open = MutableStateFlow(false)
    /** False when the phone cannot speak the language of the app. */
    val able = MutableStateFlow(true)
    val spoken = MutableStateFlow(prefs.getBoolean("spoken", true))
    fun speak(on: Boolean) { spoken.value = on; prefs.edit().putBoolean("spoken", on).apply() }

    fun start(p: Meetup.Place, m: Mode) {
        place = p; mode = m; _state.value = State.Preparing(p); open.value = true
        ContextCompat.startForegroundService(app, Intent(app, GuideService::class.java)); app.wrist.begin()
    }

    fun stop() { _state.value = State.Off; open.value = false; app.stopService(Intent(app, GuideService::class.java)) }
    internal fun set(s: State) { if (_state.value !is State.Off) _state.value = s }

    private val file by lazy {
        // The asset is stored as it is, so one can read right from the middle of it.
        NetFile { offset, length ->
            app.assets.openFd("guide.ntr").use { fd -> fd.createInputStream().use { s -> var left = offset.toLong(); while (left > 0) { val n = s.skip(left); if (n <= 0) error("cut off"); left -= n }; ByteArray(length).also { b -> var n = 0; while (n < length) { val m = s.read(b, n, length - n); if (m < 0) error("cut off"); n += m } } } }
        }
    }

    /** When the map was like the roads that were opened last. */
    var roadsAt = 0L; private set
    /** Fetches the newest roads of the way while there is still time and a network. */
    suspend fun ready(from: Spot, to: Spot, m: Mode) { if (m != Mode.TRANSIT) try { prepare(from, to, m, 60_000) } catch (e: Exception) { if (e is CancellationException) throw e; Log.w("NearlyThere", "directions not ready: $e") } catch (e: OutOfMemoryError) { Log.w("NearlyThere", "directions: no room") } }

    /** Opens the roads between here and there. */
    internal suspend fun prepare(from: Spot, to: Spot, mode: Mode, patience: Long = 8_000): Net.Goal? = withContext(Dispatchers.Default) {
        val t = System.nanoTime()
        val rough = app.data.roads().await()?.to(to, mode)?.way(from).orEmpty()
        val spots = (if (rough.size > 1) rough else (0..20).map { Spot(from.lat + (to.lat - from.lat) * it / 20, from.lon + (to.lon - from.lon) * it / 20) }) + from + to
        val (net, at) = app.live.around(file, spots, from, patience); roadsAt = at
        net.goal(to, mode).also { Log.i("NearlyThere", "directions: ${net.roads} roads ready in ${(System.nanoTime() - t) / 1_000_000} ms") }
    }
}

class GuideService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var work: Job? = null; private var wake: PowerManager.WakeLock? = null; private var voice: Voice? = null
    private val nt get() = application as NearlyThere

    override fun onBind(i: Intent?) = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        if (i?.action == STOP) { nt.guide.stop(); stopSelf(); return START_NOT_STICKY }
        try { ServiceCompat.startForeground(this, ID, nt.notices.guiding(null), if (android.os.Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0) }
        catch (e: Exception) { nt.guide.stop(); stopSelf(); return START_NOT_STICKY }
        val p = nt.guide.place ?: run { stopSelf(); return START_NOT_STICKY }
        work?.cancel(); work = scope.launch { go(p, nt.guide.mode) }
        return START_NOT_STICKY
    }

    private suspend fun go(place: Meetup.Place, mode: Mode) = coroutineScope {
        val g = nt.guide; val words = Me.words(this@GuideService)
        if (wake == null) wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nearlythere:guide").apply { acquire(Times.LIFE + Times.EXTENSION) }
        val v = voice ?: Voice(this@GuideService) { g.able.value = false }.also { voice = it }
        var drive: Drive? = null; var goal: Net.Goal? = null; var scene: Picture? = null; val caller = Caller(); val pace = Pace(); var preparing: Job? = null; var asked = 0L; var weakSince = 0L
        // When the meetup is over there is nothing to drive to.
        launch { nt.session.state.collect { if (it !is Session.State.Open && it !is Session.State.Opening) { g.stop(); stopSelf() } } }
        launch { air().collect { (hpa, at) -> drive?.air?.take(hpa, at) } }
        launch {
            var shown: String? = null
            g.state.collect { s -> val t = Words.notice(words, s); if (t != shown && nt.notices.allowed) { shown = t; @Suppress("MissingPermission") NotificationManagerCompat.from(this@GuideService).notify(ID, nt.notices.guiding(t)) } }
        }
        // Someone may switch the position off, or never get one in a basement.
        launch { delay(45_000); if (drive == null && preparing == null) g.set(Guide.State.None(place)) }
        fun show(d: Drive, at: Long, weak: Boolean, arrived: Boolean = false) {
            val sc = scene?.takeIf { it.way === d.way } ?: Picture(d.way).also { scene = it }
            val n = d.now(); g.set(Guide.State.On(place, sc, n, at, weak, arrived, pace.real(n.seconds.toInt()), g.roadsAt))
        }
        try {
            nt.where.fixes(1_000).collect { f ->
                val d = drive
                if (d == null) {
                    if (preparing != null || f.accuracy > 100) return@collect
                    preparing = launch {
                        val t = System.nanoTime()
                        val net = try { g.prepare(f.spot, place.spot, mode) } catch (e: Exception) { if (e is CancellationException) throw e; Log.e("NearlyThere", "directions: $e"); null } catch (e: OutOfMemoryError) { Log.e("NearlyThere", "directions: no room"); null }
                        val way = net?.let { withContext(Dispatchers.Default) { it.way(f.spot) } }
                        if (net == null || way == null) { g.set(Guide.State.None(place)); stopSelf(); return@launch }
                        Log.i("NearlyThere", "directions: ${way.long.toInt()} m, ${way.signs.size} signs, first way after ${(System.nanoTime() - t) / 1_000_000} ms")
                        goal = net; drive = Drive(net, way).also { withContext(Dispatchers.Default) { scene = Picture(way) }; show(it, SystemClock.elapsedRealtime(), false) }; trace(way)
                        if (g.spoken.value) v.say(Words.start(words, way, place.name))
                    }
                    return@collect
                }
                // In a tunnel or between high houses a bad position is worse than none.
                if (f.accuracy > 60) { if (weakSince == 0L) weakSince = f.at; if (f.at - weakSince > 5_000) show(d, SystemClock.elapsedRealtime(), true); return@collect }
                weakSince = 0L
                val t = System.nanoTime(); val news = withContext(Dispatchers.Default) { d.take(f) }; val now = d.now()
                if (!now.lost) pace.take(f.spot, now.seconds.toInt(), f.at)
                show(d, f.at, false, news == Drive.News.ARRIVED)
                if (news == Drive.News.NEW_WAY) { Log.i("NearlyThere", "directions: new way after ${(System.nanoTime() - t) / 1_000_000} ms, ${d.way.long.toInt()} m"); trace(d.way) }
                when (news) {
                    Drive.News.ARRIVED -> { Log.i("NearlyThere", "directions: arrived"); nt.wrist.buzz(Buzz.ARRIVED); if (g.spoken.value) v.say(Words.arrived(words, d.way.signs.last(), place.name)); delay(6_000); g.stop(); stopSelf() }
                    else -> {
                        if (news == Drive.News.NEW_WAY && g.spoken.value) v.say(Words.newWay(words, d.mistake))
                        // Spoken or not, a sign counts as said. Otherwise switching the voice on would bring up old ones.
                        caller.take(d.way, now)?.let { c -> val text = Words.call(words, c); Log.i("NearlyThere", "says: $text"); if (c.stage != Call.Stage.FAR) nt.wrist.buzz(Buzz.of(c.sign)); if (g.spoken.value) v.say(text) }
                    }
                }
                // Too far from the roads that were opened: open those around here.
                if (now.lost && f.at - asked > 15_000) {
                    asked = f.at
                    launch { val n = runCatching { g.prepare(f.spot, place.spot, mode) }.getOrNull(); val w = n?.let { withContext(Dispatchers.Default) { it.way(f.spot) } }; if (n != null && w != null) { goal = n; drive = Drive(n, w) } }
                }
            }
        } catch (e: SecurityException) { g.set(Guide.State.None(place)); stopSelf() }
    }

    /** Only in the test version: the test drives along the way that the app has found. A published app never writes a place into its log. */
    private fun trace(w: Way) {
        if (!BuildConfig.TRIAL) return
        val all = (0..(w.long / 15).toInt()).map { w.track.at(it * 15f).let { p -> w.net.plane.spot(p.x, p.y) to p.z } }.chunked(50); val name = System.nanoTime() / 1_000_000
        all.forEachIndexed { i, l -> Log.i("NearlyThere", "route $name $i/${all.size} " + l.joinToString(" ") { (s, z) -> String.format(Locale.US, "%.6f,%.6f,%.1f", s.lat, s.lon, z) }) }
        w.signs.forEach { if (it.name != Name.NONE) Log.i("NearlyThere", "onto $name ${it.name}") }
        w.signs.forEach { Log.i("NearlyThere", "sign $name ${it.at.toInt()} ${it.kind} ${it.side} ${it.flyover}") }
    }

    /** The air pressure sensor, for phones that have one. */
    private fun air() = callbackFlow {
        val m = getSystemService(SensorManager::class.java); val s = m.getDefaultSensor(Sensor.TYPE_PRESSURE)
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { trySend(e.values[0] to e.timestamp / 1_000_000) }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (s != null) m.registerListener(l, s, 200_000)
        awaitClose { m.unregisterListener(l) }
    }

    override fun onDestroy() { scope.cancel(); voice?.close(); wake?.let { if (it.isHeld) it.release() }; if (nt.guide.state.value is Guide.State.On || nt.guide.state.value is Guide.State.Preparing) nt.guide.stop(); super.onDestroy() }

    companion object { const val STOP = "stop-guiding"; const val ID = 2 }
}

/** The phone's own voice. It works without a network when the language is on the phone, and turns music down while it speaks. */
class Voice(private val c: Context, private val mute: () -> Unit) {
    private var ready = false; private val waiting = ArrayList<String>(); private val audio = c.getSystemService(AudioManager::class.java)
    private val sound = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(sound).build()
    /** Without a voice for the language of the app it stays silent: Tamil words read by an English voice help nobody. */
    private var able = true
    private val tts: TextToSpeech = TextToSpeech(c) { s -> if (s == TextToSpeech.SUCCESS) begin() else none() }
    private fun none() { able = false; waiting.clear(); mute() }

    private fun begin() {
        val tag = Me.words(c).resources.configuration.locales[0].language
        val r = listOf(Locale.forLanguageTag("$tag-IN"), Locale.forLanguageTag(tag)).firstOrNull { tts.isLanguageAvailable(it) >= TextToSpeech.LANG_AVAILABLE }?.let { tts.setLanguage(it) } ?: TextToSpeech.LANG_NOT_SUPPORTED
        able = r >= TextToSpeech.LANG_AVAILABLE
        if (!able) { Log.i("NearlyThere", "voice: no $tag on this phone"); return none() }
        tts.setAudioAttributes(sound)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { audio.abandonAudioFocusRequest(focus) }
            @Deprecated("Older way") override fun onError(id: String?) { audio.abandonAudioFocusRequest(focus) }
        })
        ready = true; waiting.toList().also { waiting.clear() }.forEach(::say)
    }

    fun say(text: String) {
        if (!able) return
        if (!ready) { waiting.clear(); waiting += text; return }
        audio.requestAudioFocus(focus)
        // What is new counts. An older sentence is about a place that is already behind.
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, text)
    }
    fun close() { audio.abandonAudioFocusRequest(focus); tts.shutdown() }
}

/** Every sentence of the directions, for the card, the voice and the watch. */
object Words {
    private fun tamil(c: Context) = c.resources.configuration.locales[0].language == "ta"
    fun name(c: Context, n: Name) = if (tamil(c)) n.tamil.ifEmpty { n.latin }.ifEmpty { n.number } else n.latin.ifEmpty { n.number }

    fun distance(c: Context, m: Int) = if (m < 1000) c.getString(R.string.d_m, m) else c.getString(R.string.d_km, if (m >= 10_000) "${(m + 500) / 1000}" else String.format(Locale.US, "%.1f", m / 1000f))

    /** What to do, in as few words as possible. */
    fun title(c: Context, s: Sign): String = when (s.kind) {
        Sign.Kind.LEFT -> c.getString(R.string.s_left); Sign.Kind.RIGHT -> c.getString(R.string.s_right)
        Sign.Kind.SLIGHT_LEFT -> c.getString(R.string.s_slight_left); Sign.Kind.SLIGHT_RIGHT -> c.getString(R.string.s_slight_right)
        Sign.Kind.SHARP_LEFT -> c.getString(R.string.s_sharp_left); Sign.Kind.SHARP_RIGHT -> c.getString(R.string.s_sharp_right)
        Sign.Kind.U_TURN -> c.getString(R.string.s_u_turn); Sign.Kind.ROUNDABOUT -> c.getString(R.string.s_roundabout, s.exit)
        // Half way across a flyover there is nothing to take any more, only to stay on or to leave.
        Sign.Kind.UP -> c.getString(if (s.on) R.string.s_on_up else R.string.s_up); Sign.Kind.BELOW -> c.getString(if (s.on) R.string.s_on_leave else R.string.s_below)
        Sign.Kind.DOWN -> c.getString(if (s.on) R.string.s_on_down else R.string.s_down); Sign.Kind.OVER -> c.getString(if (s.on) R.string.s_on_out else R.string.s_over)
        Sign.Kind.KEEP_LEFT -> c.getString(R.string.s_keep_left); Sign.Kind.KEEP_RIGHT -> c.getString(R.string.s_keep_right)
        Sign.Kind.ARRIVE -> c.getString(R.string.s_arrive)
    }

    private fun side(c: Context, s: Side) = when (s) { Side.LEFT -> c.getString(R.string.side_left); Side.RIGHT -> c.getString(R.string.side_right); Side.NONE -> null }

    /** The line under it: which of the two roads, and what it is called. */
    fun detail(c: Context, s: Sign, place: String): String = when {
        s.kind == Sign.Kind.ARRIVE -> listOfNotNull(place, when (s.side) { Side.LEFT -> c.getString(R.string.on_left); Side.RIGHT -> c.getString(R.string.on_right); Side.NONE -> null }).joinToString(", ")
        s.kind.levels -> listOfNotNull(side(c, s.side), s.flyover.ifEmpty { null } ?: name(c, s.name).ifEmpty { null }).joinToString(", ")
        else -> name(c, s.name)
    }

    fun call(c: Context, k: Call): String {
        val s = k.sign; val far = c.getString(R.string.v_in, spoken(c, k.metres)); val road = name(c, s.name)
        val main = if (s.on) listOf(if (k.stage == Call.Stage.NOW) title(c, s) else "$far ${title(c, s)}", side(c, s.side).orEmpty().takeIf { k.stage != Call.Stage.FAR }.orEmpty()).filter { it.isNotEmpty() }.joinToString(", ") else when (s.kind) {
            // The warning against the wrong road comes first.
            Sign.Kind.UP -> when (k.stage) { Call.Stage.FAR -> "$far ${c.getString(R.string.v_up)}"; Call.Stage.NEAR -> "$far ${c.getString(R.string.v_up)}, ${side(c, s.side).orEmpty()}"; Call.Stage.NOW -> "${c.getString(R.string.v_up_now)}, ${side(c, s.side).orEmpty()}" }
            Sign.Kind.BELOW -> when (k.stage) { Call.Stage.FAR -> "$far ${c.getString(R.string.v_below)}"; Call.Stage.NEAR -> "$far ${c.getString(R.string.v_below)}, ${side(c, s.side).orEmpty()}"; Call.Stage.NOW -> "${c.getString(R.string.v_below_now)}, ${side(c, s.side).orEmpty()}" }
            Sign.Kind.DOWN -> if (k.stage == Call.Stage.NOW) "${c.getString(R.string.v_down)}, ${side(c, s.side).orEmpty()}" else "$far ${c.getString(R.string.v_down)}"
            Sign.Kind.OVER -> if (k.stage == Call.Stage.NOW) "${c.getString(R.string.v_over)}, ${side(c, s.side).orEmpty()}" else "$far ${c.getString(R.string.v_over)}"
            Sign.Kind.ARRIVE -> if (k.stage == Call.Stage.NOW) return "" else c.getString(R.string.v_place_in, spoken(c, k.metres))
            else -> { val t = title(c, s); val named = if (road.isEmpty() || k.stage == Call.Stage.NOW) t else c.getString(R.string.v_onto, t, road); if (k.stage == Call.Stage.NOW) named else "$far $named" }
        }.trim().trimEnd(',')
        val then = k.then?.takeIf { it.kind != Sign.Kind.ARRIVE }?.let { ". " + c.getString(R.string.v_then, title(c, it)) }.orEmpty()
        return "$main$then."
    }

    /** Written out, because a voice reads "m" as a letter. */
    private fun spoken(c: Context, m: Int) = if (m < 1000) c.getString(R.string.v_metres, m) else c.getString(R.string.v_km, String.format(Locale.US, "%.1f", m / 1000f).removeSuffix(".0"))

    fun start(c: Context, w: Way, place: String) = c.getString(R.string.v_start, place, spoken(c, Caller.round(w.long)))
    fun arrived(c: Context, s: Sign, place: String) = listOfNotNull(c.getString(R.string.v_arrived, place), when (s.side) { Side.LEFT -> c.getString(R.string.on_left); Side.RIGHT -> c.getString(R.string.on_right); Side.NONE -> null }).joinToString(", ") + "."
    fun newWay(c: Context, wrong: Sign?): String = listOfNotNull(when (wrong?.kind) { Sign.Kind.UP -> c.getString(R.string.v_are_below); Sign.Kind.BELOW -> c.getString(R.string.v_are_up); else -> null }, c.getString(R.string.v_new_way)).joinToString(" ")

    /** For the notification, in steps of fifty metres, so that it is not written anew every second. */
    fun notice(c: Context, s: Guide.State): String? {
        val o = s as? Guide.State.On ?: return null
        val n = o.now.sign ?: return null; val m = if (o.now.gap < 100) 50 else Caller.round(o.now.gap)
        return "${distance(c, m)} · ${title(c, n)}"
    }
}
