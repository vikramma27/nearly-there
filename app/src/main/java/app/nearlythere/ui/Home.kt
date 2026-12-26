package app.nearlythere.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.nearlythere.*
import app.nearlythere.R
import app.nearlythere.engine.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

fun Modifier.horizontal() = composed { horizontalScroll(rememberScrollState()) }

@Composable
fun Field(value: String, label: String, search: Boolean = false, code: Boolean = false, error: String? = null, onDone: () -> Unit = {}, onChange: (String) -> Unit) = OutlinedTextField(
    value, { if (it.length <= 500) onChange(it) }, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(20.dp), colors = fieldColours(), textStyle = if (code) type.headlineSmall else type.bodyLarge, isError = error != null, supportingText = error?.let { { Text(it) } },
    leadingIcon = if (search) ({ Pic(R.drawable.i_search) }) else null, trailingIcon = if (search && value.isNotEmpty()) ({ IconButton({ onChange("") }) { Pic(R.drawable.i_close, stringResource(R.string.clear)) } }) else null,
    keyboardOptions = KeyboardOptions(capitalization = if (code) KeyboardCapitalization.Characters else KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = if (search) ImeAction.Search else ImeAction.Done), keyboardActions = KeyboardActions(onDone = { onDone() }),
)

/** A field is a card to write on. */
@Composable
fun fieldColours() = OutlinedTextFieldDefaults.colors(focusedContainerColor = colours.card, unfocusedContainerColor = colours.card, errorContainerColor = colours.card, unfocusedBorderColor = colours.outlineVariant, focusedBorderColor = if (colours.dark) Ink.yellow else Ink.night, cursorColor = if (colours.dark) Ink.yellow else Ink.night)

/** The Tamil name comes first when the app speaks Tamil and the name is known. */
@Composable fun names(v: Venue): Pair<String, String?> = if (LocalConfiguration.current.locales[0].language == "ta" && v.tamil != null) v.tamil!! to v.name else v.name to v.tamil

@Composable
fun VenueLine(v: Venue, onTap: () -> Unit) { val (first, second) = names(v); Item(first, pic(v.category), listOfNotNull(second, stringResource(word(v.category)), v.address).joinToString(" · "), onClick = onTap) }

@Composable
fun Home(nt: NearlyThere, name: String, go: (Room) -> Unit) = Page(open = 0.5f, top = {
    IconButton({ go(Room.SETTINGS) }, Modifier.size(48.dp)) { Pic(R.drawable.i_settings, stringResource(R.string.settings)) }
}, over = { Text(stringResource(R.string.hello, name), Modifier.semantics { heading() }, style = type.displaySmall) }) {
    val state by nt.session.state.collectAsState(); val past by nt.me.past.collectAsState(); val stars by nt.me.favourites.collectAsState()
    val s = state
    if (s !is Session.State.None) Plate(shape = Bubble, colour = Ink.yellow, inside = PaddingValues(20.dp, 16.dp, 14.dp, 16.dp), onClick = { go(Room.MEETUP) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.open_meetup), style = type.headlineSmall)
                Text((s as? Session.State.Open)?.let { o -> o.m.venue?.name ?: o.friend?.let { stringResource(R.string.with_friend, it.name) } ?: stringResource(R.string.waiting_friend) } ?: "", style = type.bodyLarge)
            }
            Spacer(Modifier.width(12.dp)); Disc(R.drawable.i_next, 58.dp, Ink.night, Ink.yellow)
        }
    } else {
        Rise(1) { Big(stringResource(R.string.start_meetup), pic = R.drawable.i_pin, tall = true) { go(Room.CREATE) } }
        Gap(12)
        Rise(2) { Quiet(stringResource(R.string.have_code), pic = R.drawable.i_invite) { go(Room.JOIN) } }
    }
    if (past.isEmpty() && stars.isEmpty()) { Gap(22); Rise(3) { Plate { Story(firstLetter(name)); Gap(12); Small(stringResource(R.string.home_empty)) } } }
    if (stars.isNotEmpty()) {
        Head(stringResource(R.string.favourites))
        Group { stars.forEachIndexed { i, p -> if (i > 0) Rule(); Item(p.name, R.drawable.i_pin) { Star(nt, p, true) } } }
    }
    if (past.isNotEmpty()) {
        Head(stringResource(R.string.history))
        val f = remember { java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM) }
        Group { past.take(10).forEachIndexed { i, p -> if (i > 0) Rule(); Item(p.place.name, R.drawable.i_history, listOf(p.friend, f.format(java.util.Date(p.on))).filter { it.isNotEmpty() }.joinToString(" · ")) } }
        TextButton({ nt.me.forgetPast() }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.clear_history), style = type.labelLarge) }
    }
}

@Composable
fun Star(nt: NearlyThere, p: Meetup.Place, on: Boolean) = IconToggleButton(on, { nt.me.favourite(p, it) }, Modifier.size(48.dp)) { Pic(if (on) R.drawable.i_starred else R.drawable.i_star, stringResource(if (on) R.string.unstar else R.string.star, p.name)) }

@Composable
fun Create(nt: NearlyThere, back: () -> Unit, done: () -> Unit) {
    val doing = rememberDoing()
    var mode by rememberSaveable { mutableStateOf(nt.me.mode) }
    var start by rememberSaveable(saver = StartSaver) { mutableStateOf(null) }
    var wanted by rememberSaveable { mutableStateOf(listOf<Category>()) }
    var time by rememberSaveable { mutableStateOf(0) }
    var picking by rememberSaveable { mutableStateOf(false) }; var tried by rememberSaveable { mutableStateOf(false) }
    if (picking) return Picker(nt, stringResource(R.string.pick_start), start?.spot, { picking = false }) { start = Start(it, false); picking = false }
    Page(stringResource(R.string.start_meetup), back, open = 0.2f) {
        StartPoint(nt, mode, { mode = it }, start, { start = it }) { picking = true }
        Head(stringResource(R.string.what_kind))
        Chips(Category.entries, { it in wanted }, { stringResource(word(it)) }, ::pic) { wanted = if (it in wanted) wanted - it else wanted + it }
        Small(stringResource(R.string.kind_hint), Modifier.padding(start = 2.dp, top = 6.dp))
        Head(stringResource(R.string.when_meet))
        Tiles(*listOf(0, 30, 60, 120).map { t -> Tile(if (t == 0) stringResource(R.string.now) else stringResource(R.string.in_time, say(Eta(t * 60))), null, t == time) { time = t } }.toTypedArray())
        Gap(24)
        if (tried && start == null) Note(stringResource(R.string.start_needed))
        Big(stringResource(if (doing.busy) R.string.making else R.string.make_invite), busy = doing.busy) {
            tried = true
            start?.let { s -> doing { nt.me.mode = mode; nt.session.create(mode, s, wanted.toSet(), time.takeIf { it > 0 }); done() } }
        }
        Gap(8); Small(stringResource(R.string.three_hours))
    }
}

@Composable
fun Join(nt: NearlyThere, first: String?, back: () -> Unit, done: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(first?.let(Invite::show) ?: "") }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope(); val say = LocalSay.current; val own = stringResource(R.string.own_invite)
    val doing = remember { Doing(scope) { error = troubleText(it) } }
    fun go() { val c = Invite.find(text); if (c == null) error = R.string.code_wrong else { error = null; doing { if (nt.session.join(c)) say(own); done() } } }
    LaunchedEffect(first) { if (first != null) go() }
    Page(stringResource(R.string.join_title), back, open = 0.32f) {
        Text(stringResource(R.string.join_text), style = type.bodyLarge); Gap()
        Field(text, stringResource(R.string.code_label), code = true, error = error?.let { stringResource(it) }, onDone = ::go) { text = it; error = null }
        Gap(12)
        Big(stringResource(if (doing.busy) R.string.joining else R.string.join), busy = doing.busy, onClick = ::go)
        Gap(12); Small(stringResource(R.string.join_privacy))
    }
}

@Composable
fun Settings(nt: NearlyThere, back: () -> Unit, privacy: () -> Unit) {
    val a = LocalActivity.current!!; val doing = rememberDoing(); val say = LocalSay.current
    val state by nt.session.state.collectAsState()
    var google by remember { mutableStateOf(nt.cloud.isGoogle) }; var delete by remember { mutableStateOf(false) }
    val tamil = LocalConfiguration.current.locales[0].language == "ta"
    val joined = stringResource(R.string.google_on); val deleted = stringResource(R.string.deleted)
    val watch by nt.wrist.watch.collectAsState(); val opens by nt.wrist.opens.collectAsState(); val buzzes by nt.wrist.buzzes.collectAsState()
    LaunchedEffect(Unit) { while (true) { nt.wrist.look(); delay(5_000) } }
    Page(stringResource(R.string.settings), back) {
        Head(stringResource(R.string.language), first = true)
        Tiles(Tile("English", null, !tamil) { if (Me.speak(a, "en")) a.recreate() }, Tile("தமிழ்", null, tamil) { if (Me.speak(a, "ta")) a.recreate() })
        // Someone without a watch never reads about one.
        if (watch != Wrist.Watch.NONE) {
            Head(stringResource(R.string.w_title))
            Group {
                if (watch == Wrist.Watch.READY) {
                    Toggle(stringResource(R.string.w_opens), R.drawable.i_watch, opens, stringResource(R.string.w_opens_why)) { nt.wrist.opens(it) }; Rule()
                    Toggle(stringResource(R.string.w_buzz), R.drawable.i_buzz, buzzes) { nt.wrist.buzzes(it) }
                } else Item(stringResource(R.string.w_how), R.drawable.i_watch, stringResource(R.string.w_without), onClick = { try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://vikramma27.github.io/nearly-there-app/watch.html"))) } catch (e: ActivityNotFoundException) { } })
            }
        }
        Head(stringResource(R.string.account))
        Group {
            if (google) Item(joined, R.drawable.i_verified, ink = Ink.green) else {
                Item(stringResource(R.string.google_button), R.drawable.i_person, stringResource(R.string.google_why), onClick = if (!doing.busy && state is Session.State.None) ({ doing { if (nt.cloud.google(a) != null) { google = true; nt.session.signedIn(); say(joined) } } }) else null)
                if (state !is Session.State.None) Small(stringResource(R.string.google_later), Modifier.padding(start = 70.dp, end = 16.dp, bottom = 10.dp))
            }
        }
        Head(stringResource(R.string.data_title))
        val stand by nt.live.stand.collectAsState(); val scope = rememberCoroutineScope()
        Group {
            Item(if (stand.busy) stringResource(R.string.data_busy) else stringResource(R.string.data_places, day(stand.places)), R.drawable.i_pin, stringResource(R.string.data_roads, day(stand.roads)) + "\n" + stringResource(if (stand.reached) R.string.data_how else R.string.data_offline), onClick = { scope.launch { nt.live.look(now = true) } })
        }
        Head(stringResource(R.string.about_title))
        Group {
            Item(stringResource(R.string.privacy_title), R.drawable.i_lock, onClick = privacy); Rule()
            Battery(a); Rule()
            Item(stringResource(R.string.version, BuildConfig.VERSION_NAME), R.drawable.i_info, stringResource(R.string.times_how) + "\n" + stringResource(R.string.map_credit))
        }
        Gap(22)
        Group { Item(stringResource(R.string.delete_account), R.drawable.i_delete, ink = colours.error, onClick = if (doing.busy) null else ({ delete = true })) }
    }
    if (delete) Sure(stringResource(R.string.delete_account), stringResource(R.string.delete_text), stringResource(R.string.delete_yes), { delete = false }) { delete = false; doing { nt.session.deleteEverything(a); say(deleted) } }
}

/** Phones of these brands close apps to save battery. The way out differs, so it is told for the phone in the hand. */
@Composable
fun Battery(a: Activity) {
    val b = (android.os.Build.MANUFACTURER + " " + android.os.Build.BRAND).lowercase()
    Item(stringResource(R.string.battery_title), R.drawable.i_battery, stringResource(when {
        "xiaomi" in b || "redmi" in b || "poco" in b -> R.string.battery_xiaomi
        "oppo" in b || "realme" in b || "oneplus" in b -> R.string.battery_oppo
        "vivo" in b || "iqoo" in b -> R.string.battery_vivo
        "samsung" in b -> R.string.battery_samsung
        else -> R.string.battery_other
    }), onClick = { a.startActivity(settings(a)) })
}

@Composable
fun Privacy(back: () -> Unit) = Page(stringResource(R.string.privacy_title), back) {
    for ((h, t) in listOf(R.string.p1h to R.string.p1, R.string.p2h to R.string.p2, R.string.p3h to R.string.p3, R.string.p4h to R.string.p4, R.string.p5h to R.string.p5)) { Plate(Modifier.padding(bottom = 12.dp)) { Text(stringResource(h), Modifier.padding(bottom = 6.dp).semantics { heading() }, style = type.titleMedium); Text(stringResource(t), style = type.bodyLarge) } }
}
