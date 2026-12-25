package app.nearlythere

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.wear.remote.interactions.RemoteActivityHelper
import app.nearlythere.engine.*
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

/**
 * The person's own watch. It gets what it shows from this phone, about once a second and only while someone looks at it. No position goes there, and the
 * watch can stop the sharing but never start it.
 */
class Wrist(private val app: NearlyThere) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var until = 0L; private var fast = true; private var feed: Job? = null; private var sent: ByteArray? = null
    @Volatile private var nodes = emptyList<String>(); private var asked = 0L
    private val cable = if (BuildConfig.TRIAL) Cable(Air2Wrist.PORT, true) { p, b -> heard(p, b) } else null

    /** What is on the other end: most people have no watch, and then the app never speaks of one. */
    enum class Watch { NONE, WITHOUT_APP, READY }
    private val _watch = MutableStateFlow(Watch.NONE); val watch: StateFlow<Watch> = _watch
    private val prefs = app.getSharedPreferences("wrist", Context.MODE_PRIVATE)
    /** The watch opens the directions by itself when they start on the phone. */
    val opens = MutableStateFlow(prefs.getBoolean("opens", true)); val buzzes = MutableStateFlow(prefs.getBoolean("buzzes", true))
    fun opens(on: Boolean) { opens.value = on; prefs.edit().putBoolean("opens", on).apply() }
    fun buzzes(on: Boolean) { buzzes.value = on; prefs.edit().putBoolean("buzzes", on).apply() }

    /** Asks whether a watch is there now, and whether it has this app. */
    suspend fun look(): Watch {
        val w = withContext(Dispatchers.IO) {
            if (cable != null) return@withContext if (cable.on) Watch.READY else Watch.NONE
            try {
                val there = Wearable.getCapabilityClient(app).getCapability(Air2Wrist.WATCH, CapabilityClient.FILTER_REACHABLE).await().nodes.map { it.id }
                nodes = there; asked = SystemClock.elapsedRealtime()
                if (there.isNotEmpty()) Watch.READY else if (Wearable.getNodeClient(app).connectedNodes.await().isNotEmpty()) Watch.WITHOUT_APP else Watch.NONE
            } catch (e: CancellationException) { throw e } catch (e: Exception) { Watch.NONE }
        }
        _watch.value = w; return w
    }

    /** Opens the app on the watch. False when there is none, or when it did not work. */
    suspend fun show(): Boolean {
        if (look() != Watch.READY) return false
        return withContext(Dispatchers.IO) {
            if (cable != null) return@withContext cable.send(Air2Wrist.OPEN, ByteArray(0))
            val i = Intent(Intent.ACTION_VIEW, Uri.parse(Air2Wrist.LINK)).addCategory(Intent.CATEGORY_BROWSABLE)
            nodes.count { n -> try { RemoteActivityHelper(app, Dispatchers.IO.asExecutor()).startRemoteActivity(i, n).get(10, TimeUnit.SECONDS); true } catch (e: Exception) { Log.i("NearlyThere", "watch did not open: ${e.message}"); false } } > 0
        }
    }
    /** Directions have just started on the phone. */
    fun begin() { if (opens.value) scope.launch { show() } }

    /** The watch learns when a trip begins and ends, so that it can offer itself on the watch face. */
    fun follow(session: Session) {
        scope.launch { combine(session.sharing, app.guide.state) { s, g -> s || g is Guide.State.On }.distinctUntilChanged().drop(1).collect { send(if (it) Air2Wrist.BEGIN else Air2Wrist.END, ByteArray(0)) } }
    }

    fun buzz(b: Buzz?) { if (b != null && buzzes.value) scope.launch { send(Air2Wrist.BUZZ, byteArrayOf(b.ordinal.toByte())) } }

    fun heard(path: String, data: ByteArray) {
        scope.launch {
            val s = app.session; val trip = glance().phase == Glance.Phase.TRIP
            when (path) {
                Air2Wrist.HELLO -> { until = SystemClock.elapsedRealtime() + 25_000; fast = data.firstOrNull() != 0.toByte(); sent = null; if (feed?.isActive != true) feed = launch { feed() } }
                Air2Wrist.BYE -> { until = 0; feed?.cancel() }
                Air2Wrist.HERE -> if (trip) { Log.i("NearlyThere", "watch: here"); s.arrived() }
                Air2Wrist.STOP -> { Log.i("NearlyThere", "watch: stop"); if (s.sharing.value) s.stop() }
                Air2Wrist.VOICE -> app.guide.speak(!app.guide.spoken.value)
                Air2Wrist.END_GUIDE -> app.guide.stop()
            }
            if (path != Air2Wrist.HELLO && path != Air2Wrist.BYE) push()
        }
    }

    private suspend fun feed() { while (SystemClock.elapsedRealtime() < until) { push(); delay(if (fast) 1_000 else 5_000) } }
    private suspend fun push() { val b = glance().bytes(); if (!b.contentEquals(sent)) { sent = b; send(Air2Wrist.GLANCE, b) } }

    private suspend fun send(path: String, data: ByteArray): Unit = withContext(Dispatchers.IO) {
        if (cable != null) { cable.send(path, data); return@withContext }
        try {
            // Most people have no watch. Then this is asked again only now and then.
            val now = SystemClock.elapsedRealtime()
            if (now - asked > (if (nodes.isEmpty() && path == Air2Wrist.GLANCE) 5_000 else 30_000) || nodes.isEmpty() && path != Air2Wrist.GLANCE) { asked = now; nodes = Wearable.getCapabilityClient(app).getCapability(Air2Wrist.WATCH, CapabilityClient.FILTER_REACHABLE).await().nodes.map { it.id } }
            for (n in nodes) Wearable.getMessageClient(app).sendMessage(n, path, data).await()
        } catch (e: CancellationException) { throw e } catch (e: Exception) { nodes = emptyList(); Log.i("NearlyThere", "watch: ${e.message}") }
    }

    fun glance(): Glance {
        val c = Me.words(app); val tag = c.resources.configuration.locales[0].language; val s = app.session; val g = app.guide.state.value as? Guide.State.On; val voice = app.guide.spoken.value
        val o = s.state.value as? Session.State.Open ?: return Glance(Glance.Phase.NONE, tag, voice = voice)
        val f = o.friend; val live = s.friend.value; val now = s.now.value; val sharing = s.sharing.value; val there = f?.trip == Trip.ARRIVED; val here = o.mine?.trip == Trip.ARRIVED; val presence = s.presence(o, now)
        val phase = when { here && there -> Glance.Phase.BOTH; here -> Glance.Phase.HERE; sharing || app.guide.state.value.let { it is Guide.State.On || it is Guide.State.Preparing } -> Glance.Phase.TRIP; o.m.venue != null -> Glance.Phase.SETTLED; f != null -> Glance.Phase.PLACES; else -> Glance.Phase.WAITING }
        val how = when (f?.trip) {
            null -> Glance.How.NOT_YET; Trip.ARRIVED -> Glance.How.ARRIVED; Trip.STOPPED, Trip.NO_PERMISSION -> Glance.How.STOPPED
            Trip.SHARING -> when (presence) { Presence.LIVE -> Glance.How.MOVING; Presence.STALE -> Glance.How.OLD; Presence.OFFLINE -> Glance.How.OFFLINE }
        }
        return Glance(phase, tag, f?.name ?: c.getString(R.string.your_friend), o.m.venue?.name.orEmpty(), sharing, g?.let { Eta(it.now.seconds.toInt()) } ?: s.mine.value.eta.takeIf { sharing },
            if (there) Eta(0) else live?.eta?.let { Eta(it, f?.rough == true || live.weak) }, how, if (f == null) c.getString(R.string.waiting_friend) else friendWords(c, f, live, now, presence).first, g?.let { turn(c, it) }, voice)
    }

    private fun turn(c: Context, g: Guide.State.On): Glance.Turn? {
        val s = g.now.sign ?: return null; val way = g.scene.way; val r = g.scene.route
        // A second may have passed since the last reading. The watch goes on from here by itself.
        val on = (g.now.speed * ((SystemClock.elapsedRealtime() - g.since) / 1000f).coerceIn(0f, 2f)).coerceAtMost(g.now.gap); val at = g.now.at + on
        return Glance.Turn(s.kind, s.side, s.exit, (g.now.gap - on).toInt(), Words.title(c, s), Words.detail(c, s, g.place.name), (g.now.metres - on).toInt(), g.now.speed, Glance.Ahead.of(r, at),
            if (s.wrong.isEmpty()) Glance.Ahead.NONE else Glance.Ahead.other(way.net.track(s.wrong), s.at, r, at), g.now.lost, r.at(at).z)
    }
}

/** How the friend is doing, in one sentence, with its picture. */
fun friendWords(c: Context, f: Who, live: Session.Live?, now: Long, presence: Presence): Pair<String, Int> {
    val age = live?.let { ((now - it.at) / 1000).coerceAtLeast(0) } ?: 0
    return when (f.trip) {
        null -> c.getString(R.string.f_not_started, f.name) to R.drawable.i_clock
        Trip.ARRIVED -> c.getString(R.string.said_arrived, f.name) to R.drawable.i_check
        Trip.STOPPED -> c.getString(R.string.said_stopped, f.name) to R.drawable.i_stop
        Trip.NO_PERMISSION -> c.getString(R.string.said_no_permission, f.name) to R.drawable.i_offline
        Trip.SHARING -> when (presence) {
            Presence.OFFLINE -> c.getString(R.string.f_offline, f.name, c.getString(R.string.minutes, (age / 60).toInt().coerceAtLeast(2))) to R.drawable.i_offline
            Presence.STALE -> c.getString(R.string.f_stale, f.name, age.toInt()) to R.drawable.i_warning
            Presence.LIVE -> if (live?.spot == null) c.getString(R.string.f_first, f.name) to R.drawable.i_clock else if (live.weak) c.getString(R.string.f_weak, f.name) to R.drawable.i_warning else c.getString(R.string.f_live, f.name) to R.drawable.i_pin
        }
    }
}

/** Google's part of Android wakes this when the watch says something, also when the app is closed. Only the app with the same signature on the person's own watch is heard. */
class WristService : WearableListenerService() {
    override fun onMessageReceived(e: MessageEvent) { (application as NearlyThere).wrist.heard(e.path, e.data) }
}
