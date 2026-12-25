package app.nearlythere.watch

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.ambient.AmbientLifecycleObserver
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import app.nearlythere.engine.Air2Wrist
import app.nearlythere.engine.Caller
import app.nearlythere.engine.Eta
import app.nearlythere.engine.Glance
import app.nearlythere.ui.Anek
import app.nearlythere.ui.AnekWide
import app.nearlythere.ui.Ink
import app.nearlythere.ui.SignPic
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.util.Date
import java.util.Locale

class WatchActivity : ComponentActivity() {
    /** The arm is down: the screen shows only outlines, dim and still. */
    private val asleep = MutableStateFlow(false)
    private val line get() = (application as Watch).line

    /** Opened by the phone: the screen lights up, once. */
    private fun light(i: Intent?) { if (i?.action == Intent.ACTION_VIEW) { setTurnScreenOn(true); lifecycleScope.launch { delay(3_000); setTurnScreenOn(false) } } }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); light(intent) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        light(intent)
        lifecycle.addObserver(AmbientLifecycleObserver(this, object : AmbientLifecycleObserver.AmbientLifecycleCallback {
            override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) { asleep.value = true }
            override fun onExitAmbient() { asleep.value = false }
        }))
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { line.look { asleep.value } } }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { line.seen.collect { s -> before(s?.glance?.turn) } } }
        if (Build.VERSION.SDK_INT >= 33) registerForActivityResult(ActivityResultContracts.RequestPermission()) {}.let { r -> if (savedInstanceState == null) r.launch(Manifest.permission.POST_NOTIFICATIONS) }
        setContent { val dark by asleep.collectAsState(); Face(line, dark) }
    }

    /** Near a turn the screen lights up by itself and stays on. In between it may go dim, which spares the battery. */
    private fun before(t: Glance.Turn?) {
        val near = t != null && !t.lost && t.metres < 300 && t.speed > 1
        if (near) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (near && asleep.value) @Suppress("DEPRECATION") getSystemService(PowerManager::class.java).newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "nearlythere:turn").acquire(3_000)
    }
}

// Tamil letters need more height than Latin ones.
private fun style(size: Int, line: Int, weight: Int = 600, ink: Color = Color.White) = TextStyle(ink, size.sp, FontWeight(weight), fontFamily = Anek, lineHeight = line.sp, textAlign = TextAlign.Center)
/** Broad like on a road sign, for the few things read in passing. */
private fun wide(size: Int, line: Int, ink: Color = Color.White) = style(size, line, 800, ink).copy(fontFamily = AnekWide)
private val soft = Color(0xFFCFCDEB)

@Composable
private fun Say(text: String, s: TextStyle, modifier: Modifier = Modifier, lines: Int = 2) = BasicText(text, modifier, s, maxLines = lines, overflow = TextOverflow.Ellipsis)

private enum class Kind { NOTE, RACE, WAY, HERE, BOTH }

@Composable
private fun Face(line: Line, asleep: Boolean) {
    val reach by line.reach.collectAsState(); val seen by line.seen.collectAsState(); val tag by line.tag.collectAsState(); val c = remember(tag) { line.words(tag) }
    val scope = rememberCoroutineScope(); val high = LocalConfiguration.current.screenHeightDp.dp; val scroll = rememberScrollState(); val focus = remember { FocusRequester() }
    val now by produceState(SystemClock.elapsedRealtime()) { while (true) { value = SystemClock.elapsedRealtime(); delay(if (asleep) 5_000 else 1_000) } }
    val g = seen?.glance; val age = now - (seen?.at ?: 0)
    // An old sign is worse than none: the person has long passed it.
    val turn = g?.turn?.takeIf { age < 12_000 && !it.lost }; val gone = reach == Line.Reach.NO_PHONE || reach == Line.Reach.SILENT || reach == Line.Reach.NO_APP
    val kind = when { g == null || gone && (age > 60_000 || g.phase != Glance.Phase.TRIP) -> Kind.NOTE; g.phase == Glance.Phase.TRIP -> if (turn != null) Kind.WAY else Kind.RACE; g.phase == Glance.Phase.HERE -> Kind.HERE; g.phase == Glance.Phase.BOTH -> Kind.BOTH; else -> Kind.NOTE }
    // How long each of the two had to go at most: that is where their light begins.
    val race = remember { Race() }; if (g != null) race.take(g)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize().rotaryScrollable(RotaryScrollableDefaults.behavior(scroll), focus).verticalScroll(scroll), horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedContent(kind, Modifier.fillMaxWidth().height(high), { (fadeIn(tween(500)) + scaleIn(tween(700, easing = FastOutSlowInEasing), .88f)) togetherWith fadeOut(tween(250)) }, label = "face") { k ->
                Box(Modifier.fillMaxSize(), Alignment.Center) {
                    when (k) {
                        Kind.WAY -> if (g != null) Road(c, g, turn, seen!!.at, asleep)
                        Kind.RACE -> if (g != null) Racing(c, g, race, asleep)
                        Kind.HERE -> if (g != null) { Burst(false, asleep); Column(Modifier.fillMaxWidth(.76f).padding(top = 58.dp), horizontalAlignment = Alignment.CenterHorizontally) { Say(c.getString(R.string.here), wide(21, 31, Ink.yellow)); Say(g.line, style(14, 21, 400, soft), lines = 3) } }
                        Kind.BOTH -> if (g != null) { Burst(true, asleep); Column(Modifier.fillMaxWidth(.76f).padding(top = 58.dp), horizontalAlignment = Alignment.CenterHorizontally) { Say(c.getString(R.string.both), wide(23, 34, Ink.yellow)); Say(g.place, style(14, 21, 400, soft)) } }
                        Kind.NOTE -> Note(c, reach, g.takeIf { !gone }, asleep)
                    }
                    // Without a word, someone away from known roads would wonder where the directions went.
                    val word = if (gone) R.string.no_phone else if (g?.turn?.lost == true) R.string.lost else null
                    if (word != null && (k == Kind.WAY || k == Kind.RACE || gone && k != Kind.NOTE)) Say(c.getString(word), style(12, 18, 600, Ink.night), Modifier.align(Alignment.TopCenter).padding(top = 34.dp).clip(RoundedCornerShape(9.dp)).background(Ink.yellow).padding(8.dp, 1.dp), 1)
                }
            }
            if (g != null && g.phase == Glance.Phase.TRIP && !gone) {
                fun tell(path: String) { scope.launch { line.send(path); scroll.animateScrollTo(0) } }
                if (g.sharing) Tap(c.getString(R.string.stop_sharing), Color(0xFFB92F1A), Color.White) { tell(Air2Wrist.STOP) }
                Tap(c.getString(R.string.im_here), Ink.yellow, Ink.night) { tell(Air2Wrist.HERE) }
                if (g.turn != null) {
                    Tap(c.getString(if (g.voice) R.string.voice_off else R.string.voice_on), Color(0xFF302C6B), Color.White) { tell(Air2Wrist.VOICE) }
                    Tap(c.getString(R.string.end), Color(0xFF302C6B), Color.White) { tell(Air2Wrist.END_GUIDE) }
                }
                Spacer(Modifier.height(high * .24f))
            }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(kind) { scroll.scrollTo(0) }
}

@Composable
private fun Tap(text: String, ground: Color, ink: Color, onClick: () -> Unit) = Box(Modifier.padding(vertical = 4.dp).fillMaxWidth(.8f).heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp)).background(ground).clickable(role = Role.Button, onClick = onClick).padding(14.dp, 8.dp), Alignment.Center) { Say(text, style(16, 23, 600, ink)) }

private fun distance(c: Context, m: Int) = if (m < 1000) c.getString(R.string.d_m, m) else c.getString(R.string.d_km, if (m >= 10_000) "${(m + 500) / 1000}" else String.format(Locale.US, "%.1f", m / 1000f))
private fun clock(c: Context) = android.text.format.DateFormat.getTimeFormat(c).format(Date())

/** The way ahead in three dimensions, with the sign over it. */
@Composable
private fun Road(c: Context, g: Glance, turn: Glance.Turn?, at: Long, asleep: Boolean) {
    var last by remember { mutableStateOf(turn) }; if (turn != null) last = turn
    val t = last ?: return
    Way3D(t, at, asleep)
    Column(Modifier.fillMaxSize().padding(top = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Say(clock(c), style(12, 17, 600, soft), lines = 1)
        Row(verticalAlignment = Alignment.CenterVertically) { SignPic(t.kind, t.exit, Modifier.size(42.dp), Color.White); Spacer(Modifier.width(7.dp)); Say(distance(c, Caller.round(t.metres.toFloat())), wide(26, 37, if (asleep) Color.White else Ink.yellow), lines = 1) }
        Say(t.words, style(15, 21), Modifier.fillMaxWidth(.84f))
        if (t.detail.isNotEmpty()) Say(t.detail, style(12, 18, 400, soft), Modifier.fillMaxWidth(.84f), 1)
    }
    Row(Modifier.fillMaxSize().padding(bottom = 13.dp), Arrangement.Center, Alignment.Bottom) { Chip(c, g.mine, Ink.yellow); if (g.theirs != null) { Spacer(Modifier.width(12.dp)); Chip(c, g.theirs, Ink.red, g.how == Glance.How.ARRIVED) } }
}

@Composable
private fun Chip(c: Context, e: Eta?, ink: Color, here: Boolean = false) = Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(9.dp).clip(RoundedCornerShape(5.dp)).background(ink)); Spacer(Modifier.width(5.dp)); Say(if (here) "✓" else if (e == null) "–" else "${e.minutes} ${c.getString(R.string.min)}", style(13, 19), lines = 1) }

/** Without directions: two lights that run towards each other around the edge of the watch. */
@Composable
private fun Racing(c: Context, g: Glance, race: Race, asleep: Boolean) {
    Lights(race.part(true, g.mine), race.part(false, g.theirs), g.how, asleep)
    Column(Modifier.fillMaxWidth(.66f).padding(top = 20.dp).semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Say(g.friend, style(15, 22, 600, if (asleep) Color.White else Color(0xFFFF9A87)), lines = 1)
        Row(verticalAlignment = Alignment.Bottom) { Say(g.theirs?.let { if (g.how == Glance.How.ARRIVED) "✓" else "${it.minutes}" } ?: "–", wide(44, 52), lines = 1); if (g.theirs != null && g.how != Glance.How.ARRIVED) Say(c.getString(R.string.min), style(15, 22, 600, soft), Modifier.padding(start = 4.dp, bottom = 7.dp), 1) }
        Say(g.line, style(12, 18, 400, soft))
        Spacer(Modifier.height(5.dp))
        Row(verticalAlignment = Alignment.CenterVertically) { Say(c.getString(R.string.you), style(13, 19, 600, Ink.yellow), lines = 1); Spacer(Modifier.width(7.dp)); Say(g.mine?.let { "${it.minutes} ${c.getString(R.string.min)}" } ?: "–", style(15, 21), lines = 1) }
    }
}

@Composable
private fun Note(c: Context, reach: Line.Reach, g: Glance?, asleep: Boolean) {
    val (title, text) = when {
        g == null -> when (reach) { Line.Reach.NO_PHONE -> R.string.no_phone; Line.Reach.NO_APP -> R.string.no_app; Line.Reach.SILENT -> R.string.silent; else -> R.string.looking }.let { c.getString(it) } to ""
        g.phase == Glance.Phase.WAITING -> g.line to ""
        g.phase == Glance.Phase.PLACES -> c.getString(R.string.places) to g.friend
        g.phase == Glance.Phase.SETTLED -> g.place to "${c.getString(R.string.settled)}. ${c.getString(R.string.settled_text)}"
        else -> c.getString(R.string.none) to c.getString(R.string.none_text)
    }
    Column(Modifier.fillMaxWidth(.76f).alpha(if (asleep) .7f else 1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Bubble(Modifier.size(82.dp), g?.phase == Glance.Phase.PLACES || g?.phase == Glance.Phase.SETTLED, asleep)
        Spacer(Modifier.height(6.dp)); Say(title, style(16, 23), lines = 3); if (text.isNotEmpty()) Say(text, style(13, 19, 400, soft), lines = 3)
    }
}
