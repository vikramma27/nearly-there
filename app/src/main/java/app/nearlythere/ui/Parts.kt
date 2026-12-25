package app.nearlythere.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.times
import androidx.compose.ui.zIndex
import app.nearlythere.*
import app.nearlythere.R
import app.nearlythere.engine.Category
import app.nearlythere.engine.Eta
import app.nearlythere.engine.Invite
import app.nearlythere.engine.Mode
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

val colours @Composable get() = MaterialTheme.colorScheme
val type @Composable get() = MaterialTheme.typography
/** Shows one short line on the picture, away from all buttons; TalkBack reads it out. */
val LocalSay = staticCompositionLocalOf<(String) -> Unit> { {} }

@Composable
fun Pic(@DrawableRes id: Int, text: String? = null, modifier: Modifier = Modifier.size(24.dp), tint: Color = LocalContentColor.current) = Icon(painterResource(id), text, modifier, tint)

/** The words that stand on the picture, and all buttons, carry the corner of the speech bubble. */
val Bubble = RoundedCornerShape(22.dp, 22.dp, 22.dp, 6.dp)
private val Sheet = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)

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
                // Over a map the title stands on a shade that runs out, so the map reaches up to the edge of the screen.
                val shade = if (head == null) Modifier else Modifier.zIndex(1f).drawBehind { val up = 120.dp.toPx(); drawRect(Brush.verticalGradient(0f to Ink.night, .72f to Ink.night.copy(alpha = .82f), 1f to Color.Transparent, startY = -up, endY = size.height + 18.dp.toPx()), Offset(0f, -up), Size(size.width, size.height + up + 18.dp.toPx())) }
                Row(shade.widthIn(max = 600.dp).fillMaxWidth().heightIn(min = 60.dp).onGloballyPositioned { stage.bar = it.boundsInRoot().bottom }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (back != null) IconButton(back, Modifier.size(48.dp)) { Pic(R.drawable.i_back, stringResource(R.string.back)) } else Spacer(Modifier.width(16.dp))
                    if (title != null) Text(title, Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() }, style = type.titleLarge) else Spacer(Modifier.weight(1f))
                    top()
                }
            }
            if (head != null) BoxWithConstraints(Modifier.weight(1f).widthIn(max = 600.dp).fillMaxWidth()) {
                val half = maxHeight * if (tight) 0.42f else 0.52f
                Box(Modifier.fillMaxWidth().height(half).layout { m, c -> val up = stage.bar.toInt(); val p = m.measure(c.copy(minHeight = c.maxHeight + up, maxHeight = c.maxHeight + up)); layout(p.width, c.maxHeight) { p.place(0, -up) } }) { head() }
                Surface(Modifier.padding(top = half - 30.dp).fillMaxSize(), shape = Sheet, color = colours.surface, contentColor = colours.onSurface, shadowElevation = 12.dp) {
                    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(20.dp, 22.dp, 20.dp, 28.dp).navigationBarsPadding(), content = content)
                }
            } else BoxWithConstraints(Modifier.weight(1f).widthIn(max = 600.dp).fillMaxWidth()) {
                val rest = (maxHeight - window).coerceAtLeast(0.dp)
                // Round at the top also when the page has been scrolled under the title.
                Column(Modifier.fillMaxSize().clip(Sheet).verticalScroll(scroll)) {
                    Box(Modifier.fillMaxWidth().heightIn(min = window).onSizeChanged { stage.window = it.height.toFloat() }, contentAlignment = Alignment.BottomStart) {
                        if (over != null) CompositionLocalProvider(LocalContentColor provides Color.White) { Column(Modifier.fillMaxWidth().onSizeChanged { stage.words = it.height.toFloat() }.padding(22.dp, 8.dp, 22.dp, 18.dp), content = over) }
                    }
                    CompositionLocalProvider(LocalContentColor provides colours.onSurface) {
                        Column(Modifier.fillMaxWidth().heightIn(min = rest).sheet(colours.surface).padding(20.dp, 24.dp, 20.dp, 28.dp).navigationBarsPadding(), content = content)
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
    val r = 30.dp.toPx()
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

/** A round window for a picture. */
@Composable
fun Disc(@DrawableRes pic: Int, size: Dp = 42.dp, back: Color = colours.surfaceVariant, ink: Color = colours.onSurface, modifier: Modifier = Modifier) = Box(modifier.size(size).clip(CircleShape).background(back), contentAlignment = Alignment.Center) { Pic(pic, null, Modifier.size(size * .56f), ink) }

/** The one thing to do on a screen. Its disc leans forward under the finger. */
@Composable
fun Big(text: String, modifier: Modifier = Modifier, @DrawableRes pic: Int = R.drawable.i_next, busy: Boolean = false, enabled: Boolean = true, danger: Boolean = false, tall: Boolean = false, onClick: () -> Unit) {
    val i = remember { MutableInteractionSource() }; val s by pressed(i)
    val back = if (!enabled) colours.surfaceVariant else if (danger) Ink.stop else colours.primary; val ink = if (!enabled) colours.onSurfaceVariant else if (danger) Color.White else colours.onPrimary
    Surface(onClick, modifier.graphicsLayer { scaleX = s; scaleY = s }.semantics { role = Role.Button }.fillMaxWidth(), enabled = enabled && !busy, shape = Bubble, color = back, contentColor = ink, shadowElevation = if (enabled) 5.dp else 0.dp, interactionSource = i) {
        Row(Modifier.heightIn(min = if (tall) 88.dp else 62.dp).padding(start = 22.dp, top = 8.dp, end = if (tall) 14.dp else 10.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = if (tall) type.headlineSmall else type.labelLarge); Spacer(Modifier.width(12.dp))
            val d = if (tall) 58.dp else 42.dp
            if (busy) Box(Modifier.size(d), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp, color = ink) }
            else Disc(pic, d, if (enabled) ink else colours.outlineVariant, back, Modifier.graphicsLayer { translationX = (1 - s) * 110.dp.toPx() })
        }
    }
}

/** Everything else that can be done. */
@Composable
fun Quiet(text: String, modifier: Modifier = Modifier, @DrawableRes pic: Int? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val i = remember { MutableInteractionSource() }; val s by pressed(i)
    Surface(onClick, modifier.graphicsLayer { scaleX = s; scaleY = s; alpha = if (enabled) 1f else .55f }.semantics { role = Role.Button }.fillMaxWidth(), enabled = enabled, shape = Bubble, color = colours.card, border = BorderStroke(1.dp, colours.outlineVariant), interactionSource = i) {
        Row(Modifier.heightIn(min = 58.dp).padding(start = if (pic == null) 22.dp else 10.dp, top = 8.dp, end = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (pic != null) { Disc(pic, 40.dp); Spacer(Modifier.width(14.dp)) }
            Text(text, Modifier.weight(1f), style = type.labelLarge)
        }
    }
}

/** One of a few tiles that stand side by side. */
class Tile(val text: String, @DrawableRes val pic: Int?, val chosen: Boolean? = null, val enabled: Boolean = true, val onClick: () -> Unit)

/** Tiles of the same size in a row. Where a word would not fit into one, as with large letters or in Tamil, there are two in a row. */
@Composable
fun Tiles(vararg all: Tile) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val measure = rememberTextMeasurer(); val look = type.labelMedium; val gap = 8.dp
    val each = if (all.size <= 2) all.size else with(LocalDensity.current) {
        val room = ((maxWidth - gap * (all.size - 1)) / all.size - 12.dp).toPx()
        if (all.any { t -> t.text.split(' ', '-').any { measure.measure("$it-", look).size.width > room } }) 2 else all.size
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in all.toList().chunked(each)) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (t in row) Tile(t, Modifier.weight(1f).fillMaxHeight()); repeat(each - row.size) { Spacer(Modifier.weight(1f)) } }
    }
}

@Composable
private fun Tile(t: Tile, modifier: Modifier) {
    val i = remember { MutableInteractionSource() }; val s by pressed(i); val on = t.chosen == true
    val back by animateColorAsState(if (on) Ink.yellow else colours.card, tween(220), label = "tile"); val ink = if (on) Ink.night else colours.onSurface
    val hop by animateFloatAsState(if (on) 1.14f else 1f, spring(.35f, 420f), label = "hop")
    Surface(t.onClick, modifier.graphicsLayer { scaleX = s; scaleY = s; alpha = if (t.enabled) 1f else .55f }.semantics { if (t.chosen == null) role = Role.Button else { role = Role.RadioButton; selected = on } }, enabled = t.enabled, shape = RoundedCornerShape(20.dp), color = back, contentColor = ink,
        border = BorderStroke(1.dp, if (on) Ink.yellow else colours.outlineVariant), shadowElevation = if (on) 4.dp else 0.dp, interactionSource = i) {
        Column(Modifier.heightIn(min = if (t.pic == null) 50.dp else 84.dp).padding(6.dp, 10.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            if (t.pic != null) { Pic(t.pic, null, Modifier.size(28.dp).graphicsLayer { scaleX = hop; scaleY = hop }); Spacer(Modifier.height(6.dp)) }
            // A line may end after a hyphen.
            Text(t.text.replace("-", "-\u200B"), style = type.labelMedium, textAlign = TextAlign.Center)
        }
    }
}

/** A card that lies on the sheet. By day it throws a violet shadow, by night a thin light runs round it. */
@Composable
fun Plate(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(24.dp), colour: Color = colours.card, inside: PaddingValues = PaddingValues(18.dp), onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val dark = colours.dark; val lift = if (dark) Modifier.border(1.dp, colours.outlineVariant, shape) else Modifier.shadow(9.dp, shape, ambientColor = Ink.night.copy(alpha = .35f), spotColor = Ink.night.copy(alpha = .4f))
    val ink = if (colour == Ink.yellow) Ink.night else colours.onSurface; val m = modifier.fillMaxWidth().then(lift)
    val body = @Composable { Column(Modifier.fillMaxWidth().padding(inside), content = content) }
    if (onClick == null) Surface(m, shape, colour, ink, content = body) else Surface(onClick, m.semantics { role = Role.Button }, shape = shape, color = colour, contentColor = ink, content = body)
}

/** Lines that belong together, on one card. */
@Composable fun Group(content: @Composable ColumnScope.() -> Unit) = Plate(inside = PaddingValues(0.dp, 4.dp), content = content)
@Composable fun Rule() = Box(Modifier.padding(start = 70.dp, end = 16.dp).fillMaxWidth().height(1.dp).background(colours.outlineVariant.copy(alpha = .7f)))

/** One line of a group: a picture, what it is, and what can be done with it. */
@Composable
fun Item(title: String, @DrawableRes pic: Int, text: String? = null, ink: Color = colours.onSurface, back: Color = colours.surfaceVariant, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, end: (@Composable () -> Unit)? = null) =
    Row(modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick, role = Role.Button) else Modifier).heightIn(min = 62.dp).padding(16.dp, 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Disc(pic, 40.dp, back, if (back == colours.surfaceVariant) ink else Color.White); Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) { Text(title, style = type.titleSmall, color = ink); if (!text.isNullOrEmpty()) Text(text, style = type.bodySmall, color = colours.onSurfaceVariant) }
        if (end != null) { Spacer(Modifier.width(8.dp)); end() } else if (onClick != null) Pic(R.drawable.i_more, null, Modifier.size(22.dp), colours.outline)
    }

@Composable
fun Toggle(title: String, @DrawableRes pic: Int, on: Boolean, text: String? = null, change: (Boolean) -> Unit) =
    Item(title, pic, text, modifier = Modifier.toggleable(on, role = Role.Switch, onValueChange = change)) { Switch(on, null, colors = SwitchDefaults.colors(checkedTrackColor = Ink.yellow, checkedThumbColor = Ink.night, checkedBorderColor = Ink.yellow, uncheckedTrackColor = colours.surfaceVariant, uncheckedThumbColor = colours.outline, uncheckedBorderColor = colours.outline)) }

@Composable fun Gap(h: Int = 16) = Spacer(Modifier.height(h.dp))
/** [first] when nothing stands above it. */
@Composable fun Head(text: String, first: Boolean = false) = Text(text, Modifier.padding(start = 2.dp, top = if (first) 0.dp else 26.dp, bottom = 10.dp).semantics { heading() }, style = type.titleMedium)
@Composable fun Small(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = type.bodyMedium, color = colours.onSurfaceVariant)

/** Something the person should know now. Read out when it appears. [strong] asks for an answer, [good] is good news. */
@Composable
fun Note(text: String, modifier: Modifier = Modifier, @DrawableRes pic: Int = R.drawable.i_warning, strong: Boolean = false, good: Boolean = false, action: String? = null, onAction: () -> Unit = {}) =
    Surface(modifier.fillMaxWidth().padding(vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, shape = RoundedCornerShape(20.dp), color = if (strong) Ink.yellow else colours.surfaceVariant.copy(alpha = if (strong) 1f else .75f), contentColor = if (strong) Ink.night else colours.onSurface) {
        Column(Modifier.padding(12.dp, 11.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Disc(pic, 34.dp, if (strong) Ink.night else if (good) Ink.green else colours.card, if (strong) Ink.yellow else if (good) Color.White else colours.onSurface); Spacer(Modifier.width(12.dp)); Text(text, Modifier.weight(1f), style = type.bodyMedium) }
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

/** Runs out to both edges of the sheet, for rows that can be pushed sideways. */
fun Modifier.bleed(by: Dp = 20.dp) = layout { m, c -> val e = by.roundToPx(); val w = c.maxWidth + 2 * e; val p = m.measure(c.copy(minWidth = w, maxWidth = w)); layout(c.maxWidth, p.height) { p.place(-e, 0) } }

/** Things to choose from. With [row] they stand in one line that can be pushed sideways, so that what they sort is seen without scrolling. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Chips(all: List<T>, chosen: (T) -> Boolean, text: @Composable (T) -> String, pic: ((T) -> Int)? = null, row: Boolean = false, onTap: (T) -> Unit) =
    if (row) Row(Modifier.bleed().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (x in all) Chip(text(x), pic?.invoke(x), chosen(x)) { onTap(x) } }
    else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) { for (x in all) Chip(text(x), pic?.invoke(x), chosen(x)) { onTap(x) } }

@Composable
private fun Chip(text: String, @DrawableRes pic: Int?, on: Boolean, onTap: () -> Unit) {
    val i = remember { MutableInteractionSource() }; val s by pressed(i)
    val back by animateColorAsState(if (on) Ink.yellow else colours.card, tween(200), label = "chip")
    Surface(on, onTap, Modifier.graphicsLayer { scaleX = s; scaleY = s }.semantics { role = Role.Checkbox }, shape = CircleShape, color = back, contentColor = if (on) Ink.night else colours.onSurface, border = BorderStroke(1.dp, if (on) Ink.yellow else colours.outlineVariant), interactionSource = i) {
        Row(Modifier.heightIn(min = 44.dp).padding(if (pic == null) 16.dp else 12.dp, 8.dp, 16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) { if (pic != null) { Pic(pic, null, Modifier.size(21.dp)); Spacer(Modifier.width(8.dp)) }; Text(text, style = type.labelMedium) }
    }
}

/** A person, everywhere the same: yellow is the one who holds the phone, red is the friend. */
@Composable
fun Face(letter: String, me: Boolean, size: Dp = 32.dp, modifier: Modifier = Modifier) = Box(modifier.size(size).shadow(3.dp, CircleShape).background(Color.White, CircleShape).padding(size * .08f).background(if (me) Ink.yellow else Ink.red, CircleShape), contentAlignment = Alignment.Center) {
    val s = with(LocalDensity.current) { (size * .46f).toSp() }; Text(letter, style = TextStyle(fontFamily = AnekWide, fontSize = s, lineHeight = s * 1.2f, color = if (me) Ink.night else Color.White), maxLines = 1)
}

/**
 * The sign of this app: one road, a person at each end and the place between them. When it lies in the middle, it is fair. On the trip both come closer to it.
 * [whole] are the seconds that both had to go when they set off.
 */
@Composable
fun Road(me: Eta?, friend: Eta?, friendName: String, myMode: Mode, friendMode: Mode, myLetter: String, whole: Pair<Int, Int>? = null, big: Boolean = false) {
    val you = stringResource(R.string.you)
    val text = listOfNotNull(me?.let { "$you: ${say(it)}" }, friend?.let { "$friendName: ${say(it)}" }).joinToString(". ")
    val a = whole?.first?.takeIf { it > 0 } ?: me?.seconds ?: 0; val b = whole?.second?.takeIf { it > 0 } ?: friend?.seconds ?: 0
    Column(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = text }) {
        Row(Modifier.fillMaxWidth()) { Minutes(you, me, myMode, big, false, Modifier.weight(1f)); Spacer(Modifier.width(12.dp)); Minutes(friendName, friend, friendMode, big, true, Modifier.weight(1f)) }
        Spacer(Modifier.height(if (big) 8.dp else 4.dp))
        Lane(if (a > 0 && b > 0) a.toFloat() / (a + b) else .5f, me?.let { if (a > 0) it.seconds.toFloat() / a else 0f }, friend?.let { if (b > 0) it.seconds.toFloat() / b else 0f }, myLetter, firstLetter(friendName), if (big) 38.dp else 30.dp)
    }
}

@Composable
private fun Minutes(name: String, eta: Eta?, mode: Mode, big: Boolean, end: Boolean, modifier: Modifier) = Column(modifier, horizontalAlignment = if (end) Alignment.End else Alignment.Start) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val m = @Composable { Pic(pic(mode), null, Modifier.size(18.dp), colours.onSurfaceVariant) }
        if (!end) { m(); Spacer(Modifier.width(6.dp)) }
        Text(name, Modifier.weight(1f, false), style = type.bodySmall, color = colours.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (end) { Spacer(Modifier.width(6.dp)); m() }
    }
    // A new time rolls in like on a clock.
    AnimatedContent(eta?.let { say(it) } ?: "–", transitionSpec = { (slideInVertically(tween(360)) { it / 2 } + fadeIn(tween(260))) togetherWith (slideOutVertically(tween(260)) { -it / 2 } + fadeOut(tween(160))) using SizeTransform(false) }, label = "minutes") { Text(it, style = if (big) type.headlineMedium else type.headlineSmall, textAlign = if (end) TextAlign.End else TextAlign.Start) }
}

/** [part] is where the place lies between the two, [mine] and [theirs] how much of their way each still has to go. Without a time only the road is seen. */
@Composable
fun Lane(part: Float, mine: Float?, theirs: Float?, myLetter: String, friendLetter: String, size: Dp) {
    val soft = spring<Float>(1f, 60f)
    val p by animateFloatAsState(part.coerceIn(.24f, .76f), soft, label = "place"); val a by animateFloatAsState((mine ?: 1f).coerceIn(0f, 1f), soft, label = "me"); val b by animateFloatAsState((theirs ?: 1f).coerceIn(0f, 1f), soft, label = "friend")
    // Both ways grow towards the place, and there it lights up.
    val grow = remember { Animatable(0f) }; LaunchedEffect(Unit) { grow.animateTo(1f, tween(1_000, 80, FastOutSlowInEasing)) }
    val dots = colours.outline.copy(alpha = .6f); val ground = colours.card
    BoxWithConstraints(Modifier.fillMaxWidth().height(size * 1.35f)) {
        val w = constraints.maxWidth.toFloat(); val r = with(LocalDensity.current) { size.toPx() } / 2; val pin = r * .92f; val gap = r + pin * .72f
        // The people stop beside the place, not on it.
        fun x(end: Float, sign: Int, left: Float): Float { val near = p * w - sign * gap; return near + (end - near) * left }
        val mx = x(r, 1, a); val fx = x(w - r, -1, b)
        Canvas(Modifier.fillMaxSize()) {
            val y = this.size.height / 2; val t = (grow.value / .8f).coerceAtMost(1f)
            drawLine(dots, Offset(r, y), Offset(w - r, y), 2.4.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(.1f, 7.dp.toPx())))
            for ((from, colour, known) in listOf(Triple(fx, Ink.red, theirs != null), Triple(mx, Ink.yellow, mine != null))) if (known) {
                val to = from + (p * w - from) * t
                drawLine(colour.copy(alpha = .22f), Offset(from, y), Offset(to, y), 17.dp.toPx(), StrokeCap.Round); drawLine(ground, Offset(from, y), Offset(to, y), 9.dp.toPx(), StrokeCap.Round); drawLine(colour, Offset(from, y), Offset(to, y), 7.dp.toPx(), StrokeCap.Round)
            }
        }
        Face(friendLetter, false, size, Modifier.align(Alignment.CenterStart).offset { IntOffset((fx - r).roundToInt(), 0) }); Face(myLetter, true, size, Modifier.align(Alignment.CenterStart).offset { IntOffset((mx - r).roundToInt(), 0) })
        val pop = ((grow.value - .7f) / .3f).coerceIn(0f, 1f)
        Box(Modifier.align(Alignment.CenterStart).offset { IntOffset((p * w - pin).roundToInt(), 0) }.graphicsLayer { val k = pop * (1 + .35f * sin(pop * PI.toFloat())); scaleX = k; scaleY = k }.size(size * .92f).background(Color.White, CircleShape).padding(size * .07f).background(Ink.green, CircleShape), contentAlignment = Alignment.Center) { Pic(R.drawable.i_pin, null, Modifier.size(size * .52f), Color.White) }
    }
}

/** The two on their way to the place, again and again: what this app is about, for a home that is still empty. */
@Composable
fun Story(myLetter: String) {
    val moving = rememberMoving(); val go = remember { Animatable(.62f) }
    LaunchedEffect(moving) { if (moving) while (true) { go.snapTo(1f); delay(700); go.animateTo(0f, tween(3_600, easing = FastOutSlowInEasing)); delay(1_900); go.animateTo(1f, tween(900)) } }
    val s by remember { derivedStateOf { (go.value * 200).toInt() / 200f } }
    Lane(.5f, s, (s * 1.12f).coerceAtMost(1f), myLetter, "?", 36.dp)
}

/** The code turns up letter by letter, as on the board of a bus stand. */
@Composable
fun Board(code: String) {
    val moving = rememberMoving(); val t = remember(code) { Animatable(0f) }
    LaunchedEffect(code, moving) { if (moving) t.animateTo(1f, tween(1_700, 250, LinearEasing)) else t.snapTo(1f) }
    val shown = Invite.show(code); val spelled = code.toList().joinToString(" ")
    BoxWithConstraints(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spelled; this.text = AnnotatedString(shown) }, contentAlignment = Alignment.Center) {
        val w = ((maxWidth - 40.dp) / 8).coerceAtMost(42.dp); val size = with(LocalDensity.current) { (w * .82f).toSp() }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            code.forEachIndexed { i, c ->
                if (i == 4) Spacer(Modifier.width(8.dp))
                val u = (t.value * 13 - i).coerceIn(0f, 5f); val k = u.toInt(); val letter = if (k >= 5) c else FLAPS[(c.code + 5 * k + i) % FLAPS.length]
                Box(Modifier.size(w, w * 1.4f).graphicsLayer { rotationX = if (k >= 5) 0f else (u - k - 1) * 78f; cameraDistance = 9 * density }.background(Ink.night, RoundedCornerShape(8.dp)).drawWithContent { drawContent(); drawLine(Color.Black.copy(alpha = .55f), Offset(0f, this.size.height / 2), Offset(this.size.width, this.size.height / 2), 1.5.dp.toPx()) }, contentAlignment = Alignment.Center) {
                    Text(letter.toString(), style = TextStyle(fontFamily = AnekWide, fontSize = size, lineHeight = size * 1.2f, color = if (k == 0) Ink.yellow.copy(alpha = .25f) else Ink.yellow))
                }
            }
        }
    }
}
private const val FLAPS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

@Composable
fun Sure(title: String, text: String, yes: String, onNo: () -> Unit, onYes: () -> Unit) = AlertDialog(onNo, shape = Bubble, confirmButton = { TextButton(onYes) { Text(yes, color = colours.error, style = type.labelLarge) } },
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

/** A moment as people write it: 25 Dec 2026, 6:00 pm. */
@Composable fun day(at: Long): String { val l = LocalConfiguration.current.locales[0]; return remember(at, l) { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT, l).format(java.util.Date(at)) } }
/** 2026-12 as people write it: December 2026. */
@Composable fun month(m: String): String { val l = LocalConfiguration.current.locales[0]; return remember(m, l) { java.time.YearMonth.parse(m).format(java.time.format.DateTimeFormatter.ofPattern("LLLL yyyy", l)) } }
