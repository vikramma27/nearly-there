package app.nearlythere.ui

import androidx.activity.compose.LocalActivity
import android.app.Activity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.nearlythere.*
import app.nearlythere.R
import app.nearlythere.engine.*

fun Modifier.horizontal() = composed { horizontalScroll(rememberScrollState()) }

@Composable
fun Field(value: String, label: String, search: Boolean = false, code: Boolean = false, error: String? = null, onDone: () -> Unit = {}, onChange: (String) -> Unit) = OutlinedTextField(
    value, { if (it.length <= 500) onChange(it) }, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(16.dp), isError = error != null, supportingText = error?.let { { Text(it) } },
    leadingIcon = if (search) ({ Pic(R.drawable.i_search) }) else null, trailingIcon = if (search && value.isNotEmpty()) ({ IconButton({ onChange("") }) { Pic(R.drawable.i_close, stringResource(R.string.clear)) } }) else null,
    keyboardOptions = KeyboardOptions(capitalization = if (code) KeyboardCapitalization.Characters else KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = if (search) ImeAction.Search else ImeAction.Done), keyboardActions = KeyboardActions(onDone = { onDone() }),
)

/** The Tamil name comes first when the app speaks Tamil and the name is known. */
@Composable fun names(v: Venue): Pair<String, String?> = if (LocalContext.current.resources.configuration.locales[0].language == "ta" && v.tamil != null) v.tamil!! to v.name else v.name to v.tamil

@Composable
fun VenueLine(v: Venue, onTap: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onTap).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    val (first, second) = names(v)
    Round(pic(v.category)); Spacer(Modifier.width(12.dp))
    Column { Text(first, style = type.titleSmall); Small(listOfNotNull(second, stringResource(word(v.category)), v.address).joinToString(" · ")) }
}

@Composable
fun Home(nt: NearlyThere, name: String, go: (Room) -> Unit) = Page(top = {}) {
    val state by nt.session.state.collectAsState(); val past by nt.me.past.collectAsState(); val stars by nt.me.favourites.collectAsState()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.hello, name), Modifier.weight(1f).semantics { heading() }, style = type.headlineMedium)
        IconButton({ go(Room.SETTINGS) }, Modifier.size(48.dp)) { Pic(R.drawable.i_settings, stringResource(R.string.settings)) }
    }
    Gap(20)
    val s = state
    if (s !is Session.State.None) Surface({ go(Room.MEETUP) }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = Ink.yellow, contentColor = Ink.night) {
        Column(Modifier.padding(20.dp)) {
            Text(stringResource(R.string.open_meetup), style = type.titleLarge)
            Text((s as? Session.State.Open)?.let { o -> o.m.venue?.name ?: o.friend?.let { stringResource(R.string.with_friend, it.name) } ?: stringResource(R.string.waiting_friend) } ?: "", style = type.bodyLarge)
        }
    } else {
        Big(stringResource(R.string.start_meetup), pic = R.drawable.i_pin) { go(Room.CREATE) }
        Gap(12)
        Quiet(stringResource(R.string.have_code)) { go(Room.JOIN) }
    }
    if (past.isEmpty() && stars.isEmpty()) { Gap(28); Small(stringResource(R.string.home_empty)) }
    if (stars.isNotEmpty()) {
        Head(stringResource(R.string.favourites))
        for (p in stars) Row(verticalAlignment = Alignment.CenterVertically) { Text(p.name, Modifier.weight(1f), style = type.bodyLarge); Star(nt, p, true) }
    }
    if (past.isNotEmpty()) {
        Head(stringResource(R.string.history))
        val f = remember { java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM) }
        for (p in past.take(10)) Column(Modifier.padding(vertical = 6.dp)) { Text(p.place.name, style = type.titleSmall); Small(listOf(p.friend, f.format(java.util.Date(p.on))).filter { it.isNotEmpty() }.joinToString(" · ")) }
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
    Page(stringResource(R.string.start_meetup), back) {
        StartPoint(nt, mode, { mode = it }, start, { start = it }) { picking = true }
        Head(stringResource(R.string.what_kind))
        Chips(Category.entries, { it in wanted }, { stringResource(word(it)) }, ::pic) { wanted = if (it in wanted) wanted - it else wanted + it }
        Small(stringResource(R.string.kind_hint), Modifier.padding(top = 4.dp))
        Head(stringResource(R.string.when_meet))
        Chips(listOf(0, 30, 60, 120), { it == time }, { if (it == 0) stringResource(R.string.now) else stringResource(R.string.in_time, say(Eta(it * 60))) }) { time = it }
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
    Page(stringResource(R.string.join_title), back) {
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
    val tamil = LocalContext.current.resources.configuration.locales[0].language == "ta"
    val joined = stringResource(R.string.google_on); val deleted = stringResource(R.string.deleted)
    Page(stringResource(R.string.settings), back) {
        Head(stringResource(R.string.language))
        Chips(listOf("en", "ta"), { (it == "ta") == tamil }, { if (it == "ta") "தமிழ்" else "English" }) { if (Me.speak(a, it)) a.recreate() }
        Head(stringResource(R.string.account))
        if (google) Note(joined, pic = R.drawable.i_verified) else {
            Small(stringResource(R.string.google_why)); Gap(8)
            Quiet(stringResource(R.string.google_button), enabled = !doing.busy && state is Session.State.None) { doing { if (nt.cloud.google(a) != null) { google = true; say(joined) } } }
            if (state !is Session.State.None) Small(stringResource(R.string.google_later), Modifier.padding(top = 4.dp))
        }
        Head(stringResource(R.string.battery_title)); Battery(a)
        Head(stringResource(R.string.about_title))
        TextButton(privacy, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.privacy_title), style = type.labelLarge) }
        Small(stringResource(R.string.times_how)); Gap(8)
        Small(stringResource(R.string.map_credit)); Gap(8)
        Small(stringResource(R.string.version, BuildConfig.VERSION_NAME))
        Gap(28)
        Quiet(stringResource(R.string.delete_account), pic = R.drawable.i_warning, enabled = !doing.busy) { delete = true }
    }
    if (delete) Sure(stringResource(R.string.delete_account), stringResource(R.string.delete_text), stringResource(R.string.delete_yes), { delete = false }) { delete = false; doing { nt.session.deleteEverything(a); say(deleted) } }
}

/** Phones of these brands close apps to save battery. The way out differs, so it is told for the phone in the hand. */
@Composable
fun Battery(a: Activity) {
    val b = (android.os.Build.MANUFACTURER + " " + android.os.Build.BRAND).lowercase()
    Small(stringResource(when {
        "xiaomi" in b || "redmi" in b || "poco" in b -> R.string.battery_xiaomi
        "oppo" in b || "realme" in b || "oneplus" in b -> R.string.battery_oppo
        "vivo" in b || "iqoo" in b -> R.string.battery_vivo
        "samsung" in b -> R.string.battery_samsung
        else -> R.string.battery_other
    }))
    TextButton({ a.startActivity(settings(a)) }, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.open_settings), style = type.labelLarge) }
}

@Composable
fun Privacy(back: () -> Unit) = Page(stringResource(R.string.privacy_title), back) {
    for ((h, t) in listOf(R.string.p1h to R.string.p1, R.string.p2h to R.string.p2, R.string.p3h to R.string.p3, R.string.p4h to R.string.p4, R.string.p5h to R.string.p5)) { Head(stringResource(h)); Text(stringResource(t), style = type.bodyLarge) }
}
