package app.nearlythere

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.nearlythere.engine.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine

/** Shares the position during a trip, always under a visible notification with a Stop button. It is never restarted by Android. */
class TripService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wake: PowerManager.WakeLock? = null
    private var work: Job? = null

    override fun onBind(i: Intent?) = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        val app = application as NearlyThere; val s = app.session
        val o = s.state.value as? Session.State.Open
        when (i?.action) { STOP -> { s.stop(); stopSelf(); return START_NOT_STICKY }; HERE -> { if (s.sharing.value) s.arrived(); return START_NOT_STICKY } }
        try { ServiceCompat.startForeground(this, ID, app.notices.trip(o?.friend?.name ?: "", true, null, null), if (android.os.Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0) }
        catch (e: Exception) { s.stop(if (app.where.allowed == Where.Allowed.NO) Trip.NO_PERMISSION else Trip.STOPPED); stopSelf(); return START_NOT_STICKY }
        val venue = o?.m?.venue
        if (venue == null || !s.sharing.value) { stopSelf(); return START_NOT_STICKY }
        if (work == null) work = scope.launch { go(app, s, venue.spot, o.mine?.mode ?: Mode.TWO_WHEELER) }
        return START_NOT_STICKY
    }

    private suspend fun go(app: NearlyThere, s: Session, venue: Spot, mode: Mode) = coroutineScope {
        // Without this the processor may sleep between two readings while the screen is off.
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nearlythere:trip").apply { acquire(Times.LIFE + Times.EXTENSION) }
        launch { notify(app, s) }
        launch { s.state.collect { if (it !is Session.State.Open) stopSelf() } }

        val moving = launch {
            val rough = app.where.allowed != Where.Allowed.EXACT
            var reach: Roads.Reach? = null
            launch { reach = withContext(Dispatchers.Default) { app.data.roads().await()?.to(venue, mode) } }
            val pace = Pace(); val filter = Filter(rough); val arrival = Arrival(venue); val sender = Sender()
            var sentAt = 0L; var mock = false
            fun send(f: Fix, weak: Boolean, force: Boolean) {
                val typical = reach?.eta(f.spot) ?: Roads.guess(f.spot, venue, mode)
                // The first time comes from the roads. Then it follows how fast this trip really goes.
                if (!rough && !weak && reach != null) pace.take(f.spot, typical.seconds, f.at)
                val e = typical.copy(seconds = pace.real(typical.seconds), rough = typical.rough || rough)
                s.mine.value = Session.Mine(f.spot, e, weak, mock)
                if ((force || sender.due(f)) && s.position(f.spot, e, weak || rough)) { sender.sent(f); sentAt = SystemClock.elapsedRealtime() }
            }
            launch {
                // Says "still here" while no new reading comes: standing still, in a basement, or with the GPS switched off.
                while (true) {
                    delay(2_000)
                    val l = filter.last; val now = SystemClock.elapsedRealtime()
                    if (l != null && now - sentAt >= Sender.STILL) send(l, now - l.at > 30_000, true)
                    else if (l == null) s.mine.value = Session.Mine(null, null, !app.where.isOn, mock)
                }
            }
            launch { s.link.collect { if (it == Session.Link.ONLINE) filter.last?.let { l -> send(l, SystemClock.elapsedRealtime() - l.at > 30_000, true) } } }
            try {
                app.where.fixes(4_000).collect { f ->
                    when (filter.take(f)) {
                        Filter.Verdict.GOOD -> {
                            mock = false; send(f, false, false)
                            // An approximate position can never prove an arrival. Then the person taps "I'm here".
                            if (!rough && arrival.take(f)) s.arrived()
                        }
                        Filter.Verdict.MOCK -> { mock = true; s.mine.value = s.mine.value.copy(mock = true) }
                        Filter.Verdict.WEAK, Filter.Verdict.JUMP -> s.mine.value = s.mine.value.copy(weak = true)
                        Filter.Verdict.OLD -> {}
                    }
                }
            } catch (e: SecurityException) { s.stop(Trip.NO_PERMISSION); stopSelf() }
        }
        // After arriving nothing is read or sent any more. The notification stays only to tell when the friend comes.
        launch { s.sharing.collect { if (!it) { moving.cancel(); wake?.let { w -> if (w.isHeld) w.release() } } } }
    }

    private suspend fun notify(app: NearlyThere, s: Session) {
        var shown: List<Any?>? = null
        combine(s.sharing, s.mine, s.friend, s.state) { sharing, mine, friend, st -> listOf(sharing, mine.eta?.let { Eta(it.minutes * 60, it.rough) }, friend?.eta?.let { Eta(it).minutes * 60 }, (st as? Session.State.Open)?.friend?.name ?: "") }.collect { now ->
            if (now == shown) return@collect
            shown = now
            if (app.notices.allowed) @Suppress("MissingPermission") NotificationManagerCompat.from(this).notify(ID, app.notices.trip(now[3] as String, now[0] as Boolean, now[1] as Eta?, now[2] as Int?))
        }
    }

    override fun onDestroy() { scope.cancel(); wake?.let { if (it.isHeld) it.release() }; super.onDestroy() }

    companion object {
        const val STOP = "stop"; const val HERE = "here"; private const val ID = 1
        fun start(c: Context) = ContextCompat.startForegroundService(c, Intent(c, TripService::class.java))
        fun stop(c: Context) { c.stopService(Intent(c, TripService::class.java)) }
    }
}
