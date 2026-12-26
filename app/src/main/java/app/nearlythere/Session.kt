package app.nearlythere

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import app.nearlythere.engine.*
import com.google.firebase.database.ServerValue
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

/** Where someone starts from. */
data class Start(val spot: Spot, val rough: Boolean)

/**
 * The one open meetup of this phone. It lives as long as the process, is found again after a restart,
 * and never starts sharing a position by itself.
 */
class Session(private val app: NearlyThere) {
    enum class How { CANCELLED, LEFT, BOTH_HERE, EXPIRED, NEVER_CAME, GONE }
    enum class Link { CONNECTING, ONLINE, NO_INTERNET, BUSY }

    sealed interface State {
        data object None : State
        data object Opening : State
        data class Open(val m: Meetup, val me: String) : State {
            val mine get() = m.people[me]
            val friend get() = m.friendOf(me)?.let { m.people[it] }
            val host get() = m.host == me
        }
        data class Over(val how: How, val friend: String?, val place: Meetup.Place?) : State
    }

    /** The friend's last known position. It stays here when their phone falls silent, with its age, and goes when they stop. */
    data class Live(val spot: Spot?, val at: Long, val eta: Int?, val weak: Boolean)
    data class Mine(val spot: Spot?, val eta: Eta?, val weak: Boolean, val mock: Boolean)
    data class Said(val alert: Alert, val friend: String, val place: String?)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = app.getSharedPreferences("meetup", Context.MODE_PRIVATE)
    private val cloud get() = app.cloud
    private val me get() = app.me

    private val _state = MutableStateFlow<State>(State.None)
    val state: StateFlow<State> = _state
    private val _link = MutableStateFlow(Link.CONNECTING)
    val link: StateFlow<Link> = _link
    private val _friend = MutableStateFlow<Live?>(null)
    val friend: StateFlow<Live?> = _friend
    val mine = MutableStateFlow(Mine(null, null, false, false))
    /** True only between a tap on "Share and start" and the end of that trip. A restart makes it false. */
    private val _sharing = MutableStateFlow(false)
    val sharing: StateFlow<Boolean> = _sharing
    private val _now = MutableStateFlow(cloud.clock.now())
    /** Server time, once a second while a meetup is open. */
    val now: StateFlow<Long> = _now
    private val _said = MutableSharedFlow<Said>(extraBufferCapacity = 16)
    val said: SharedFlow<Said> = _said

    var code: String? = prefs.getString("code", null); private set
    private var id: String? = prefs.getString("id", null)
    private var job: Job? = null
    private var tidying: Job? = null
    private var alerts = Alerts()
    private val open get() = _state.value as? State.Open

    /**
     * What must be finished once it has begun. A tap often makes its own screen go away, and with it everything that the screen had started:
     * sharing that was cut off halfway counted as switched off.
     */
    private suspend fun <T> firm(work: suspend () -> T): T = scope.async { work() }.await()
    private val making = Mutex()
    private val count = Count(cloud)

    /** After signing in with Google outside a meetup: one short connection, only to count it. */
    fun signedIn() { if (id == null) scope.launch { making.withLock { if (id == null) { try { val uid = cloud.person(); cloud.connect(); count.here(uid, true) } catch (e: Exception) { if (e is CancellationException) throw e }; if (id == null) tidy(wait = true) } } } }

    // --- begin ---

    private val random = SecureRandom()
    private fun newId() = String(CharArray(20) { "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789".let { s -> s[random.nextInt(s.length)] } })

    private fun person(mode: Mode, start: Start?) = buildMap<String, Any> {
        put("name", me.name.value ?: "?"); put("device", me.device); put("mode", mode.name)
        if (start != null) put("start", mapOf("lat" to start.spot.lat, "lon" to start.spot.lon, "rough" to start.rough))
    }

    suspend fun create(mode: Mode, start: Start, wanted: Set<Category>, inMinutes: Int?): Unit = firm { making.withLock { if (id == null) offlineIfFailed {
        val uid = cloud.person(); cloud.connect()
        val m = newId()
        cloud.put("meetups/$m" to buildMap<String, Any> {
            put("host", uid); put("created", ServerValue.TIMESTAMP)
            if (wanted.isNotEmpty()) put("cats", wanted.joinToString(",") { it.name })
            if (inMinutes != null) put("meetAt", cloud.clock.now() + inMinutes * Times.MINUTE)
        })
        var c = ""
        for (attempt in 1..4) try {
            c = Invite.make(random)
            cloud.put("codes/$c" to mapOf("m" to m, "until" to cloud.clock.now() + Times.LIFE - Times.MINUTE), "meetups/$m/people/$uid" to person(mode, start))
            break
        } catch (e: Denied) { if (attempt == 4) throw Trouble(Trouble.Kind.FAILED) }
        begin(m, c, uid, true)
    } } }

    /** Returns true when this is the person's own invite. Then their meetup is simply opened again. */
    suspend fun join(c: String): Boolean = firm { offlineIfFailed {
        val t = System.nanoTime()
        val uid = cloud.person(); cloud.connect()
        val found = try { cloud.get("codes/$c") as? Map<*, *> } catch (e: Denied) { null }
        val m = found?.get("m") as? String ?: throw Trouble(Trouble.Kind.NO_SUCH_CODE)
        if (((found["until"] as? Number)?.toLong() ?: 0) < cloud.clock.now()) throw Trouble(Trouble.Kind.EXPIRED)
        var own = false
        try { cloud.put("meetups/$m/guest" to uid) } catch (e: Denied) {
            // Either it is mine already, or someone else has it. The database only lets me read it when it is mine.
            val there = try { Meetup.read(m, cloud.get("meetups/$m")) } catch (e: Denied) { null }
            if (there == null || there.closed != null) throw Trouble(Trouble.Kind.TAKEN)
            own = there.host == uid
        }
        Log.i("NearlyThere", "joined in ${(System.nanoTime() - t) / 1_000_000} ms")
        begin(m, c, uid, own)
        own
    } }

    private suspend fun <T> offlineIfFailed(work: suspend () -> T): T = try { work() } catch (e: Exception) {
        if (id == null) cloud.offline()
        throw if (e is Denied) Trouble(Trouble.Kind.FAILED) else e
    }

    private fun begin(m: String, c: String, uid: String, host: Boolean) {
        id = m; code = c; alerts = Alerts(); _friend.value = null; mine.value = Mine(null, null, false, false)
        prefs.edit { clear(); putString("id", m); putString("code", c); putString("uid", uid); putBoolean("host", host) }
        _state.value = State.Opening
        run()
    }

    // --- run ---

    private fun run() {
        val m = id ?: return
        job?.cancel()
        app.data.roads(); scope.launch { app.live.look() }
        job = scope.launch {
            launch { while (true) { _now.value = cloud.clock.now(); look(); delay(1_000) } }
            launch { reach() }
            var uid: String
            while (true) try { uid = cloud.person(); break } catch (e: Exception) { if (e is CancellationException) throw e; delay(5_000) }
            cloud.online()
            launch { count.here(uid, cloud.isGoogle) }
            launch { again { cloud.watch(".info/serverTimeOffset").collect { (it as? Number)?.let { o -> cloud.clock.set(o.toLong()) } } } }
            launch { friends(m) }
            var refused = 0
            while (true) try {
                cloud.watch("meetups/$m").collect { v ->
                    refused = 0
                    val read = Meetup.read(m, v)
                    if (read == null) over(How.GONE) else {
                        prefs.edit { putString("kept", JSONObject(v as Map<*, *>).toString()); putString("uid", uid) }
                        _state.value = State.Open(known(read, uid), uid)
                        changed(read, uid)
                    }
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // Right after a reconnect the server may not know yet who this is, so one refusal proves nothing.
                if (e is Denied && ++refused >= 3) { over(if ((open?.m?.end ?: Long.MAX_VALUE) <= cloud.clock.now()) How.EXPIRED else How.GONE); return@launch }
                delay(2_000)
            }
        }
    }

    private suspend fun again(work: suspend () -> Unit) { while (true) { try { work() } catch (e: Exception) { if (e is CancellationException) throw e }; delay(5_000) } }

    /** Watches the line to the database. */
    private suspend fun reach() = coroutineScope {
        var since = cloud.clock.now()
        val up = MutableStateFlow(false)
        launch { again { cloud.watch(".info/connected").collect { up.value = it == true; if (it == true) back() else since = cloud.clock.now() } } }
        while (true) {
            _link.value = when { up.value -> Link.ONLINE; !cloud.internet() -> { since = cloud.clock.now(); Link.NO_INTERNET }; cloud.clock.now() - since > 15_000 -> Link.BUSY; else -> Link.CONNECTING }
            withTimeoutOrNull(1_000) { val was = up.value; up.first { it != was } }
        }
    }

    /** After every new connection the server must be asked again to clean up when this phone goes silent. */
    private fun back() { if (_sharing.value) arm() }
    private fun arm() { val o = open ?: return; cloud.removeWhenGone("live/${o.m.id}/${o.me}") }

    private suspend fun friends(m: String) {
        _state.map { s -> (s as? State.Open)?.let { o -> o.m.friendOf(o.me)?.takeIf { o.friend?.trip == Trip.SHARING } } }.distinctUntilChanged().collectLatest { f ->
            if (f == null) { _friend.value = null; return@collectLatest }
            _friend.value = Live(null, cloud.clock.now(), null, false)
            again {
                cloud.watch("live/$m/$f").collect { v ->
                    val o = v as? Map<*, *> ?: return@collect
                    fun n(k: String) = (o[k] as? Number)?.toDouble()
                    val spot = runCatching { Spot(n("lat")!!, n("lon")!!) }.getOrNull() ?: return@collect
                    _friend.value = Live(spot, n("at")?.toLong() ?: return@collect, n("eta")?.toInt(), o["weak"] == true)
                }
            }
        }
    }

    /** Called whenever the meetup in the database has changed. */
    private fun changed(read: Meetup, uid: String) {
        val m = known(read, uid); val o = State.Open(m, uid)
        m.closed?.let { c ->
            if (c.by == uid && _state.value !is State.Open) return
            val how = when {
                c.why == Why.CANCELLED -> How.CANCELLED
                c.why == Why.LEFT -> How.LEFT
                m.end <= cloud.clock.now() -> How.EXPIRED
                // The friend's phone ended it and may already have removed its own arrival. The time tells which of the two endings it was.
                (last?.firstArrival ?: Long.MAX_VALUE) + Times.AFTER_FIRST_ARRIVAL - Times.MINUTE <= cloud.clock.now() -> How.NEVER_CAME
                else -> How.BOTH_HERE
            }
            return over(how)
        }
        last = m
        val mine = o.mine
        if (mine == null) cloud.send("meetups/${m.id}/people/$uid" to person(me.mode, null))
        else if (mine.device == me.device && mine.trip == Trip.SHARING && !_sharing.value)
            // The app was closed or the phone restarted while sharing. The friend is told, and only a tap starts it again.
            cloud.send("meetups/${m.id}/people/$uid/trip" to (if (app.where.allowed == Where.Allowed.NO) Trip.NO_PERMISSION else Trip.STOPPED).name)
        else if (mine.device != me.device && _sharing.value) {
            // Another phone of the same person took over. The last position of this one must not stay behind.
            _sharing.value = false; this.mine.value = Mine(null, null, false, false); TripService.stop(app)
            cloud.send("live/${m.id}/$uid" to null)
        }
        // Both like one and the same place: that settles it. Both phones may write; the database takes the first and refuses the second.
        if (m.venue == null && m.guest != null) (m.choice(uid) as? Choice.Agreed)?.let { a -> m.likes[uid]?.firstOrNull { it.id == a.id }?.let { settle(m.id, it) } }
        look()
    }
    private var last: Meetup? = null

    /** The meetup in which this phone has said "I'm here". An older state that was still on its way must neither show nor write anything else. */
    private var there: String? = null
    private fun known(m: Meetup, uid: String) = if (there == m.id && m.people[uid]?.device == me.device) m.arrived(uid, cloud.clock.now()) else m

    private fun map(p: Meetup.Place) = mapOf("n" to p.name.take(120), "lat" to p.spot.lat, "lon" to p.spot.lon)
    private fun settle(m: String, p: Meetup.Place) = cloud.send("meetups/$m/venue" to map(p) + ("id" to p.id))

    fun ending(o: State.Open, now: Long) = Ending.of(now, o.m.end, o.m.firstArrival, o.m.bothArrived)
    /** Someone who has set off in this very moment is not offline: the phone has only not begun to listen yet. */
    fun presence(o: State.Open, now: Long) = _friend.value?.takeIf { o.friend?.trip == Trip.SHARING }?.let { Presence.of(it.at, now) } ?: Presence.LIVE

    /** Once a second and on every change: what must be said, and is it over? */
    private fun look() {
        val o = open ?: return
        // Without the server's time nothing is ended or announced: this phone's clock may be hours wrong.
        if (o.m.closed != null || !cloud.clock.known) return
        val now = cloud.clock.now()
        val f = _friend.value
        val e = ending(o, now)
        for (a in alerts.take(Scene(o.friend != null, o.m.venue?.id, o.friend?.trip, presence(o, now), f?.eta, e, o.m.extended))) { Log.i("NearlyThere", "alert $a"); _said.tryEmit(Said(a, o.friend?.name ?: "", o.m.venue?.name)) }
        when {
            o.m.bothArrived -> over(How.BOTH_HERE)
            e == Ending.EXPIRED -> over(How.EXPIRED)
            e == Ending.OTHER_NEVER_CAME -> over(How.NEVER_CAME)
        }
    }

    // --- what the person does ---

    private suspend fun change(vararg v: Pair<String, Any?>) { val o = open ?: return; cloud.put(*v.map { "meetups/${o.m.id}/${it.first}" to it.second }.toTypedArray()) }

    suspend fun start(mode: Mode, s: Start) { val o = open ?: return; me.mode = mode; change("people/${o.me}" to person(mode, s)) }
    suspend fun like(p: Meetup.Place, on: Boolean) { val o = open ?: return; change("likes/${o.me}/${p.id}" to if (on) map(p) else null) }
    /** Used when both like several places and one of them has to be picked. */
    suspend fun choose(p: Meetup.Place) { val o = open ?: return; try { change("venue" to map(p) + ("id" to p.id)) } catch (e: Denied) { /* the friend was faster; their choice is on its way here */ } }
    /** Also takes back the like, else the same place would be settled again at once. */
    suspend fun reopen() { val o = open ?: return; val v = o.m.venue ?: return; change("venue" to null, "likes/${o.me}/${v.id}" to null) }
    suspend fun extend() { try { change("extended" to true) } catch (e: Denied) { /* the friend did it already */ } }
    suspend fun useThisPhone() { val o = open ?: return; val p = o.mine ?: return; there = null; change("people/${o.me}" to person(p.mode, p.start?.let { Start(it, p.rough) }) + if (p.trip == Trip.ARRIVED) mapOf("trip" to "ARRIVED", "arrivedAt" to p.arrivedAt) else if (p.trip != null) mapOf("trip" to "STOPPED") else emptyMap()) }

    /** Only called from a tap on a visible button. The position goes nowhere before this. */
    suspend fun share() = firm {
        val o = open ?: return@firm
        there = null; _sharing.value = true
        try { change("people/${o.me}/trip" to Trip.SHARING.name); arm(); TripService.start(app) } catch (e: Exception) { _sharing.value = false; throw e }
    }

    /** Stops at once on this phone. The server removes the position now, or by itself when there is no connection. */
    fun stop(why: Trip = Trip.STOPPED) {
        val o = open ?: return
        _sharing.value = false; mine.value = Mine(null, null, false, false)
        TripService.stop(app)
        cloud.send("live/${o.m.id}/${o.me}" to null, "meetups/${o.m.id}/people/${o.me}/trip" to why.name)
    }

    fun arrived() {
        val o = open ?: return
        there = o.m.id; _state.value = o.copy(m = known(o.m, o.me))
        _sharing.value = false; mine.value = Mine(null, null, false, false)
        cloud.send("live/${o.m.id}/${o.me}" to null, "meetups/${o.m.id}/people/${o.me}/trip" to Trip.ARRIVED.name, "meetups/${o.m.id}/people/${o.me}/arrivedAt" to ServerValue.TIMESTAMP) { if (!it) there = null }
    }

    /** From the trip service. Nothing is written without a line, so after a gap only the newest position goes out. */
    fun position(spot: Spot, eta: Eta, weak: Boolean): Boolean {
        val o = open ?: return false
        if (!_sharing.value || _link.value != Link.ONLINE) return false
        cloud.send("live/${o.m.id}/${o.me}" to mapOf("lat" to spot.lat, "lon" to spot.lon, "at" to ServerValue.TIMESTAMP, "d" to me.device, "eta" to eta.seconds.coerceIn(0, 86_400), "weak" to weak))
        return true
    }

    /** The person cancels or leaves by their own choice. */
    fun leave() {
        val o = open
        if (o != null) wipe(o, if (o.host) Why.CANCELLED else Why.LEFT)
        else id?.let { me.leftovers += Me.Leftover(it, code, prefs.getBoolean("host", false)) }
        finish(State.None)
    }

    fun dismiss() { if (_state.value is State.Over) _state.value = State.None }

    // --- the end ---

    private fun over(how: How) {
        val o = open
        val name = (o?.friend ?: o?.let { x -> last?.people?.get(x.m.friendOf(x.me)) })?.name
        if (o != null) {
            if (how == How.BOTH_HERE && o.host) count.met(o.m.id)
            wipe(o, if (o.m.closed == null && how != How.GONE) Why.ENDED else null)
            val v = o.m.venue ?: last?.venue
            if (v != null && how != How.CANCELLED) me.remember(Me.Past(v, name ?: "", cloud.clock.now()))
        }
        finish(State.Over(how, name, o?.m?.venue ?: last?.venue))
    }

    /** Takes everything of mine out of the database. The host's phone also removes the shell, once the friend has seen how it ended. */
    private fun wipe(o: State.Open, why: Why?) {
        val m = o.m.id
        val whole = o.host && (why == null || o.m.guest == null)
        me.leftovers += Me.Leftover(m, code, o.host)
        val mine = arrayOf<Pair<String, Any?>>("live/$m/${o.me}" to null, "meetups/$m/people/${o.me}" to null, "meetups/$m/likes/${o.me}" to null)
        fun gone() { if (whole || !o.host) me.leftovers = me.leftovers.filter { it.id != m } }
        when {
            whole -> cloud.send("live/$m/${o.me}" to null, "codes/$code" to null, "meetups/$m" to null) { if (it) gone() }
            why == null -> cloud.send(*mine) { if (it) gone() }
            // The friend may have closed it at the same moment. Then only my own things are left to remove.
            else -> cloud.send("meetups/$m/closed" to mapOf("by" to o.me, "why" to why.name.lowercase()), *mine) { ok -> if (ok) gone() else cloud.send(*mine) { if (it) gone() } }
        }
    }

    private fun finish(s: State) {
        _sharing.value = false; TripService.stop(app); app.data.release()
        id = null; code = null; last = null; _friend.value = null; mine.value = Mine(null, null, false, false)
        prefs.edit { clear() }
        _state.value = s
        job?.cancel(); job = null
        tidy(wait = true)
    }

    /** Removes what old meetups left behind, then lets go of the connection. */
    private fun tidy(wait: Boolean = false) {
        if (!wait && me.leftovers.isEmpty()) return
        tidying?.cancel()
        tidying = scope.launch {
            if (wait) delay(20_000)
            try { withTimeout(60_000) { clean() } } catch (e: Exception) { if (e is CancellationException && e !is TimeoutCancellationException) throw e }
            if (id == null) cloud.offline()
        }
    }

    private suspend fun clean(force: Boolean = false) {
        if (me.leftovers.isEmpty()) return
        val uid = cloud.person(); cloud.connect()
        for (l in me.leftovers) {
            try {
                if (!l.host) cloud.put("live/${l.id}/$uid" to null, "meetups/${l.id}/people/$uid" to null, "meetups/${l.id}/likes/$uid" to null)
                else {
                    val m = try { Meetup.read(l.id, cloud.get("meetups/${l.id}")) } catch (e: Denied) { null }
                    // The friend's phone takes its own things out when it has seen the end. Until then the reason stays readable for it.
                    if (!force && m != null && m.people.containsKey(m.guest) && m.end > cloud.clock.now()) continue
                    cloud.put("live/${l.id}/$uid" to null, "codes/${l.code}" to null, "meetups/${l.id}" to null)
                }
            } catch (e: Denied) { /* belongs to an account that no longer exists */ }
            me.leftovers = me.leftovers.filter { it.id != l.id }
        }
    }

    /** Everything about this person: in the database, the account, and on this phone. */
    suspend fun deleteEverything(a: android.app.Activity) {
        if (open != null) leave()
        tidying?.cancel()
        cloud.connect()
        try { withTimeout(20_000) { clean(true) } } catch (e: TimeoutCancellationException) { throw Trouble(Trouble.Kind.OFFLINE) }
        cloud.uid?.let { try { cloud.put("seen/$it" to null) } catch (e: Denied) { /* the account is already gone */ } }; count.forget()
        cloud.deleteAccount(a)
        cloud.offline()
        prefs.edit { clear() }
        me.forget()
        _state.value = State.None
    }

    private fun plain(v: Any?): Any? = when (v) {
        is JSONObject -> v.keys().asSequence().associateWith { plain(v.get(it)) }
        is JSONArray -> List(v.length()) { plain(v.get(it)) }
        JSONObject.NULL -> null
        else -> v
    }

    // Last, so that everything above is ready when a meetup is found again after a restart.
    init {
        if (id != null) {
            val uid = prefs.getString("uid", null)
            val kept = runCatching { Meetup.read(id!!, plain(JSONObject(prefs.getString("kept", null)!!))) }.getOrNull()
            _state.value = if (uid != null && kept != null) State.Open(kept, uid) else State.Opening
            run()
        } else tidy()
    }
}
