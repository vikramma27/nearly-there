package app.nearlythere.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.nearlythere.*
import app.nearlythere.R
import app.nearlythere.engine.Category
import app.nearlythere.engine.Eta
import app.nearlythere.engine.Mode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

val colours @Composable get() = MaterialTheme.colorScheme
val type @Composable get() = MaterialTheme.typography
/** Shows one short line on the picture, away from all buttons; TalkBack reads it out. */
val LocalSay = staticCompositionLocalOf<(String) -> Unit> { {} }

@Composable
fun Pic(@DrawableRes id: Int, text: String? = null, modifier: Modifier = Modifier.size(24.dp), tint: Color = LocalContentColor.current) = Icon(painterResource(id), text, modifier, tint)

/** The words that stand on the picture, and all buttons, carry the corner of the speech bubble. */
val Bubble = RoundedCornerShape(18.dp, 18.dp, 18.dp, 5.dp)

/** From one screen to the next the picture stays; only the sheet in front of it changes. */
fun turn(): ContentTransform = (slideInVertically(tween(460, easing = FastOutSlowInEasing)) { it / 4 } + fadeIn(tween(260, 60))) togetherWith (slideOutVertically(tween(260)) { it / 10 } + fadeOut(tween(160)))

/**
 * A screen: a sheet that slides over the picture. [open] is the part of the screen left free for the picture, [over] are words standing on it.
 * With [head], usually a real map, the upper half holds still and only the sheet below it scrolls.
 */
@Composable
fun Page(title: String? = null, back: (() -> Unit)? = null, top: @Composable RowScope.() -> Unit = {}, open: Float = 0f, over: (@Composable ColumnScope.() -> Unit)? = null, head: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val stage = LocalStage.current; val scroll = rememberScrollState(); val d = LocalDensity.current
    LaunchedEffect(scroll) { snapshotFlow { scroll.value }.collect { stage.scrolled = it.toFloat() } }
    LaunchedEffect(over == null) { if (over == null) stage.words = 0f }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val tight = d.fontScale > 1.25f || maxHeight < 620.dp
        val typing = WindowInsets.ime.getBottom(d) > 0
        val window by animateDpAsState(if (typing) minOf(maxHeight * open, 72.dp) else maxHeight * open * (if (tight) 0.68f else 1f), tween(420, easing = FastOutSlowInEasing), label = "window")
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)).imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                Row(Modifier.widthIn(max = 600.dp).fillMaxWidth().heightIn(min = 60.dp).onGloballyPositioned { stage.bar = it.boundsInRoot().bottom }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (back != null) IconButton(back, Modifier.size(48.dp)) { Pic(R.drawable.i_back, stringResource(R.string.back)) } else Spacer(Modifier.width(16.dp))
                    if (title != null) Text(title, Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() }, style = type.titleLarge) else Spacer(Modifier.weight(1f))
                    top()
                }
            }
            val edge = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            if (head != null) BoxWithConstraints(Modifier.weight(1f).widthIn(max = 600.dp).fillMaxWidth()) {
                val half = maxHeight * if (tight) 0.42f else 0.52f
                Box(Modifier.fillMaxWidth().height(half)) { head() }
                Surface(Modifier.padding(top = half - 28.dp).fillMaxSize(), shape = edge, color = colours.surface, contentColor = colours.onSurface) {
                    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(24.dp, 20.dp, 24.dp, 28.dp).navigationBarsPadding(), content = content)
                }
            } else BoxWithConstraints(Modifier.weight(1f).widthIn(max = 600.dp).fillMaxWidth()) {
                val rest = (maxHeight - window).coerceAtLeast(0.dp)
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    Box(Modifier.fillMaxWidth().heightIn(min = window).onSizeChanged { stage.window = it.height.toFloat() }, contentAlignment = Alignment.BottomStart) {
                        if (over != null) CompositionLocalProvider(LocalContentColor provides Color.White) { Column(Modifier.fillMaxWidth().onSizeChanged { stage.words = it.height.toFloat() }.padding(24.dp, 8.dp, 24.dp, 18.dp), content = over) }
                    }
                    CompositionLocalProvider(LocalContentColor provides colours.onSurface) {
                        Column(Modifier.fillMaxWidth().heightIn(min = rest).sheet(colours.surface).padding(24.dp, 24.dp, 24.dp, 28.dp).navigationBarsPadding(), content = content)
                    }
                }
            }
        }
    }
}

/**
 * The ground of a long page, round at the top. It is drawn in two parts, because Android 8 and 9 paint nothing at all, without a word, when a
 * round shape is taller than their picture memory. A list of places is.
 */
private fun Modifier.sheet(ink: Color) = drawBehind {
    val r = 28.dp.toPx()
    drawRoundRect(ink, size = Size(size.width, minOf(size.height, 2 * r)), cornerRadius = CornerRadius(r))
    if (size.height > r) drawRect(ink, Offset(0f, r), Size(size.width, size.height - r))
}

/** Things come up one after the other, not all at once. */
@Composable
fun Rise(i: Int = 0, content: @Composable () -> Unit) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(440, minOf(i, 7) * 60, FastOutSlowInEasing)) }
    Box(Modifier.graphicsLayer { alpha = a.value; translationY = (1 - a.value) * 34.dp.toPx() }) { content() }
}

/** Buttons give way under the finger. */
@Composable
private fun pressed(i: MutableInteractionSource): State<Float> { val down by i.collectIsPressedAsState(); return animateFloatAsState(if (down) 0.96f else 1f, spring(0.45f, 700f), label = "press") }

@Composable
fun Big(text: String, modifier: Modifier = Modifier, @DrawableRes pic: Int? = null, busy: Boolean = false, enabled: Boolean = true, danger: Boolean = false, onClick: () -> Unit) {
    val i = remember { MutableInteractionSource() }; val s by pressed(i)
    Button(onClick, modifier.graphicsLayer { scaleX = s; scaleY = s }.fillMaxWidth().heightIn(min = 58.dp), enabled = enabled && !busy, shape = Bubble, interactionSource = i,
        colors = if (danger) ButtonDefaults.buttonColors(containerColor = Color(0xFFB92F1A), contentColor = Color.White) else ButtonDefaults.buttonColors()) {
        if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = LocalContentColor.current) else if (pic != null) Pic(pic)
        if (busy || pic != null) Spacer(Modifier.width(12.dp))
        Text(text, style = type.labelLarge)
    }
}

@Composable
fun Quiet(text: String, modifier: Modifier = Modifier, @DrawableRes pic: Int? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val i = remember { MutableInteractionSource() }; val s by pressed(i)
    OutlinedButton(onClick, modifier.graphicsLayer { scaleX = s; scaleY = s }.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled, shape = Bubble, border = BorderStroke(1.dp, colours.outline), interactionSource = i) {
        if (pic != null) { Pic(pic); Spacer(Modifier.width(12.dp)) }
        Text(text, style = type.labelLarge)
    }
}

@Composable fun Gap(h: Int = 16) = Spacer(Modifier.height(h.dp))
@Composable fun Head(text: String) = Text(text, Modifier.padding(top = 20.dp, bottom = 8.dp).semantics { heading() }, style = type.titleMedium)
@Composable fun Small(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = type.bodyMedium, color = colours.onSurfaceVariant)

/** Something the person should know now. Read out when it appears. */
@Composable
fun Note(text: String, modifier: Modifier = Modifier, @DrawableRes pic: Int = R.drawable.i_warning, strong: Boolean = false, action: String? = null, onAction: () -> Unit = {}) =
    Surface(modifier.fillMaxWidth().padding(vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, shape = RoundedCornerShape(16.dp), color = if (strong) Ink.yellow else colours.surfaceVariant, contentColor = if (strong) Ink.night else colours.onSurface) {
        Column(Modifier.padding(16.dp, 12.dp)) {
            Row(verticalAlignment = Alignment.Top) { Pic(pic, null, Modifier.padding(top = 2.dp).size(22.dp)); Spacer(Modifier.width(12.dp)); Text(text, style = type.bodyMedium) }
            if (action != null) TextButton(onAction, Modifier.align(Alignment.End).heightIn(min = 48.dp), colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)) { Text(action, style = type.labelLarge) }
        }
    }

@DrawableRes fun pic(c: Category) = when (c) {
    Category.THEATRE -> R.drawable.i_theatre; Category.MALL -> R.drawable.i_mall; Category.SHOPPING -> R.drawable.i_shopping; Category.RESTAURANT -> R.drawable.i_restaurant
    Category.CAFE -> R.drawable.i_cafe; Category.HOTEL -> R.drawable.i_hotel; Category.BEACH -> R.drawable.i_beach; Category.PARK -> R.drawable.i_park
}
fun word(c: Category) = when (c) {
    Category.THEATRE -> R.string.theatre; Category.MALL -> R.string.mall; Category.SHOPPING -> R.string.shopping; Category.RESTAURANT -> R.string.restaurant
    Category.CAFE -> R.string.cafe; Category.HOTEL -> R.string.hotel; Category.BEACH -> R.string.beach; Category.PARK -> R.string.park
}
@DrawableRes fun pic(m: Mode) = when (m) { Mode.TWO_WHEELER -> R.drawable.i_bike; Mode.CAR -> R.drawable.i_car; Mode.WALK -> R.drawable.i_walk; Mode.TRANSIT -> R.drawable.i_bus }
fun word(m: Mode) = when (m) { Mode.TWO_WHEELER -> R.string.two_wheeler; Mode.CAR -> R.string.car; Mode.WALK -> R.string.walk; Mode.TRANSIT -> R.string.transit }

@Composable fun say(e: Eta) = Notices.say(LocalContext.current, e)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Chips(all: List<T>, chosen: (T) -> Boolean, text: @Composable (T) -> String, pic: ((T) -> Int)? = null, onTap: (T) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    for (x in all) FilterChip(chosen(x), { onTap(x) }, { Text(text(x), Modifier.padding(vertical = 8.dp), style = type.bodyMedium) }, leadingIcon = pic?.let { p -> { Pic(p(x), null, Modifier.size(20.dp)) } }, shape = RoundedCornerShape(12.dp),
        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Ink.yellow, selectedLabelColor = Ink.night, selectedLeadingIconColor = Ink.night))
}

/** The sign of this app: two people on their way to one place. The longer line is the longer trip. */
@Composable
fun Race(me: Eta?, friend: Eta?, friendName: String, myMode: Mode, friendMode: Mode, scale: Int = maxOf(me?.seconds ?: 0, friend?.seconds ?: 0, 60)) {
    val you = stringResource(R.string.you)
    val text = listOfNotNull(me?.let { "$you: ${say(it)}" }, friend?.let { "$friendName: ${say(it)}" }).joinToString(". ")
    Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = text }) {
        Lane(you, me, myMode, Ink.yellow, scale); Lane(friendName, friend, friendMode, Ink.red, scale)
    }
}

@Composable
private fun Lane(name: String, eta: Eta?, mode: Mode, colour: Color, scale: Int) = Column(Modifier.padding(vertical = 5.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f), style = type.bodyMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Text(eta?.let { say(it) } ?: "–", style = type.titleMedium)
    }
    // Both lines grow from the place when they first appear: the longer one takes the eye.
    val line = remember { Animatable(0f) }; val want = if (eta == null) 0f else (eta.seconds.toFloat() / scale).coerceIn(0.06f, 1f)
    LaunchedEffect(want) { line.animateTo(want, tween(850, easing = FastOutSlowInEasing)) }
    val part = line.value
    val road = colours.outline.copy(alpha = 0.45f)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.weight(1f).height(26.dp)) {
            val y = size.height / 2; val end = size.width - 6.dp.toPx(); val start = end * (1 - part)
            drawLine(road, Offset(0f, y), Offset(end, y), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 6.dp.toPx())))
            if (eta != null) { drawLine(colour, Offset(start + 13.dp.toPx(), y), Offset(end, y), 6.dp.toPx(), StrokeCap.Round); val at = Offset(start.coerceAtLeast(13.dp.toPx()), y); drawCircle(colour.copy(alpha = 0.28f), 13.dp.toPx() * 1.35f, at); drawCircle(colour, 11.dp.toPx(), at) }
        }
        Pic(pic(mode), null, Modifier.size(20.dp), colours.onSurfaceVariant); Spacer(Modifier.width(4.dp)); Pic(R.drawable.i_pin, null, Modifier.size(22.dp), Ink.green)
    }
}

@Composable
fun Round(@DrawableRes id: Int) = Box(Modifier.size(44.dp).clip(CircleShape).background(colours.surfaceVariant), contentAlignment = Alignment.Center) { Pic(id, null, Modifier.size(24.dp)) }

@Composable
fun Sure(title: String, text: String, yes: String, onNo: () -> Unit, onYes: () -> Unit) = AlertDialog(onNo, { TextButton(onYes) { Text(yes, color = colours.error, style = type.labelLarge) } },
    dismissButton = { TextButton(onNo) { Text(stringResource(R.string.no_go_back), style = type.labelLarge) } }, title = { Text(title, style = type.titleLarge) }, text = { Text(text, style = type.bodyLarge) })

fun troubleText(e: Throwable) = when ((e as? Trouble)?.kind) {
    Trouble.Kind.OFFLINE -> R.string.trouble_offline; Trouble.Kind.BUSY -> R.string.trouble_busy; Trouble.Kind.NO_SUCH_CODE -> R.string.trouble_no_code
    Trouble.Kind.EXPIRED -> R.string.trouble_expired; Trouble.Kind.TAKEN -> R.string.trouble_taken; else -> R.string.trouble_failed
}

/** Runs something that needs the network, one at a time, and says in plain words when it did not work. */
class Doing(private val scope: CoroutineScope, private val failed: (Throwable) -> Unit) {
    var busy by mutableStateOf(false); private set
    operator fun invoke(work: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch { try { work() } catch (e: Exception) { if (e is CancellationException) throw e; android.util.Log.w("NearlyThere", "trouble: $e"); failed(e) } finally { busy = false } }
    }
}
@Composable
fun rememberDoing(): Doing {
    val scope = rememberCoroutineScope(); val say = LocalSay.current; val r = LocalResources.current
    return remember(r) { Doing(scope) { say(r.getString(troubleText(it))) } }
}
