package app.nearlythere.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.nearlythere.*
import app.nearlythere.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

enum class Room { HOME, CREATE, JOIN, MEETUP, SETTINGS, PRIVACY }

@Composable
fun App(nt: NearlyThere) {
    val name by nt.me.name.collectAsState(); val invited by nt.invited.collectAsState()
    val bar = remember { SnackbarHostState() }; val scope = rememberCoroutineScope(); val c = LocalContext.current
    val say: (String) -> Unit = remember { { t -> scope.launch { bar.currentSnackbarData?.dismiss(); bar.showSnackbar(t, duration = SnackbarDuration.Long) } } }
    LaunchedEffect(c) { nt.session.said.collect { s -> launch { bar.showSnackbar(Notices.text(c, s), duration = SnackbarDuration.Long) } } }
    val stage = remember { Stage() }
    CompositionLocalProvider(LocalSay provides say, LocalStage provides stage) {
        Box(Modifier.fillMaxSize()) {
            StageBox(stage, Modifier.fillMaxSize())
            AnimatedContent(name, Modifier.fillMaxSize(), { turn() }, contentKey = { it == null }, label = "start") { n -> if (n == null) Welcome(nt, invited != null) else Rooms(nt, n) }
            val guiding by nt.guide.state.collectAsState(); val open by nt.guide.open.collectAsState(); val drive = open && guiding !is Guide.State.Off
            AnimatedVisibility(drive, enter = fadeIn(tween(420)) + scaleIn(tween(620, easing = FastOutSlowInEasing), 1.12f), exit = fadeOut(tween(300))) { Drive(nt) }
            // News take the place of the title for a moment. There they cover no button and nobody on the map.
            SnackbarHost(bar, Modifier.align(Alignment.TopCenter).safeDrawingPadding().widthIn(max = 600.dp).padding(start = if (drive) 12.dp else 58.dp, top = if (drive) 196.dp else 5.dp, end = if (drive) 12.dp else 58.dp)) { n ->
                Surface(Modifier.fillMaxWidth(), shape = Bubble, color = Ink.yellow, contentColor = Ink.night, shadowElevation = 8.dp) { Text(n.visuals.message, Modifier.heightIn(min = 50.dp).wrapContentHeight().padding(18.dp, 8.dp), style = type.titleSmall) }
            }
        }
    }
}

@Composable
private fun Rooms(nt: NearlyThere, name: String) {
    var room by rememberSaveable { mutableStateOf(if (nt.session.state.value is Session.State.None) Room.HOME else Room.MEETUP) }
    var code by rememberSaveable { mutableStateOf<String?>(null) }
    val invited by nt.invited.collectAsState(); val say = LocalSay.current
    val own = stringResource(R.string.own_invite); val first = stringResource(R.string.leave_first)
    LaunchedEffect(invited) {
        val i = invited ?: return@LaunchedEffect
        nt.invited.value = null
        when (val s = nt.session.state.value) {
            is Session.State.None, is Session.State.Over -> { nt.session.dismiss(); code = i; room = Room.JOIN }
            else -> { room = Room.MEETUP; if (nt.session.code != i) say(first) else if ((s as? Session.State.Open)?.host == true) say(own) }
        }
    }
    // Someone who turns the phone while the invite is being made gets a new form, and nobody is left to tell it that the meetup is there.
    LaunchedEffect(Unit) {
        nt.session.state.collectLatest { s -> if ((s is Session.State.Opening || s is Session.State.Open) && (room == Room.CREATE || room == Room.JOIN)) { delay(600); if (room == Room.CREATE || room == Room.JOIN) room = Room.MEETUP } }
    }
    fun back() { room = if (room == Room.PRIVACY) Room.SETTINGS else Room.HOME }
    BackHandler(room != Room.HOME) { back() }
    val stage = LocalStage.current
    LaunchedEffect(room, name) { if (room != Room.MEETUP) stage.show(Shot(if (room == Room.SETTINGS || room == Room.PRIVACY) Act.QUIET else Act.ALONE, firstLetter(name))) }
    AnimatedContent(room, Modifier.fillMaxSize(), { turn() }, label = "room") { r -> when (r) {
        Room.HOME -> Home(nt, name) { if (it == Room.JOIN) code = null; room = it }
        Room.CREATE -> Create(nt, ::back) { room = Room.MEETUP }
        Room.JOIN -> key(code) { Join(nt, code, ::back) { room = Room.MEETUP } }
        Room.MEETUP -> Meeting(nt, ::back)
        Room.SETTINGS -> Settings(nt, ::back) { room = Room.PRIVACY }
        Room.PRIVACY -> Privacy(::back)
    } }
}
