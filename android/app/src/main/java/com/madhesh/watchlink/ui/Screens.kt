package com.madhesh.watchlink.ui

import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import com.madhesh.watchlink.ble.WatchConnection.Status
import com.madhesh.watchlink.osmand.OsmAndLink
import com.madhesh.watchlink.protocol.*
import java.util.Locale
import kotlinx.coroutines.*

/** Everything the screens show, copied at one moment. */
data class Ui(
    val status: Status, val problem: String?, val battery: Int?, val firmware: String?, val installing: Int?, val testing: Boolean,
    val finding: Boolean, val ringing: Boolean, val display: Settings.Display?, val turn: Guide.Step.Show?, val osmand: OsmAndLink.State,
    val osmandDialog: Boolean, val stay: Boolean, val directions: Boolean, val buzz: Boolean, val notifications: Boolean, val apps: Set<String>,
    val calls: Boolean, val onlyScreenOff: Boolean, val keepTime: Boolean, val metric: Boolean, val clock24: Boolean, val language: String,
    val raise: Boolean?, val findPhone: Boolean?, val access: Boolean, val batterySaver: Boolean, val log: List<String>,
    val health: Boolean, val syncing: Boolean, val syncProblem: String?, val lastSync: Long, val healthVersion: Int,
    val measureHeart: Boolean?, val goal: Int?, val age: Int?, val move: Settings.Reminder?, val drink: Settings.Reminder?,
    val detection: Detection?, val sports: Map<Int, String>,
    val alarms: AlarmTable?, val replying: Boolean, val replies: List<String>, val contacts: List<Contact>, val contactRoom: Int?, val contactsTaken: Boolean?,
    val faces: FaceList?, val directionsFace: String?, val busy: Boolean, val addingFace: Int?, val music: Boolean, val weather: Boolean, val placeName: String?, val forecast: Forecast?, val weatherTime: Long,
    val weatherProblem: String?, val callAddress: Boolean, val callsPaired: Boolean, val phone: PhoneUi,
    val maps: Boolean, val mapsText: String?, val mapsIcons: Map<String, Directions.Arrow?>, val notes: List<Note>, val recording: Boolean, val paused: Boolean, val kmBuzz: Boolean, val canCamera: Boolean,
    val batteryVersion: Int, val photoFaces: Set<String>, val connect: ConnectUi?
) { val ready get() = status == Status.READY }

/** Null in [Ui] where Android has no Health Connect. */
data class ConnectUi(val on: Boolean, val given: Set<com.madhesh.watchlink.health.Shared>, val problem: String?, val busy: Boolean, val at: Long)

/** Something outside the app wants a page. */
sealed interface Asks {
    class Write(val note: Note) : Asks
    class Camera(val open: Boolean) : Asks
    data object Connect : Asks
}

/** Everything the screens can ask for. */
interface Actions : PhoneActions {
    fun connect(); fun disconnect(); fun findWatch(start: Boolean); fun stopRinging()
    fun stay(on: Boolean); fun directions(on: Boolean); fun buzz(on: Boolean); fun osmandHelp(); fun test()
    fun notifications(on: Boolean); fun app(name: String, on: Boolean); fun calls(on: Boolean); fun onlyScreenOff(on: Boolean)
    fun access(); fun batterySettings(); fun setTime(); fun keepTime(on: Boolean)
    fun units(metric: Boolean, clock24: Boolean, language: String); fun display(to: Settings.Display)
    fun raise(on: Boolean); fun findPhone(on: Boolean); fun message(text: String, title: String = "Message"): Boolean; fun copyLog()
    fun appInfo(); fun health(on: Boolean); fun sync(); fun goal(steps: Int); fun measureHeart(on: Boolean, age: Int)
    fun move(to: Settings.Reminder); fun drink(to: Settings.Reminder); fun exportHealth(); fun deleteHealth()
    fun detect(which: Int, on: Boolean); fun nameSport(sport: Int, name: String); fun exportRoute(workout: Workout)
    fun alarm(slot: Int, to: Alarm?); fun replying(on: Boolean); fun replies(to: List<String>); fun pickContact(); fun contacts(to: List<Contact>)
    fun askFaces(); fun face(name: String); fun addFace(); fun deleteFace(name: String); fun music(on: Boolean); fun weather(on: Boolean); fun pairCalls(); fun bluetoothSettings()
    fun photoFace(file: ByteArray): Boolean; fun shareHealth(on: Boolean); fun openConnect(); suspend fun batteryReadings(days: Int): List<BatteryReading>
    val asks: Asks?; fun answered()
    fun maps(on: Boolean); fun mapsArrow(icon: String, arrow: Directions.Arrow?); fun mapsNotifications()
    fun saveNote(note: Note); fun deleteNote(id: Long); fun sendNote(note: Note): Boolean
    fun askCamera(); fun shutter(press: (() -> Unit)?); fun openPhoto(photo: android.net.Uri)
    fun record(sport: Int); fun recording(): com.madhesh.watchlink.phone.Recorder.Now?; fun pauseRecording(); fun stopRecording(save: Boolean): Long?; fun kmBuzz(on: Boolean); fun deleteWorkout(w: Workout)
    suspend fun workouts(): List<Workout>; suspend fun workout(w: Workout): com.madhesh.watchlink.health.WorkoutDetail
    suspend fun day(date: java.time.LocalDate): HealthDay
    suspend fun totals(days: Int): List<com.madhesh.watchlink.health.DayTotal>
}

private enum class Tab(val label: String) { TODAY("Today"), WORKOUTS("Workouts"), PHONE("Phone"), DIRECTIONS("Directions"), WATCH("Watch") }
private enum class Sub { PLAYER, FIND, APPS, ALARMS, REPLIES, CONTACTS, FACES, PHOTO, BATTERY, CONNECT, EXTRAS, WORKOUT, RECORD, DETECTION, HEALTH, METRIC, NOTES, CAMERA, MAPS, NOTIFICATIONS, CALLS, DISPLAY, TIME, MESSAGE, LOG }

@Composable
fun App(ui: Ui, act: Actions) {
    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    var sub by rememberSaveable { mutableStateOf<Sub?>(null) }
    var workout by rememberSaveable { mutableLongStateOf(0) }
    var metric by rememberSaveable { mutableStateOf(Metric.STEPS) }
    var daysBack by rememberSaveable { mutableIntStateOf(0) }
    var shared by remember { mutableStateOf<Note?>(null) }
    var visit by remember { mutableIntStateOf(0) }
    val asks = act.asks
    LaunchedEffect(asks) {
        when (asks) {
            is Asks.Write -> { shared = asks.note; visit++; tab = Tab.WATCH; sub = Sub.NOTES }
            is Asks.Camera -> if (asks.open) { tab = Tab.WATCH; sub = Sub.CAMERA } else if (sub == Sub.CAMERA) sub = null
            is Asks.Connect -> { tab = Tab.WATCH; sub = Sub.CONNECT }
            null -> return@LaunchedEffect
        }
        act.answered()
    }
    val back = { sub = when (sub) { Sub.PHOTO -> Sub.FACES; Sub.CONNECT -> Sub.HEALTH; else -> null } }
    BackHandler(sub != null || tab != Tab.TODAY) { if (sub != null) back() else tab = Tab.TODAY }
    Scaffold(containerColor = MaterialTheme.colorScheme.background, bottomBar = {
        NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
            for (t in Tab.entries) NavigationBarItem(t == tab, { tab = t; sub = null }, label = { Text(t.label) }, icon = {
                Icon(when (t) { Tab.TODAY -> Glyph.Today; Tab.WORKOUTS -> Glyph.Stopwatch; Tab.PHONE -> Glyph.Phone; Tab.DIRECTIONS -> Glyph.Turn; Tab.WATCH -> Glyph.Watch }, null)
            })
        }
    }) { inner ->
        Column(Modifier.padding(inner).consumeWindowInsets(inner).imePadding()) {
            if (ui.ringing) Box(Modifier.padding(16.dp)) { Problem("Your watch is looking for this phone.", "Stop ringing", act::stopRinging) }
            key(tab, sub, visit) {
                when (sub) {
                    Sub.PLAYER -> PlayerPage(ui, act, back)
                    Sub.FIND -> FindPage(ui, act, back)
                    Sub.APPS -> WatchAppsPage(back) { place ->
                        sub = null
                        when (place) {
                            Place.PHONE -> tab = Tab.PHONE; Place.TODAY -> tab = Tab.TODAY; Place.WORKOUTS -> tab = Tab.WORKOUTS
                            Place.PLAYER -> sub = Sub.PLAYER; Place.WEATHER -> sub = Sub.EXTRAS; Place.ALARMS -> sub = Sub.ALARMS
                            Place.FIND -> sub = Sub.FIND; Place.HEALTH -> { metric = Metric.OXYGEN; daysBack = 0; sub = Sub.METRIC }; Place.LOUDNESS -> { metric = Metric.NOISE; daysBack = 0; sub = Sub.METRIC }
                            Place.CAMERA -> sub = Sub.CAMERA; Place.DISPLAY -> sub = Sub.DISPLAY
                        }
                    }
                    Sub.ALARMS -> AlarmsPage(ui, act, back)
                    Sub.REPLIES -> RepliesPage(ui, act, back)
                    Sub.CONTACTS -> ContactsPage(ui, act, back)
                    Sub.FACES -> FacesPage(ui, act, { sub = Sub.PHOTO }, back)
                    Sub.PHOTO -> PhotoFacePage(ui, act, back)
                    Sub.BATTERY -> BatteryPage(ui, act, back)
                    Sub.CONNECT -> ConnectPage(ui, act, back)
                    Sub.EXTRAS -> MusicWeatherPage(ui, act, back)
                    Sub.NOTES -> NotesPage(ui, act, shared.also { DisposableEffect(Unit) { onDispose { shared = null } } }, back)
                    Sub.CAMERA -> CameraPage(ui, act, back)
                    Sub.MAPS -> MapsArrowsPage(ui, act, back)
                    Sub.RECORD -> RecordPage(ui, act, back) { workout = it; sub = Sub.WORKOUT }
                    Sub.WORKOUT -> WorkoutPage(workout, ui, act, back)
                    Sub.DETECTION -> DetectionPage(ui, act, back)
                    Sub.HEALTH -> HealthSettings(ui, act, { sub = Sub.CONNECT }, back)
                    Sub.METRIC -> MetricPage(metric, daysBack, ui, act, back)
                    Sub.NOTIFICATIONS -> Notifications(ui, act, back)
                    Sub.CALLS -> Calls(ui, act, back)
                    Sub.DISPLAY -> Display(ui, act, back)
                    Sub.TIME -> Time(ui, act, back)
                    Sub.MESSAGE -> Message(ui, act, back)
                    Sub.LOG -> Log(ui, act, back)
                    null -> when (tab) {
                        Tab.TODAY -> Today(ui, act, { sub = Sub.NOTIFICATIONS }, { m, day -> metric = m; daysBack = day; sub = Sub.METRIC }) { tab = Tab.DIRECTIONS }
                        Tab.WORKOUTS -> Workouts(ui, act, { workout = it; sub = Sub.WORKOUT }, { sub = Sub.RECORD }) { sub = Sub.DETECTION }
                        Tab.PHONE -> PhonePage(ui, act, { sub = Sub.CALLS }) { sub = Sub.CONTACTS }
                        Tab.DIRECTIONS -> DirectionsPage(ui, act) { sub = Sub.MAPS }
                        Tab.WATCH -> WatchPage(ui, act) { sub = it }
                    }
                }
            }
        }
    }
}

private fun statusText(s: Status) = when (s) {
    Status.DISCONNECTED -> "Watch not connected"
    Status.SEARCHING -> "Searching for your watch"
    Status.PAIRING -> "Pairing. Accept it on the phone and watch."
    Status.CONNECTING -> "Connecting"
    Status.READY -> "Watch connected"
}

@Composable
private fun Today(ui: Ui, act: Actions, notifications: () -> Unit, history: (Metric, Int) -> Unit, directions: () -> Unit) = Page("Today") {
    if (ui.problem != null) Problem(ui.problem)
    if (ui.turn != null) Face(ui)
    else if (ui.health) Text(statusText(ui.status) + (ui.battery?.let { ", $it%" } ?: ""), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    else Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.Black).padding(24.dp)) {
        Text(statusText(ui.status), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = if (ui.ready) WatchTeal else WatchGrey, fontSize = 16.sp)
        if (ui.battery != null) Row(verticalAlignment = Alignment.Bottom) {
            Text("${ui.battery}", color = Color.White, fontSize = 88.sp, fontWeight = FontWeight.Bold, lineHeight = 96.sp)
            Text("%", Modifier.padding(start = 4.dp, bottom = 14.dp), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Medium)
        }
        val level = ui.battery ?: 0
        Row(Modifier.fillMaxWidth().padding(top = if (ui.battery == null) 20.dp else 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(20) { Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(3.dp)).background(if (it * 5 < level) (if (level <= 15) WatchRed else WatchTeal) else Color(0xFF232C2F))) }
        }
        Text(if (ui.battery != null) "Watch battery" else "Connect to see the battery", Modifier.padding(top = 10.dp), color = WatchGrey, fontSize = 14.sp)
    }
    if (ui.status == Status.DISCONNECTED) Main("Connect", Modifier.fillMaxWidth(), click = act::connect)
    if (ui.health) HealthCards(ui, act, history)
    if (ui.status != Status.DISCONNECTED) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (ui.ready) Main(if (ui.finding) "Stop alert" else "Find watch", Modifier.weight(1f)) { act.findWatch(!ui.finding) }
        Quiet(if (ui.ready) "Disconnect" else "Cancel", Modifier.weight(1f), click = act::disconnect)
    }
    if (!ui.health) Group("Health") {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("See your steps, sleep and heart rate here. Watch Link reads them from the watch about every half hour and keeps them only on this phone.", lineHeight = 21.sp)
            Text("realme Link may then no longer get those readings.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            Main("Turn on health sync", Modifier.fillMaxWidth()) { act.health(true) }
        }
    }
    Group("Everyday use") {
        SwitchRow("Stay connected", ui.stay, "Also when the app is closed and after a restart", change = act::stay)
        Line()
        LinkRow("Notifications", when { !ui.notifications -> "Off"; !ui.access -> "Needs access"; ui.apps.size == 1 -> "1 app"; else -> "${ui.apps.size} apps" }, open = notifications)
        Line()
        LinkRow("Directions", if (ui.directions || ui.maps) "On" else "Off", open = directions)
    }
    if (ui.stay && ui.batterySaver) Group("Recommended") {
        LinkRow("Let Watch Link run in the background", note = "Your phone may close it to save battery. Find Watch Link in the list and choose Don't optimise.", open = act::batterySettings)
    }
}

@Composable
private fun Face(ui: Ui) {
    val turn = ui.turn
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.Black).padding(vertical = 28.dp, horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (turn == null) {
            TurnArrow(Directions.Arrow.RIGHT, 96.dp)
            Text(osmandText(ui), Modifier.padding(top = 18.dp), color = Color.White, fontSize = 17.sp, lineHeight = 24.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        } else {
            TurnArrow(turn.arrow, 150.dp)
            val far = turn.metres >= 1000
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
                Text(if (far) String.format(Locale.getDefault(), "%.1f", turn.metres / 1000f) else "${turn.metres}", color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Bold, lineHeight = 78.sp)
                Text(if (far) "km" else "m", Modifier.padding(start = 8.dp, bottom = 12.dp), color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Medium)
            }
            Text(stringArrayResource(com.madhesh.watchlink.R.array.turns)[turn.arrow.code], color = WatchGrey, fontSize = 17.sp)
            if (!ui.mapsText.isNullOrEmpty()) Text(ui.mapsText, Modifier.padding(top = 6.dp), color = Color.White, fontSize = 17.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

private fun osmandText(ui: Ui) = when {
    !ui.directions && !ui.maps -> "Turn on Google Maps or OsmAnd below to see your next turn here and on the watch."
    !ui.directions -> "Ready. Start navigation in Google Maps."
    ui.osmand == OsmAndLink.State.NOT_INSTALLED -> "OsmAnd is not installed on this phone."
    ui.osmand == OsmAndLink.State.NOT_ALLOWED && ui.osmandDialog -> "OsmAnd needs your permission. In its window, turn on Navigation, then tap Allow."
    ui.osmand == OsmAndLink.State.NOT_ALLOWED -> "Open OsmAnd, go to Plugins and turn on Watch Link."
    ui.osmand == OsmAndLink.State.LINKED -> if (ui.maps) "Ready. Start navigation in Google Maps or OsmAnd." else "Ready. Start navigation in OsmAnd."
    else -> "Starting OsmAnd"
}

@Composable
private fun DirectionsPage(ui: Ui, act: Actions, arrows: () -> Unit) = Page("Directions") {
    Face(ui)
    if (ui.problem != null) Problem(ui.problem)
    if (ui.directions && ui.osmand == OsmAndLink.State.NOT_INSTALLED) Main("Get OsmAnd", Modifier.fillMaxWidth(), click = act::osmandHelp)
    if (ui.directions && ui.osmand == OsmAndLink.State.NOT_ALLOWED && ui.osmandDialog) Main("Allow in OsmAnd", Modifier.fillMaxWidth(), click = act::osmandHelp)
    if (ui.maps && !ui.access) Problem("Android has not given Watch Link access to notifications. Google Maps' directions are read from there.", "Open the setting", act::access)
    if (ui.maps && !ui.access) GreySwitch(act)
    Group {
        SwitchRow("Follow Google Maps", ui.maps, "Reads the notification it shows while it navigates", change = act::maps)
        Line()
        SwitchRow("Follow OsmAnd", ui.directions, "Keeps going with the phone locked", change = act::directions)
        Line()
        SwitchRow("Buzz before each turn", ui.buzz, "Sends a short message, which makes the watch vibrate", change = act::buzz)
    }
    if (ui.maps) {
        val open = ui.mapsIcons.count { it.value == null }
        Group("Google Maps") {
            if (ui.mapsIcons.isNotEmpty()) { LinkRow("Its arrows", if (open == 0) null else "$open to name", "What each of its turn pictures means", open = arrows); Line() }
            LinkRow("Maps notification settings", note = "If no turns arrive, turn off Live updates there", open = act::mapsNotifications)
        }
        Hint("Google offers no official way to share directions, so Watch Link reads the distance and the arrow picture from its notification. If it cannot tell which way a picture points, the watch shows a dot with the distance until you name it under Its arrows. You can also correct one there.")
    }
    Quiet(when { ui.installing != null -> "Installing on the watch, ${ui.installing}%"; ui.testing -> "Stop the pretend route"; else -> "Play a pretend route" },
        Modifier.fillMaxWidth(), ui.ready && ui.installing == null && ui.turn == null, act::test)
    Hint(if (ui.ready) "Adds a Directions face to the watch the first time. While directions are showing, the watch's weather is replaced."
        else "Connect the watch to play a pretend route.")
}

@Composable
private fun MapsArrowsPage(ui: Ui, act: Actions, back: () -> Unit) = Page("Google Maps arrows", back) {
    Hint("These are the turn pictures Google Maps has shown so far. Tap one to say what it means. Watch Link remembers it.")
    val names = stringArrayResource(com.madhesh.watchlink.R.array.turns)
    var naming by rememberSaveable { mutableStateOf<String?>(null) }
    Group {
        for ((i, item) in ui.mapsIcons.entries.sortedBy { it.value != null }.withIndex()) {
            if (i > 0) Line()
            Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { naming = item.key }.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                MapsPicture(item.key, 48.dp)
                Text(item.value?.let { names[it.code] } ?: "Not named yet", Modifier.weight(1f), fontSize = 16.sp)
                Text("Change", color = MaterialTheme.colorScheme.primary)
            }
        }
    }
    val icon = naming
    if (icon != null) AlertDialog({ naming = null }, { TextButton({ naming = null }) { Text("Cancel") } }, title = { Text("What does this picture mean?") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            MapsPicture(icon, 72.dp)
            for (a in Directions.Arrow.entries) if (a != Directions.Arrow.NONE && a != Directions.Arrow.STRAIGHT_FAR && a != Directions.Arrow.OFF_ROUTE)
                TextButton({ naming = null; act.mapsArrow(icon, a) }, Modifier.fillMaxWidth()) { Text(names[a.code]) }
        }
    })
}

@Composable
private fun MapsPicture(icon: String, size: Dp) {
    val ink = MaterialTheme.colorScheme.onSurface
    val dots = remember(icon) { MapsIcon.dots(icon) }
    Canvas(Modifier.size(size)) {
        val k = this.size.width / MapsIcon.SIDE
        for ((i, on) in dots.withIndex()) if (on) drawRect(ink, androidx.compose.ui.geometry.Offset(i % MapsIcon.SIDE * k, i / MapsIcon.SIDE * k), androidx.compose.ui.geometry.Size(k + 0.5f, k + 0.5f))
    }
}

@Composable
private fun WatchPage(ui: Ui, act: Actions, open: (Sub) -> Unit) = Page("Watch") {
    Group("Alerts") {
        LinkRow("Notifications", if (ui.notifications) "On" else "Off") { open(Sub.NOTIFICATIONS) }
        Line()
        LinkRow("Calls", if (ui.calls) "On" else "Off") { open(Sub.CALLS) }
        Line()
        LinkRow("Find phone and watch", if (ui.findPhone == true) "On" else null) { open(Sub.FIND) }
        Line()
        LinkRow("Quick replies", if (ui.replying) "On" else "Off") { open(Sub.REPLIES) }
        Line()
        LinkRow("Send a message") { open(Sub.MESSAGE) }
    }
    Group("On the watch") {
        LinkRow("Apps on the watch") { open(Sub.APPS) }
        Line()
        LinkRow("Music player") { open(Sub.PLAYER) }
        Line()
        LinkRow("Alarms", ui.alarms?.alarms?.count { it?.on == true }?.let { if (it == 0) "None on" else "$it on" }) { open(Sub.ALARMS) }
        Line()
        LinkRow("Watch faces") { open(Sub.FACES) }
        Line()
        LinkRow("Weather", if (ui.weather) ui.placeName else null) { open(Sub.EXTRAS) }
        Line()
        LinkRow("Camera") { open(Sub.CAMERA) }
        Line()
        LinkRow("Notes", if (ui.notes.isEmpty()) null else "${ui.notes.size}") { open(Sub.NOTES) }
        Line()
        LinkRow("Contacts", if (ui.contacts.isEmpty()) null else "${ui.contacts.size}") { open(Sub.CONTACTS) }
    }
    Group("Settings") {
        LinkRow("Battery", ui.battery?.let { "$it%" }) { open(Sub.BATTERY) }
        Line()
        LinkRow("Health monitoring", if (ui.health) "On" else "Off") { open(Sub.HEALTH) }
        Line()
        LinkRow("Display", ui.display?.let { "${it.brightness}%" }) { open(Sub.DISPLAY) }
        Line()
        LinkRow("Time, units and language") { open(Sub.TIME) }
    }
    Group("About") {
        LinkRow("Connection log", note = "realme Watch 5" + (ui.firmware?.let { ", firmware $it" } ?: "")) { open(Sub.LOG) }
    }
    Hint("Use realme Link for watch firmware updates. Keep it closed while Watch Link is connected.")
}

@Composable
internal fun NotConnected(ui: Ui, to: String = "change these") { if (!ui.ready) Hint("Connect the watch to $to.") }

@Composable
private fun Display(ui: Ui, act: Actions, back: () -> Unit) = Page("Display", back) {
    NotConnected(ui)
    val now = ui.display
    val can = ui.ready && now != null
    var level by remember(now) { mutableFloatStateOf((now?.brightness ?: 60).toFloat()) }
    Group {
        Column(Modifier.padding(16.dp)) {
            Row { Text("Brightness", Modifier.weight(1f), fontSize = 16.sp); Text(if (now == null) "–" else "${level.toInt()}%", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Slider(level, { level = it }, Modifier.semantics { contentDescription = "Brightness" }, enabled = can, valueRange = 20f..100f, steps = 3,
                onValueChangeFinished = { if (now != null) act.display(now.copy(brightness = level.toInt())) })
        }
        Line()
        SwitchRow("Dim at night", now?.dimAtNight == true, now?.takeIf { it.dimAtNight }?.let { "${hour(it.from)} to ${hour(it.until)}" } ?: "Lowers the brightness between two times", can) {
            // The watch may hold no hours yet.
            if (now != null) act.display(if (it && now.from == now.until) now.copy(dimAtNight = true, from = 22 * 60, until = 7 * 60) else now.copy(dimAtNight = it))
        }
        if (now?.dimAtNight == true) {
            Line(); TimeRow("From", now.from, can) { act.display(now.copy(from = it)) }
            Line(); TimeRow("Until", now.until, can) { act.display(now.copy(until = it)) }
        }
        Line()
        SwitchRow("Raise to wake", ui.raise == true, if (ui.raise == null) "Not set from this phone yet" else null, ui.ready, act::raise)
    }
}

internal fun hour(m: Int) = String.format(Locale.ROOT, "%02d:%02d", m / 60, m % 60)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeRow(title: String, minutes: Int, enabled: Boolean, set: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    LinkRow(title, hour(minutes), enabled = enabled) { open = true }
    if (open) {
        val state = rememberTimePickerState(minutes / 60, minutes % 60, true)
        AlertDialog({ open = false }, { TextButton({ open = false; set(state.hour * 60 + state.minute) }) { Text("Set") } },
            dismissButton = { TextButton({ open = false }) { Text("Cancel") } }, text = { TimePicker(state) })
    }
}

@Composable
private fun Time(ui: Ui, act: Actions, back: () -> Unit) = Page("Time, units and language", back) {
    NotConnected(ui)
    Group {
        SwitchRow("Keep the time right", ui.keepTime, "Sets the watch from this phone at every connection", change = act::keepTime)
    }
    Quiet("Set the time now", Modifier.fillMaxWidth(), ui.ready, act::setTime)
    Group("Clock, units and language") {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Choice(listOf("24 hours", "12 hours"), if (ui.clock24) 0 else 1, ui.ready) { act.units(ui.metric, it == 0, ui.language) }
            Choice(listOf("Metric", "Imperial"), if (ui.metric) 0 else 1, ui.ready) { act.units(it == 0, ui.clock24, ui.language) }
            var open by remember { mutableStateOf(false) }
            val name = { code: String -> Locale.forLanguageTag(code).getDisplayName(Locale.getDefault()).replaceFirstChar { it.titlecase() } }
            Box {
                Quiet("Language: ${name(if (ui.language in Settings.LANGUAGES) ui.language else "en")}", Modifier.fillMaxWidth(), ui.ready) { open = true }
                DropdownMenu(open, { open = false }) {
                    for (code in Settings.LANGUAGES.keys.sortedBy(name)) DropdownMenuItem({ Text(name(code)) }, { open = false; act.units(ui.metric, ui.clock24, code) })
                }
            }
        }
    }
    Hint("The watch takes these three together. Changing one also sends the other two as shown here.")
}

@Composable
private fun Calls(ui: Ui, act: Actions, back: () -> Unit) = Page("Calls", back) {
    if (ui.calls && !ui.access) Problem("Android has not given Watch Link access to notifications, so calls cannot be seen.", "Open the setting", act::access)
    if (ui.calls && !ui.access) GreySwitch(act)
    Group {
        SwitchRow("Show incoming calls", ui.calls, "One alert per call, also for calls in chat apps", change = act::calls)
    }
    CallPairing(ui, act)
}

@Composable
private fun Message(ui: Ui, act: Actions, back: () -> Unit) = Page("Send a message", back) {
    NotConnected(ui, "send a message")
    var text by rememberSaveable { mutableStateOf("") }
    var sent by remember { mutableStateOf(false) }
    OutlinedTextField(text, { text = it.take(200); sent = false }, Modifier.fillMaxWidth(), label = { Text("Message") }, maxLines = 5)
    Main("Send to the watch", Modifier.fillMaxWidth(), ui.ready && text.isNotBlank()) { if (act.message(text.trim())) { text = ""; sent = true } }
    if (sent) Hint("Sent to the watch.")
}

@Composable
private fun Log(ui: Ui, act: Actions, back: () -> Unit) = Page("Connection log", back) {
    Quiet("Copy the log", Modifier.fillMaxWidth(), ui.log.isNotEmpty(), act::copyLog)
    Hint("Message text and notifications are never written here.")
    SelectionContainer { Text(ui.log.asReversed().joinToString("\n").ifEmpty { "Nothing yet" }, fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp) }
}

/** Android greys the switch out for apps that did not come from a store. */
@Composable
private fun GreySwitch(act: Actions) = Group("If the switch there is grey") {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Android blocks it for apps from outside the Play Store. Open App info, tap ⋮ at the top right, choose Allow restricted settings, then try the switch again.", lineHeight = 21.sp)
        Quiet("Open App info", Modifier.fillMaxWidth(), click = act::appInfo)
    }
}

private class PhoneApp(val id: String, val name: String, val icon: Drawable)

@Composable
private fun Notifications(ui: Ui, act: Actions, back: () -> Unit) {
    val packages = LocalContext.current.packageManager
    val own = LocalContext.current.packageName
    var search by rememberSaveable { mutableStateOf("") }
    val chosenFirst = remember { ui.apps }
    val apps by produceState<List<PhoneApp>?>(null) {
        value = withContext(Dispatchers.IO) {
            packages.queryIntentActivities(android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER), 0)
                .distinctBy { it.activityInfo.packageName }.filter { it.activityInfo.packageName != own }
                .map { PhoneApp(it.activityInfo.packageName, it.loadLabel(packages).toString(), it.loadIcon(packages)) }
                .sortedWith(compareBy({ it.id !in chosenFirst }, { it.name.lowercase() }))
        }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PageTitle("Notifications", back)
                if (ui.notifications && !ui.access) Problem("Android has not given Watch Link access to notifications.", "Open the setting", act::access)
                if (ui.notifications && !ui.access) GreySwitch(act)
                Group {
                    SwitchRow("Send notifications to the watch", ui.notifications, "Only from the apps you choose below", change = act::notifications)
                    Line()
                    SwitchRow("Only when the phone's screen is off", ui.onlyScreenOff, enabled = ui.notifications, change = act::onlyScreenOff)
                }
                Hint("Notifications go straight to the watch. Watch Link does not keep them.")
                OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text("Find an app") }, singleLine = true)
                Spacer(Modifier.height(4.dp))
            }
        }
        val shown = apps?.filter { it.name.contains(search.trim(), true) }
        if (shown == null) item { Hint("Loading your apps") }
        else if (shown.isEmpty()) item { Hint("No app with that name.") }
        else items(shown, { it.id }) { app ->
            Row(Modifier.fillMaxWidth().toggleable(app.id in ui.apps, enabled = ui.notifications, role = Role.Checkbox) { act.app(app.id, it) }.heightIn(min = 56.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Canvas(Modifier.size(36.dp)) { drawIntoCanvas { app.icon.setBounds(0, 0, size.width.toInt(), size.height.toInt()); app.icon.draw(it.nativeCanvas) } }
                Text(app.name, Modifier.weight(1f), fontSize = 16.sp)
                Checkbox(app.id in ui.apps, null, enabled = ui.notifications)
            }
        }
    }
}
