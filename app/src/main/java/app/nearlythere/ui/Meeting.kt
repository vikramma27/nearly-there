package app.nearlythere.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.nearlythere.*
import app.nearlythere.R
import app.nearlythere.engine.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private fun Venue.place() = Meetup.Place(id, name, spot)

private enum class Step { NONE, OPENING, OVER, OTHER_PHONE, START, PIN, WAITING, PLACES, SETTLED, TRIP }
/** A step keeps what it was drawn from, so that it can still be seen correctly while the next one comes in. */
private data class Moment(val step: Step, val s: Session.State, val preview: Spot?)
/** The places that glow in the picture while the two choose. */
private data class Lit(val best: Spot, val near: List<Spot>)

@Composable
fun Meeting(nt: NearlyThere, back: () -> Unit) {
    val s by nt.session.state.collectAsState(); val open = s as? Session.State.Open
    var guess by rememberSaveable { mutableStateOf<List<Double>?>(null) }; var pinning by rememberSaveable { mutableStateOf(false) }
    var lit by remember { mutableStateOf<Lit?>(null) }
    LaunchedEffect(open == null) { if (open == null) { guess = null; pinning = false; lit = null } }
    val preview = guess?.let { Spot(it[0], it[1]) }
    val step = when (val x = s) {
        is Session.State.None -> Step.NONE; is Session.State.Opening -> Step.OPENING; is Session.State.Over -> Step.OVER
        is Session.State.Open -> { val mine = x.mine; when {
            mine != null && mine.device != nt.me.device -> Step.OTHER_PHONE
            x.m.venue != null && mine != null -> if (mine.trip != null) Step.TRIP else Step.SETTLED
            mine?.start == null -> Step.START
            pinning -> Step.PIN
            x.friend?.start == null && preview == null -> Step.WAITING
            else -> Step.PLACES
        } }
    }
    Direct(nt, step, s, preview, lit)
    AnimatedContent(Moment(step, s, preview), Modifier.fillMaxSize(), { turn() }, contentKey = { it.step }, label = "step") { now ->
        val x = now.s
        if (x is Session.State.Open) {
            val title = x.friend?.let { stringResource(R.string.with_friend, it.name) } ?: stringResource(R.string.open_meetup)
            when (now.step) {
                Step.OTHER_PHONE -> Page(title, back, open = 0.3f) { val doing = rememberDoing(); Note(stringResource(R.string.other_phone)); Gap(); Big(stringResource(R.string.use_this_phone), busy = doing.busy) { doing { nt.session.useThisPhone() } }; Gap(); Leave(nt, x.host) }
                Step.TRIP -> Trip(nt, x, title, back)
                Step.SETTLED -> Settled(nt, x, title, back)
                Step.START -> MyStart(nt, x, title, back)
                Step.PIN -> Picker(nt, stringResource(R.string.pin_friend), x.mine?.start, { pinning = false }) { guess = listOf(it.lat, it.lon); pinning = false }
                Step.WAITING -> Waiting(nt, x, title, back) { pinning = true }
                else -> Places(nt, x, title, now.preview, { lit = it }, back)
            }
        } else when (x) {
            is Session.State.Over -> Over(nt, x)
            is Session.State.Opening -> Page(stringResource(R.string.open_meetup), back, open = 0.4f) { LineNote(nt); Gap(24); CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally)); Gap(12); Text(stringResource(R.string.opening), Modifier.align(Alignment.CenterHorizontally), style = type.bodyLarge); Gap(24); Leave(nt, false) }
            else -> LaunchedEffect(Unit) { back() }
        }
    }
}

private data class Ways(val to: Spot, val a: List<Spot>, val b: List<Spot>)

/** Tells the picture behind the screens how this meetup stands: with the real roads between these two people, once they are known. */
@Composable
private fun Direct(nt: NearlyThere, step: Step, s: Session.State, preview: Spot?, lit: Lit?) {
    val stage = LocalStage.current; val o = s as? Session.State.Open
    val a = o?.mine?.start; val b = o?.friend?.start ?: preview
    val modeA = o?.mine?.mode ?: Mode.TWO_WHEELER; val modeB = o?.friend?.mode ?: Mode.TWO_WHEELER
    val to = when (step) { Step.SETTLED, Step.TRIP -> o?.m?.venue?.spot; Step.PLACES -> lit?.best; else -> null }
    val city by produceState<City?>(null, a, b) {
        if (a == null) { value = null; return@produceState }
        val r = nt.data.roads().await() ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val c = b ?: a; val lat = maxOf(kotlin.math.abs(a.lat - c.lat) * 0.9, 0.055); val lon = maxOf(kotlin.math.abs(a.lon - c.lon) * 0.9, 0.055)
            val m = Spot((a.lat + c.lat) / 2, (a.lon + c.lon) / 2)
            r.city(Spot(m.lat - lat, m.lon - lon), Spot(m.lat + lat, m.lon + lon))
        }
    }
    val ways by produceState<Ways?>(null, a, b, modeA, modeB, to) {
        if (a == null || b == null || to == null) return@produceState
        val r = nt.data.roads().await() ?: return@produceState
        value = withContext(Dispatchers.Default) { Ways(to, r.to(to, modeA).way(a), r.to(to, modeB).way(b)) }
    }
    val me = o?.mine?.name?.let(::firstLetter) ?: nt.me.name.collectAsState().value?.let(::firstLetter) ?: ""
    val friend = o?.friend?.name?.let(::firstLetter) ?: ""
    LaunchedEffect(step, a, b, city, ways, lit, me, friend, to) {
        when (step) {
            Step.NONE, Step.OPENING -> {}
            Step.OVER -> stage.show(stage.shot.copy(act = if ((s as? Session.State.Over)?.how == Session.How.BOTH_HERE) Act.TOGETHER else Act.QUIET, near = emptyList()))
            else -> { val w = ways?.takeIf { it.to == to }; stage.show(Shot(
                when (step) { Step.WAITING -> Act.CALLING; Step.PLACES -> Act.CHOOSING; Step.SETTLED, Step.TRIP -> Act.SETTLED; else -> Act.ALONE },
                me, friend, city, a, b, to, if (step == Step.PLACES) lit?.near.orEmpty() else emptyList(), w?.a.orEmpty(), w?.b.orEmpty())) }
        }
    }
}

@Composable
private fun Over(nt: NearlyThere, s: Session.State.Over) = Page(open = if (s.how == Session.How.BOTH_HERE) 0.66f else 0.5f, over = {
    val f = s.friend ?: stringResource(R.string.your_friend)
    Text(when (s.how) {
        Session.How.BOTH_HERE -> stringResource(R.string.over_both); Session.How.CANCELLED -> stringResource(R.string.over_cancelled, f); Session.How.LEFT -> stringResource(R.string.over_left, f)
        Session.How.EXPIRED -> stringResource(R.string.over_expired); Session.How.NEVER_CAME -> stringResource(R.string.over_never); Session.How.GONE -> stringResource(R.string.over_gone)
    }, Modifier.semantics { heading() }, style = if (s.how == Session.How.BOTH_HERE) type.displaySmall else type.headlineMedium)
}) {
    s.place?.let { p ->
        val stars by nt.me.favourites.collectAsState()
        Group { Item(p.name, R.drawable.i_pin, back = if (s.how == Session.How.BOTH_HERE) Ink.green else colours.surfaceVariant) { Star(nt, p, stars.any { it.id == p.id }) } }; Gap(14)
    }
    Small(stringResource(R.string.over_deleted)); Gap(20)
    Big(stringResource(R.string.done), pic = R.drawable.i_check) { nt.session.dismiss() }
}

/** The state of the line to the friend, only when there is something to say. */
@Composable
private fun LineNote(nt: NearlyThere) = when (nt.session.link.collectAsState().value) {
    Session.Link.NO_INTERNET -> Note(stringResource(R.string.line_none), pic = R.drawable.i_offline)
    Session.Link.BUSY -> Note(stringResource(R.string.line_busy), pic = R.drawable.i_offline)
    else -> {}
}

@Composable
private fun Leave(nt: NearlyThere, host: Boolean) {
    var ask by remember { mutableStateOf(false) }
    TextButton({ ask = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(if (host) R.string.cancel_meetup else R.string.leave_meetup), color = colours.error, style = type.labelLarge) }
    if (ask) Sure(stringResource(if (host) R.string.cancel_meetup else R.string.leave_meetup), stringResource(R.string.leave_text), stringResource(if (host) R.string.cancel_yes else R.string.leave_yes), { ask = false }) { ask = false; nt.session.leave() }
}

@Composable
private fun MyStart(nt: NearlyThere, o: Session.State.Open, title: String, back: () -> Unit) {
    val doing = rememberDoing()
    var mode by rememberSaveable { mutableStateOf(o.mine?.mode ?: nt.me.mode) }
    var start by rememberSaveable(saver = StartSaver) { mutableStateOf(null) }
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) return Picker(nt, stringResource(R.string.pick_start), start?.spot, { picking = false }) { start = Start(it, false); picking = false }
    Page(title, back, open = 0.24f) {
        LineNote(nt)
        StartPoint(nt, mode, { mode = it }, start, { start = it }) { picking = true }
        Gap(20)
        Big(stringResource(R.string.show_places), pic = R.drawable.i_road, busy = doing.busy, enabled = start != null) { start?.let { s -> doing { nt.session.start(mode, s) } } }
        Gap(); Leave(nt, o.host)
    }
}

@Composable
private fun Waiting(nt: NearlyThere, o: Session.State.Open, title: String, back: () -> Unit, pin: () -> Unit) = Page(title, back, open = 0.38f) {
    val c = LocalContext.current; val say = LocalSay.current
    LineNote(nt)
    val code = nt.session.code
    if (o.friend != null) { Text(stringResource(R.string.friend_choosing, o.friend!!.name), style = type.titleMedium) }
    else if (o.host && code != null) {
        val link = "https://nearly-there-app.web.app/m/$code"
        val message = stringResource(R.string.invite_message, link, Invite.show(code)); val copied = stringResource(R.string.copied)
        Plate(shape = Bubble, colour = Ink.yellow, inside = PaddingValues(12.dp, 14.dp, 12.dp, 18.dp)) {
            Text(stringResource(R.string.code_label), Modifier.align(Alignment.CenterHorizontally), style = type.titleSmall); Gap(8)
            Board(code)
        }
        Gap(14); Text(stringResource(R.string.send_invite), Modifier.padding(horizontal = 2.dp), style = type.bodyLarge); Gap(14)
        Big(stringResource(R.string.share_invite), pic = R.drawable.i_share) { c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message), null)) }
        Gap(8)
        Quiet(stringResource(R.string.copy_invite), pic = R.drawable.i_copy) { c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Nearly There", message)); say(copied) }
        Gap(8); Small(stringResource(R.string.one_person))
    }
    Head(stringResource(R.string.friend_slow))
    Group { Item(stringResource(R.string.pin_friend), R.drawable.i_pin, stringResource(R.string.friend_slow_text), onClick = pin) }
    Gap(); Leave(nt, o.host)
}

/** What the list needs to know. A change of any of it, and only that, makes a new list. */
private data class Wish(val a: Person, val b: Person, val wanted: Set<Category>)

@Composable
private fun Places(nt: NearlyThere, o: Session.State.Open, title: String, preview: Spot?, light: (Lit?) -> Unit, back: () -> Unit) {
    val mine = o.mine!!; val friend = o.friend; val me = o.me
    val friendName = friend?.name ?: stringResource(R.string.your_friend)
    val friendSpot = friend?.start ?: preview ?: return
    var wanted by rememberSaveable { mutableStateOf(o.m.wanted.toList()) }
    val wish = Wish(Person(mine.start!!, mine.mode, mine.rough), Person(friendSpot, friend?.mode ?: Mode.TWO_WHEELER, friend?.rough ?: true), wanted.toSet())
    val stamp by nt.data.stamp.collectAsState(); val month = remember { java.time.YearMonth.now().toString() }
    val all by produceState(emptyList<Venue>(), stamp) { value = nt.data.venues() }
    val asked = remember { arrayOfNulls<Wish>(1) }
    val found by produceState<Suggestions?>(null, wish, stamp) {
        // Newer places change the list in place. Only another question empties it.
        if (asked[0] != wish) { value = null; asked[0] = wish }
        nt.live.look(3_500)
        val t = System.nanoTime(); val v = nt.data.venues(); val r = nt.data.roads().await()
        value = withContext(Dispatchers.Default) { Rank.suggest(r, wish.a, wish.b, v, wish.wanted, month) }
        Log.i("NearlyThere", "suggestions in ${(System.nanoTime() - t) / 1_000_000} ms")
    }
    // Also when the network comes back later, or someone thinks about it for a long time.
    LaunchedEffect(Unit) { while (true) { delay(20_000); nt.live.look() } }
    LaunchedEffect(found) { light(found?.list?.firstOrNull()?.let { f -> Lit(f.venue.spot, found!!.list.map { it.venue.spot }) }) }
    var searching by rememberSaveable { mutableStateOf(false) }
    val doing = rememberDoing(); val mineLiked = o.m.liked(me); val theirs = o.m.likes[o.m.friendOf(me)].orEmpty()
    fun like(p: Meetup.Place, on: Boolean) = doing { nt.session.like(p, on) }

    // Times for liked places that are not in the list: found by search, or only known to the friend's phone.
    val extra = (o.m.likes[me].orEmpty() + theirs).distinctBy { it.id }
    val timed by produceState(emptyMap<String, Suggestion>(), extra, wish, all) {
        val r = nt.data.roads().await()
        value = withContext(Dispatchers.Default) {
            val ra = r?.from(wish.a.start, wish.a.mode); val rb = r?.from(wish.b.start, wish.b.mode)
            extra.associate { p ->
                val v = all.firstOrNull { it.id == p.id } ?: Venue(p.id, Category.RESTAURANT, p.name, p.spot)
                fun t(x: Roads.Reach?, w: Person) = (x?.eta(p.spot) ?: Roads.guess(w.start, p.spot, w.mode)).let { if (w.rough) it.copy(rough = true) else it }
                p.id to Suggestion(v, t(ra, wish.a), t(rb, wish.b))
            }
        }
    }

    if (searching) return SearchPlaces(nt, all, wish.a.start, { searching = false }) { like(it.place(), true); searching = false }
    Page(title, back, open = 0.36f, top = { IconButton({ searching = true }, Modifier.size(48.dp)) { Pic(R.drawable.i_search, stringResource(R.string.search_place)) } }) {
        LineNote(nt)
        if (friend?.start == null) Note(stringResource(R.string.preview_note))
        val s = found
        if (s?.far == true) Note(stringResource(if (s.walkChanged) R.string.far_walk else R.string.far))
        if (s?.near == true) Note(stringResource(R.string.near), pic = R.drawable.i_here)

        @Composable fun card(x: Suggestion) = Card(nt, o, x, friendName, x.venue.id in mineLiked, theirs.any { it.id == x.venue.id }, x.venue.id == s?.list?.firstOrNull()?.venue?.id, ::like)
        when (val c = o.m.choice(me)) {
            is Choice.Different -> {
                Note(stringResource(R.string.differ, friendName), pic = R.drawable.i_like, strong = true)
                for (p in theirs) timed[p.id]?.let { card(it) }
                Head(stringResource(R.string.you_like)); for (id in c.mine) timed[id]?.let { card(it) }
            }
            is Choice.Several -> {
                Note(stringResource(R.string.several), pic = R.drawable.i_like, strong = true)
                for (id in c.ids) timed[id]?.let { x -> Big(x.venue.name, Modifier.padding(vertical = 4.dp), pic = R.drawable.i_check, busy = doing.busy) { doing { nt.session.choose(o.m.likes[me].orEmpty().first { it.id == id }) } } }
            }
            else -> {
                if (theirs.isNotEmpty()) { Head(stringResource(R.string.friend_likes, friendName)); for (p in theirs) timed[p.id]?.let { card(it) } }
                val notShown = mineLiked.filter { id -> s?.list?.none { it.venue.id == id } == true }
                for (id in notShown) timed[id]?.let { card(it) }
            }
        }

        Head(stringResource(R.string.fair_places), first = friend?.start != null && s?.far != true && s?.near != true && theirs.isEmpty() && mineLiked.isEmpty())
        Chips(Category.entries, { it in wanted }, { stringResource(word(it)) }, ::pic, row = true) { wanted = if (it in wanted) wanted - it else wanted + it }
        Gap(6)
        when {
            s == null -> { Gap(24); CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally)); Gap(12); Text(stringResource(R.string.measuring), Modifier.align(Alignment.CenterHorizontally), style = type.bodyLarge) }
            s.list.isEmpty() -> { Note(stringResource(R.string.none_found)); if (wanted.isNotEmpty()) Quiet(stringResource(R.string.all_kinds)) { wanted = emptyList() }; Gap(8); Quiet(stringResource(R.string.search_place), pic = R.drawable.i_search) { searching = true } }
            else -> {
                // How new the places are stands above them, not at the end of the list where nobody looks.
                Fresh(nt); Gap(4)
                if (s.widened) Note(stringResource(R.string.widened))
                val shown = theirs.map { it.id } + if (o.m.choice(me) is Choice.Different) mineLiked else emptySet()
                s.list.filter { it.venue.id !in shown }.forEachIndexed { i, x -> key(x.venue.id) { Rise(i) { card(x) } } }
                Gap(); Small(stringResource(R.string.times_how))
            }
        }
        Gap(); Leave(nt, o.host)
    }
}

@Composable
private fun SearchPlaces(nt: NearlyThere, all: List<Venue>, near: Spot, back: () -> Unit, pick: (Venue) -> Unit) {
    androidx.activity.compose.BackHandler(onBack = back)
    var query by rememberSaveable { mutableStateOf("") }
    val found by produceState<List<Venue>?>(null, query, all) { delay(200); value = if (query.isBlank()) null else withContext(Dispatchers.Default) { Search.find(query, all, near) } }
    val stars by nt.me.favourites.collectAsState()
    Page(stringResource(R.string.search_place), back) {
        Field(query, stringResource(R.string.search_hint), search = true) { query = it }
        val f = found
        val list = f ?: stars.mapNotNull { p -> all.firstOrNull { it.id == p.id } }
        Gap(12)
        if (f?.isEmpty() == true) Note(stringResource(R.string.search_none)) else if (list.isNotEmpty()) Group { list.forEachIndexed { i, v -> if (i > 0) Rule(); VenueLine(v) { pick(v) } } }
    }
}

@Composable
private fun Card(nt: NearlyThere, o: Session.State.Open, s: Suggestion, friend: String, liked: Boolean, theirs: Boolean, first: Boolean, like: (Meetup.Place, Boolean) -> Unit) {
    val v = s.venue; val (name, second) = names(v); val view = LocalView.current
    val heart by animateFloatAsState(if (liked) 1.12f else 1f, spring(0.3f, 420f), label = "heart")
    Plate(Modifier.padding(vertical = 7.dp), Bubble, inside = PaddingValues(16.dp, 14.dp, 16.dp, 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The first one is the place that glows largest on the picture above, so it wears the same green.
                if (first) Disc(pic(v.category), 46.dp, Ink.green, androidx.compose.ui.graphics.Color.White) else Disc(pic(v.category), 46.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) { Text(name, style = type.titleMedium); Small(listOfNotNull(second, stringResource(word(v.category))).joinToString(" · ")) }
                FilledTonalIconToggleButton(liked, { if (it) knock(view); like(v.place(), it) }, Modifier.graphicsLayer { scaleX = heart; scaleY = heart }.size(52.dp), colors = IconButtonDefaults.filledTonalIconToggleButtonColors(checkedContainerColor = Ink.red, checkedContentColor = androidx.compose.ui.graphics.Color.White)) {
                    Pic(if (liked) R.drawable.i_liked else R.drawable.i_like, stringResource(if (liked) R.string.unlike else R.string.like, name))
                }
            }
            if (theirs) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) { Face(firstLetter(friend), false, 26.dp); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.friend_likes_this, friend), color = colours.secondary, style = type.titleSmall) }
            Gap(12)
            Road(s.a, s.b, friend, o.mine?.mode ?: Mode.TWO_WHEELER, o.friend?.mode ?: Mode.TWO_WHEELER, firstLetter(o.mine?.name ?: "?"))
            Gap(10)
            Facts(nt, o, v, s.longest)
    }
}

/** Price, hours and trust. What nobody has checked says so. */
@Composable
private fun Facts(nt: NearlyThere, o: Session.State.Open, v: Venue, longest: Int) {
    val at = o.m.meetAt ?: (nt.cloud.clock.now() + longest * 1000L)
    val hours = when (Hours.at(v.hours, at)) { Hours.State.OPEN -> R.string.hours_open; Hours.State.CLOSED -> R.string.hours_closed; Hours.State.UNKNOWN -> R.string.hours_unknown }
    val closed = hours == R.string.hours_closed; val open = hours == R.string.hours_open
    // What is known stands out. What nobody has checked is said once, in one breath.
    if (closed || open) Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        val ink = if (closed) colours.error else colours.secondary
        Pic(if (closed) R.drawable.i_warning else R.drawable.i_clock, null, Modifier.size(19.dp), ink); Spacer(Modifier.width(7.dp)); Text(stringResource(hours), style = type.titleSmall, color = ink)
    }
    val old = !v.likely(remember { java.time.YearMonth.now().toString() })
    if (old) Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) { Pic(R.drawable.i_warning, null, Modifier.size(19.dp), colours.error); Spacer(Modifier.width(7.dp)); Text(stringResource(R.string.trust_old), style = type.titleSmall, color = colours.error) }
    Text(listOfNotNull(if (closed || open) null else stringResource(hours), v.price?.let { "₹".repeat(it) } ?: stringResource(R.string.price_unknown), when (v.trust) { Trust.VERIFIED -> stringResource(R.string.trust_visited, v.checked ?: ""); Trust.CHECKED_ONLINE -> stringResource(R.string.trust_online, v.checked ?: ""); Trust.UNVERIFIED -> if (v.second) stringResource(R.string.trust_two) else v.seen?.let { stringResource(R.string.trust_seen, month(it)) } ?: stringResource(R.string.trust_none) }).joinToString(" · "), style = type.bodySmall, color = colours.onSurfaceVariant)
    // Whether it is open today, holiday or not, only a service with people behind it knows. One tap asks the person's own maps app.
    val c = LocalContext.current
    Row(Modifier.clip(CircleShape).clickable(role = Role.Button) { lookUp(c, v.name, v.spot) }.heightIn(min = 48.dp).padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically) { Pic(R.drawable.i_search, null, Modifier.size(19.dp), colours.primary.takeIf { colours.dark } ?: colours.onSurface); Spacer(Modifier.width(7.dp)); Text(stringResource(R.string.look_up), style = type.labelLarge) }
}

/** How new the places are. Someone without a network has to know when they are old. */
@Composable
private fun Fresh(nt: NearlyThere) {
    val s by nt.live.stand.collectAsState()
    if (!s.reached && System.currentTimeMillis() - s.places > 3 * 86_400_000L) Note(stringResource(R.string.data_old, day(s.places)))
    else Row(verticalAlignment = Alignment.CenterVertically) { if (s.busy) { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)) }; Small(if (s.busy) stringResource(R.string.data_busy) else stringResource(R.string.data_places, day(s.places))) }
}

/** Shows the place in the person's own maps app, which knows today's opening hours, pictures and telephone number. */
private fun lookUp(c: android.content.Context, name: String, s: Spot) {
    for (u in listOf("geo:${s.text()}?z=17&q=${Uri.encode(name)}", "https://www.google.com/maps/search/?api=1&query=${Uri.encode(name + " " + s.text())}")) try { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))); return } catch (e: ActivityNotFoundException) { }
}

/** Both times to the settled place, from where each person starts. */
@Composable
private fun startTimes(nt: NearlyThere, o: Session.State.Open): Pair<Eta?, Eta?> {
    val v = o.m.venue!!.spot; val a = o.mine; val b = o.friend
    return produceState<Pair<Eta?, Eta?>>(null to null, v, a?.start, a?.mode, b?.start, b?.mode) {
        val r = nt.data.roads().await()
        value = withContext(Dispatchers.Default) {
            fun t(w: Who?): Eta? = w?.start?.let { s -> (r?.to(v, w.mode)?.eta(s) ?: Roads.guess(s, v, w.mode)).let { if (w.rough) it.copy(rough = true) else it } }
            t(a) to t(b)
        }
    }.value
}

@Composable
private fun Settled(nt: NearlyThere, o: Session.State.Open, title: String, back: () -> Unit) {
    val a = LocalActivity.current!!; val doing = rememberDoing(); val say = LocalSay.current
    val p = o.m.venue!!; val f = o.friend; val name = f?.name ?: stringResource(R.string.your_friend)
    val stamp by nt.data.stamp.collectAsState(); val stand by nt.live.stand.collectAsState(); var missing by remember { mutableStateOf(false) }
    val venue by produceState<Venue?>(null, stamp) {
        value = nt.data.venues().firstOrNull { it.id == p.id }
        nt.live.look(); missing = nt.data.venues().none { it.id == p.id }
    }
    LaunchedEffect(p.id, o.mine?.start) { o.mine?.start?.let { nt.guide.ready(it, p.spot, o.mine!!.mode) } }
    val (ta, tb) = startTimes(nt, o)
    var denied by remember { mutableStateOf(false) }; var forever by remember { mutableStateOf(false) }
    val lost = stringResource(R.string.notifications_off)
    fun begin() = doing { nt.session.share(); if (!nt.notices.allowed) say(lost) }
    val askNotes = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { begin() }
    fun notes() { if (Build.VERSION.SDK_INT >= 33 && !nt.notices.allowed) askNotes.launch(Manifest.permission.POST_NOTIFICATIONS) else begin() }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (nt.where.allowed == Where.Allowed.NO) { denied = true; forever = LOCATION.none { x -> androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(a, x) } } else { denied = false; notes() }
    }
    Page(title, back, open = 0.54f, over = {
        Text(stringResource(R.string.settled), style = type.titleMedium, color = Ink.yellow); Text(venue?.let { names(it).first } ?: p.name, Modifier.semantics { heading() }, style = type.displaySmall); venue?.address?.let { Text(it, style = type.bodyMedium) }
    }) {
        LineNote(nt)
        Road(ta, tb, name, o.mine?.mode ?: Mode.TWO_WHEELER, f?.mode ?: Mode.TWO_WHEELER, firstLetter(o.mine?.name ?: "?"), big = true)
        if (missing && stand.reached) { Gap(8); Note(stringResource(R.string.data_gone), action = stringResource(R.string.look_up)) { lookUp(a, p.name, p.spot) } }
        venue?.let { Gap(10); Facts(nt, o, it, maxOf(ta?.seconds ?: 0, tb?.seconds ?: 0)) }
        if (f?.trip != null) FriendLine(nt, o)
        Head(stringResource(R.string.ready))
        Text(stringResource(R.string.consent, name), Modifier.padding(horizontal = 2.dp), style = type.bodyLarge); Gap(14)
        if (denied) { Note(stringResource(R.string.trip_denied), action = if (forever) stringResource(R.string.open_settings) else null) { a.startActivity(settings(a)) }; Quiet(stringResource(R.string.go_without)) { nt.session.stop(app.nearlythere.engine.Trip.NO_PERMISSION) }; Gap(8) }
        Big(stringResource(R.string.share_start), pic = R.drawable.i_go, busy = doing.busy) { if (nt.where.allowed == Where.Allowed.NO) ask.launch(LOCATION) else notes() }
        Gap(10); Navigate(nt, o); Gap()
        MapBox(Modifier.fillMaxWidth().height(200.dp).clip(Bubble), stringResource(R.string.map_place, p.name), listOf(Pin(p.spot, Pin.Kind.PLACE)), p.spot, 15.0)
        if (o.m.canReopen) { Gap(12); Quiet(stringResource(R.string.other_place), pic = R.drawable.i_like, enabled = !doing.busy) { doing { nt.session.reopen() } } }
        Gap(); Leave(nt, o.host)
    }
}

/** Hands the way over to a maps app, always with the one spot that both phones hold. */
@Composable
private fun Navigate(nt: NearlyThere, o: Session.State.Open, first: Boolean = false, here: (() -> Unit)? = null) {
    val c = LocalContext.current; val a = LocalActivity.current!!; val p = o.m.venue!!; val say = LocalSay.current; val copied = stringResource(R.string.copied); val mode = o.mine?.mode ?: Mode.TWO_WHEELER
    var none by remember { mutableStateOf(false) }; var warn by remember { mutableStateOf(false) }; var inexact by remember { mutableStateOf(false) }
    val address by produceState<String?>(null) { value = nt.data.venues().firstOrNull { it.id == p.id }?.address }
    val guiding by nt.guide.state.collectAsState()
    fun start() { inexact = false; if (nt.guide.agreed) nt.guide.start(p, mode) else warn = true }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (nt.where.allowed == Where.Allowed.EXACT) start() else inexact = true }
    // For buses and trains the app has no timetable, so that way stays with the maps app.
    val own = if (mode == Mode.TRANSIT) null else {
        val go = { if (guiding !is Guide.State.Off) nt.guide.open.value = true else if (nt.where.allowed == Where.Allowed.EXACT) start() else ask.launch(LOCATION) }
        val text = stringResource(if (guiding is Guide.State.Off) R.string.g_start else R.string.g_back)
        Tile(text, R.drawable.i_go) { go() }
    }
    if (first && own != null) { Big(own.text, pic = R.drawable.i_go, onClick = own.onClick); Gap(10) }
    if (inexact) Note(stringResource(R.string.g_exact), action = stringResource(R.string.open_settings)) { a.startActivity(settings(a)) }
    Tiles(*listOfNotNull(own.takeIf { !first }, Tile(stringResource(R.string.navigate), R.drawable.i_whole) { none = !openMaps(c, p, mode) }, here?.let { Tile(stringResource(R.string.im_here), R.drawable.i_check, onClick = it) }).toTypedArray())
    if (none) { Note(listOfNotNull(stringResource(R.string.no_maps), p.name, address, p.spot.text()).joinToString("\n"), action = stringResource(R.string.copy)) { c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(p.name, listOfNotNull(p.name, address, p.spot.text()).joinToString("\n"))); say(copied) } }
    if (warn) AlertDialog({ warn = false }, shape = Bubble, confirmButton = { TextButton({ warn = false; nt.guide.agreed = true; nt.guide.start(p, mode) }) { Text(stringResource(R.string.g_trial_yes), style = type.labelLarge) } },
        title = { Text(stringResource(R.string.g_trial_title), style = type.titleLarge) }, text = { Text(stringResource(R.string.g_trial), style = type.bodyLarge) })
}

/** Hands the way over to the person's own maps app. False when there is none. */
fun openMaps(c: android.content.Context, p: Meetup.Place, mode: Mode): Boolean {
    fun open(u: String) = try { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))); true } catch (e: ActivityNotFoundException) { false }
    val m = when (mode) { Mode.CAR -> "d"; Mode.WALK -> "w"; Mode.TRANSIT -> null; else -> "l" }
    return m != null && open("google.navigation:q=${p.spot.text()}&mode=$m") || open("geo:${p.spot.text()}?q=${p.spot.text()}(${Uri.encode(p.name)})")
}

/** How the friend is doing, in one sentence. */
@Composable
private fun FriendLine(nt: NearlyThere, o: Session.State.Open) {
    val f = o.friend ?: return Small(stringResource(R.string.waiting_friend))
    val live by nt.session.friend.collectAsState(); val now by nt.session.now.collectAsState()
    val (text, icon) = friendWords(LocalContext.current, f, live, now, nt.session.presence(o, now))
    val on = f.trip == app.nearlythere.engine.Trip.SHARING && nt.session.presence(o, now) == Presence.LIVE
    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) { if (on) Alive() else Pic(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(10.dp)); Text(text, style = type.bodyLarge) }
}

/** A small green light that breathes for as long as something is live. */
@Composable
private fun Alive() {
    val moving = rememberMoving(); val t = remember { Animatable(0f) }
    LaunchedEffect(moving) { if (moving) while (true) { t.snapTo(0f); t.animateTo(1f, tween(1_600)); delay(500) } }
    Canvas(Modifier.size(20.dp)) { val r = 5.dp.toPx(); drawCircle(Ink.green.copy(alpha = .45f * (1 - t.value)), r + 6.dp.toPx() * t.value); drawCircle(Ink.green, r) }
}

@Composable
private fun Trip(nt: NearlyThere, o: Session.State.Open, title: String, back: () -> Unit) {
    val a = LocalActivity.current!!; val doing = rememberDoing()
    val place = o.m.venue!!; val f = o.friend; val name = f?.name ?: stringResource(R.string.your_friend)
    val sharing by nt.session.sharing.collectAsState(); val me by nt.session.mine.collectAsState(); val live by nt.session.friend.collectAsState(); val now by nt.session.now.collectAsState()
    val here = o.mine?.trip == app.nearlythere.engine.Trip.ARRIVED
    val presence = nt.session.presence(o, now)
    val times = startTimes(nt, o)
    val whole = maxOf(times.first?.seconds ?: 0, me.eta?.seconds ?: 0) to maxOf(times.second?.seconds ?: 0, live?.eta ?: 0)
    val myEta = if (here) Eta.HERE else me.eta
    val friendEta = if (f?.trip == app.nearlythere.engine.Trip.ARRIVED) Eta.HERE else live?.eta?.let { Eta(it, f?.rough == true || live?.weak == true) }
    val pins = buildList {
        add(Pin(place.spot, Pin.Kind.PLACE))
        live?.spot?.let { add(Pin(it, Pin.Kind.FRIEND, firstLetter(name), presence != Presence.LIVE)) }
        me.spot?.let { add(Pin(it, Pin.Kind.ME, firstLetter(o.mine?.name ?: "?"), me.weak)) }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (nt.where.allowed != Where.Allowed.NO) doing { nt.session.share() } }
    // The ways still to go, along the real roads.
    val modeA = o.mine?.mode ?: Mode.TWO_WHEELER; val modeB = f?.mode ?: Mode.TWO_WHEELER
    val reach by produceState<Pair<Roads.Reach, Roads.Reach>?>(null, place.spot, modeA, modeB) { val r = nt.data.roads().await() ?: return@produceState; value = withContext(Dispatchers.Default) { val x = r.to(place.spot, modeA); x to if (modeA == modeB) x else r.to(place.spot, modeB) } }
    val mySpot = me.spot; val theirSpot = live?.spot
    val myWay by produceState(emptyList<Spot>(), reach, mySpot) { value = withContext(Dispatchers.Default) { mySpot?.let { reach?.first?.way(it) }.orEmpty() } }
    val theirWay by produceState(emptyList<Spot>(), reach, theirSpot) { value = withContext(Dispatchers.Default) { theirSpot?.let { reach?.second?.way(it) }.orEmpty() } }
    Cover()
    Page(title, back, head = { MapBox(Modifier.fillMaxSize(), stringResource(R.string.map_trip, place.name), pins, place.spot, 13.0, mine = myWay, theirs = theirWay, foot = 30.dp, brow = with(androidx.compose.ui.platform.LocalDensity.current) { LocalStage.current.bar.toDp() }) }) {
        LineNote(nt)
        if (nt.session.ending(o, now) == Ending.WARN) Note(stringResource(if (o.m.extended) R.string.ends_soon_last else R.string.ends_soon), strong = true, action = if (o.m.extended) null else stringResource(R.string.extend)) { doing { nt.session.extend() } }
        Row(verticalAlignment = Alignment.CenterVertically) { Disc(R.drawable.i_pin, 34.dp, Ink.green, androidx.compose.ui.graphics.Color.White); Spacer(Modifier.width(10.dp)); Text(place.name, style = type.titleLarge) }; Gap(14)
        Road(myEta, friendEta, name, o.mine?.mode ?: Mode.TWO_WHEELER, f?.mode ?: Mode.TWO_WHEELER, firstLetter(o.mine?.name ?: "?"), whole, big = true)
        FriendLine(nt, o)
        if (sharing) {
            if (me.mock) Note(stringResource(R.string.mock))
            if (!nt.where.isOn) Note(stringResource(R.string.gps_off)) else if (me.weak) Note(stringResource(R.string.gps_weak))
            if (!nt.notices.allowed) Note(stringResource(R.string.notifications_off))
            Gap(14)
            Big(stringResource(R.string.stop_sharing), pic = R.drawable.i_stop, danger = true) { nt.session.stop() }
            Small(stringResource(R.string.sharing_now, name), Modifier.padding(start = 2.dp, top = 8.dp))
            Gap(14); Navigate(nt, o, first = true) { nt.session.arrived() }
        } else if (here) { Gap(6); Note(stringResource(R.string.you_are_here, name), pic = R.drawable.i_check, good = true) }
        else {
            Note(stringResource(if (o.mine?.trip == app.nearlythere.engine.Trip.NO_PERMISSION) R.string.no_permission_now else R.string.paused, name), pic = R.drawable.i_stop)
            Gap(8)
            Big(stringResource(R.string.share_again), pic = R.drawable.i_go, busy = doing.busy) { if (nt.where.allowed == Where.Allowed.NO) ask.launch(LOCATION) else doing { nt.session.share() } }
            Gap(10); Navigate(nt, o) { nt.session.arrived() }
            TextButton({ a.startActivity(settings(a)) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.open_settings), style = type.labelLarge) }
        }
        Gap(); Leave(nt, o.host)
    }
}
