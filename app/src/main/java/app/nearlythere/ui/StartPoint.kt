package app.nearlythere.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import app.nearlythere.*
import app.nearlythere.R
import app.nearlythere.engine.Mode
import app.nearlythere.engine.Search
import app.nearlythere.engine.Spot
import app.nearlythere.engine.Venue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

val StartSaver = Saver<MutableState<Start?>, List<Any>>({ s -> s.value?.let { listOf(it.spot.lat, it.spot.lon, it.rough) } ?: emptyList() }, { l -> mutableStateOf(if (l.size == 3) Start(Spot(l[0] as Double, l[1] as Double), l[2] as Boolean) else null) })

val LOCATION = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
fun settings(a: Activity) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", a.packageName, null))

private val CITIES = listOf(R.string.chennai to Spot(13.0827, 80.2707), R.string.coimbatore to Spot(11.0168, 76.9558), R.string.madurai to Spot(9.9252, 78.1198), R.string.trichy to Spot(10.7905, 78.7047), R.string.salem to Spot(11.6643, 78.1460))

/** How the person travels and where from: by the phone's position, or by a pin on the map. */
@Composable
fun StartPoint(nt: NearlyThere, mode: Mode, onMode: (Mode) -> Unit, start: Start?, onStart: (Start) -> Unit, onPick: () -> Unit) {
    val a = LocalActivity.current!!
    val doing = rememberDoing()
    // After the map this screen begins anew, so a point from there never counts as the phone's own.
    var located by rememberSaveable { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Int?>(null) }; var forever by remember { mutableStateOf(false) }
    fun locate() = doing {
        problem = null
        if (!nt.where.isOn) { problem = R.string.gps_off; return@doing }
        val f = try { nt.where.once() } catch (e: SecurityException) { null }
        if (f == null) problem = R.string.gps_none else { located = true; onStart(Start(f.spot, nt.where.allowed != Where.Allowed.EXACT || f.accuracy > 500)) }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (nt.where.allowed == Where.Allowed.NO) { problem = R.string.location_denied; forever = LOCATION.none { p -> ActivityCompat.shouldShowRequestPermissionRationale(a, p) } } else locate()
    }
    Head(stringResource(R.string.how_travel), first = true)
    Tiles(*Mode.entries.map { m -> Tile(stringResource(word(m)), pic(m), m == mode) { onMode(m) } }.toTypedArray())
    Head(stringResource(R.string.where_from))
    problem?.let { p -> if (forever && p == R.string.location_denied) Note(stringResource(p), action = stringResource(R.string.open_settings)) { a.startActivity(settings(a)) } else Note(stringResource(p)) }
    Tiles(Tile(stringResource(if (doing.busy) R.string.finding_you else R.string.use_location), R.drawable.i_here, start != null && located, !doing.busy) { if (nt.where.allowed == Where.Allowed.NO) ask.launch(LOCATION) else locate() }, Tile(stringResource(R.string.pick_on_map), R.drawable.i_pin, start != null && !located, onClick = onPick))
    Gap(6)
    if (start != null) Note(stringResource(if (start.rough) R.string.start_rough else R.string.start_set), pic = R.drawable.i_check, good = !start.rough)
    Gap(4)
    Small(stringResource(R.string.start_why))
}

/** A map with a pin in the middle. Known places can be typed instead, which also works without seeing the map. */
@Composable
fun Picker(nt: NearlyThere, title: String, first: Spot?, onBack: () -> Unit, onDone: (Spot) -> Unit) {
    BackHandler(onBack = onBack); Cover()
    var centre by remember { mutableStateOf(first ?: CITIES[0].second) }
    var chosen by remember { mutableStateOf(centre) }
    var query by remember { mutableStateOf("") }; var jump by remember { mutableIntStateOf(0) }
    fun go(s: Spot) { centre = s; chosen = s; query = ""; jump++ }
    val venues by produceState(emptyList<Venue>()) { value = nt.data.venues.await() }
    val found by produceState<List<Venue>?>(null, query, venues) { value = null; delay(200); value = if (query.isBlank() || venues.isEmpty()) null else withContext(Dispatchers.Default) { Search.find(query, venues, chosen, 5) } }
    Surface(Modifier.fillMaxSize(), color = Ink.night, contentColor = androidx.compose.ui.graphics.Color.White) { MaterialTheme(night) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.IconButton(onBack, Modifier.size(48.dp)) { Pic(R.drawable.i_back, stringResource(R.string.back)) }
                Text(title, Modifier.weight(1f).padding(start = 8.dp), style = type.titleLarge)
            }
            Column(Modifier.padding(horizontal = 16.dp)) {
                Field(query, stringResource(R.string.search_near), search = true) { query = it }
                for (v in found.orEmpty()) VenueLine(v) { go(v.spot) }
                if (found?.isEmpty() == true) Small(stringResource(R.string.near_none), Modifier.padding(vertical = 6.dp))
                if (query.isBlank() || found?.isEmpty() == true) Row(Modifier.fillMaxWidth().horizontal()) { Chips(CITIES, { false }, { stringResource(it.first) }) { go(it.second) } }
            }
            MapBox(Modifier.fillMaxWidth().weight(1f).heightIn(min = 160.dp), stringResource(R.string.map_pick), emptyList(), centre, 13.0, jump) { chosen = it }
            Box(Modifier.padding(16.dp)) { Big(stringResource(R.string.use_this_spot), pic = R.drawable.i_check) { onDone(chosen) } }
        }
    } }
}
