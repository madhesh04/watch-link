package com.madhesh.watchlink.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.madhesh.watchlink.health.WorkoutDetail
import com.madhesh.watchlink.protocol.*
import java.time.*
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.*

private fun date(w: Workout) = Instant.ofEpochSecond(w.start).atZone(ZoneId.systemDefault()).toLocalDate()
private fun km(metres: Int) = String.format(Locale.getDefault(), "%.2f km", metres / 1000f)
private fun time(s: Int) = if (s >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) else String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)

fun sportName(sport: Int, names: Map<Int, String>) = names[sport] ?: Recording.SPORTS[sport] ?: if (sport == Workout.OUTDOOR_WALK) "Outdoor walk" else "Workout"

@Composable
fun Workouts(ui: Ui, act: Actions, open: (Long) -> Unit, record: () -> Unit, detection: () -> Unit) = Page("Workouts") {
    Main(if (ui.recording) "Back to your recording" else "Record a workout", Modifier.fillMaxWidth(), click = record)
    if (!ui.health) Group {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Workouts come from the watch together with your health readings.", lineHeight = 21.sp)
            Main("Turn on health sync", Modifier.fillMaxWidth()) { act.health(true) }
        }
    }
    val loaded by produceState<List<Workout>?>(null, ui.healthVersion) { value = act.workouts() }
    val all = loaded
    if (all != null && all.isEmpty()) Hint("No workouts yet. Record one here with this phone's GPS, or on the watch and then sync.")
    if (!all.isNullOrEmpty()) {
        val week = all.filter { date(it) > LocalDate.now().minusDays(7) }
        if (week.isNotEmpty()) Group("Last 7 days") {
            Column(Modifier.padding(16.dp)) { Stats(listOf("Workouts" to "${week.size}", "Distance" to km(week.sumOf { it.metres }), "Time" to time(week.sumOf { it.active }))) }
        }
        val latest = all.first()
        val detail by produceState<WorkoutDetail?>(null, latest, ui.healthVersion) { value = act.workout(latest) }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClickLabel = "See this workout") { open(latest.start) }) {
            detail?.route?.let { RouteLine(it, 170.dp) }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row {
                    Text(sportName(latest.sport, ui.sports), Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                    Text("${name(date(latest))}, ${clock(latest.start)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Stats(headline(latest))
            }
        }
        if (all.size > 1) Group("Earlier") {
            for ((i, w) in all.drop(1).withIndex()) {
                if (i > 0) Line()
                LinkRow(sportName(w.sport, ui.sports) + if (w.metres > 0) ", ${km(w.metres)}" else "", name(date(w)), time(w.active)) { open(w.start) }
            }
        }
    }
    if (ui.syncProblem != null) Problem(ui.syncProblem)
    if (ui.health) NotConnected(ui, "sync")
    if (ui.health) Quiet(if (ui.syncing) "Reading from the watch" else "Sync now", Modifier.fillMaxWidth(), ui.ready && !ui.syncing, act::sync)
    Group { LinkRow("Automatic detection", note = "Workouts the watch starts by itself", open = detection) }
}

private fun headline(w: Workout) = listOfNotNull(if (w.metres > 0) "Distance" to km(w.metres) else null, "Time" to time(w.active),
    w.secondsPerKm?.let { "Pace per km" to time(it) })

@Composable
private fun Stats(items: List<Pair<String, String>>) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    for (row in items.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((label, value) in row) Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            Text(value, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** The route as a line, north up. A ring marks the start, a dot the end. */
@Composable
private fun RouteLine(route: Route, height: Dp) {
    val color = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onSurface
    val back = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(Modifier.fillMaxWidth().height(height).background(back).semantics { contentDescription = "Your route, drawn with north at the top" }) {
        val p = route.points
        val west = p.minOf { it.lon }; val east = p.maxOf { it.lon }
        val south = p.minOf { it.lat }; val north = p.maxOf { it.lat }
        // A degree of longitude is shorter away from the equator.
        val narrow = cos(Math.toRadians((south + north) / 2)).coerceAtLeast(0.01)
        val pad = 22.dp.toPx()
        // At least about 50 metres across, so standing still does not fill the picture with noise.
        val scale = min((size.width - 2 * pad) / max((east - west) * narrow, 0.00045), (size.height - 2 * pad) / max(north - south, 0.00045))
        fun at(q: Route.Point) = Offset((center.x + (q.lon - (west + east) / 2) * narrow * scale).toFloat(), (center.y - (q.lat - (south + north) / 2) * scale).toFloat())
        val path = Path()
        for ((i, q) in p.withIndex()) at(q).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) }
        drawPath(path, color, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(back, 7.dp.toPx(), at(p.last())); drawCircle(ink, 5.dp.toPx(), at(p.last()))
        drawCircle(back, 9.dp.toPx(), at(p.first())); drawCircle(ink, 7.dp.toPx(), at(p.first()), style = Stroke(3.dp.toPx()))
    }
}

@Composable
fun WorkoutPage(start: Long, ui: Ui, act: Actions, back: () -> Unit) {
    val loaded by produceState<Pair<Workout, WorkoutDetail>?>(null, start, ui.healthVersion) { value = act.workouts().firstOrNull { it.start == start }?.let { it to act.workout(it) } }
    val (w, detail) = loaded ?: return Page("Workout", back) {}
    var naming by rememberSaveable { mutableStateOf(false) }
    Page(sportName(w.sport, ui.sports), back) {
        Text("${name(date(w))}, ${clock(w.start)} to ${clock(w.start + w.seconds)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (detail.route != null) {
            Column(Modifier.clip(RoundedCornerShape(16.dp))) { RouteLine(detail.route, 260.dp) }
            Hint("The ring is the start and the dot is the end. North is at the top.")
        } else Hint(if (w.sport < 0) "There was no GPS signal to draw a route from." else "The watch gave no route for this workout.")
        Group {
            Column(Modifier.padding(16.dp)) {
                Stats(headline(w) + listOfNotNull(if (w.steps > 0) "Steps" to number(w.steps) else null, if (w.calories > 0) "Calories" to "${number(w.calories)} kcal" else null,
                    if (w.seconds > w.active + 5) "With pauses" to time(w.seconds) else null))
            }
        }
        // The phone has no heart rate of its own; it uses what the watch measured meanwhile.
        val beats = detail.heart.map { it.a }
        val heart = if (w.heartAverage > 0) Triple(w.heartAverage, w.heartMax, w.heartMin) else if (beats.isNotEmpty()) Triple(beats.average().roundToInt(), beats.max(), beats.min()) else null
        if (heart == null && w.sport < 0) Hint("Heart rate appears here after the next sync, if the watch measured it during the workout.")
        if (heart != null) Group("Heart rate") {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Stats(listOf("Average" to "${heart.first} bpm", "Highest" to "${heart.second} bpm", "Lowest" to "${heart.third} bpm"))
                if (detail.heart.size > 1) {
                    val color = heartColor
                    val base = MaterialTheme.colorScheme.outlineVariant
                    val low = detail.heart.minOf { it.a } - 5; val high = detail.heart.maxOf { it.a } + 5
                    Canvas(Modifier.fillMaxWidth().height(90.dp).semantics { contentDescription = "Heart rate during the workout" }) {
                        val path = Path()
                        for ((i, r) in detail.heart.withIndex()) {
                            val x = (r.time - w.start) / w.seconds.toFloat() * size.width
                            val y = size.height * (high - r.a) / (high - low)
                            if (i == 0 || r.time - detail.heart[i - 1].time > 180) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                        drawLine(base, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
                    }
                    Axis("0:00", time(w.seconds))
                }
            }
        }
        if (detail.route != null) {
            Main("Export route (GPX)", Modifier.fillMaxWidth()) { act.exportRoute(w) }
            Hint("Opens in OsmAnd and most sports apps. The file shows exactly where you went, so share it with care. The time of each point is an estimate.")
        }
        if (w.sport < 0) {
            var ask by remember { mutableStateOf(false) }
            Quiet("Delete this workout", Modifier.fillMaxWidth()) { ask = true }
            if (ask) AlertDialog({ ask = false }, { TextButton({ ask = false; act.deleteWorkout(w); back() }) { Text("Delete") } }, dismissButton = { TextButton({ ask = false }) { Text("Keep") } }, title = { Text("Delete this workout?") }, text = { Text("This cannot be undone.") })
        } else Group { LinkRow("Name of this sport", sportName(w.sport, ui.sports), "Used for every workout of this kind. The watch calls it number ${w.sport}.") { naming = true } }
    }
    if (naming) {
        var text by rememberSaveable { mutableStateOf(ui.sports[w.sport] ?: "") }
        AlertDialog({ naming = false }, { TextButton({ naming = false; act.nameSport(w.sport, text.trim()) }) { Text("Save") } },
            dismissButton = { TextButton({ naming = false }) { Text("Cancel") } }, title = { Text("Name this sport") },
            text = { OutlinedTextField(text, { text = it.take(30) }, singleLine = true, label = { Text("For example, Cycling") }) })
    }
}

@Composable
fun DetectionPage(ui: Ui, act: Actions, back: () -> Unit) = Page("Automatic detection", back) {
    NotConnected(ui)
    val now = ui.detection
    if (ui.ready && now == null) Hint("The watch has not said what is switched on.")
    fun rows(vararg items: Pair<Int, String>): @Composable ColumnScope.() -> Unit = {
        for ((i, item) in items.withIndex()) {
            if (i > 0) Line()
            SwitchRow(item.second, now?.isOn(item.first) == true, enabled = ui.ready && now != null) { act.detect(item.first, it) }
        }
    }
    Group("Start a workout by itself for", rows(Detection.WALKING to "Walking", Detection.RUNNING to "Running", Detection.CYCLING to "Cycling",
        Detection.ELLIPTICAL to "Elliptical", Detection.ROWING to "Rowing machine"))
    Group("During a workout", rows(Detection.PAUSE to "Pause when you stop", Detection.END to "End when you are done"))
    Hint("These are read from the watch, so changes made there show up here at the next connection.")
}

/** Records with the phone's GPS, also with the screen off. */
@Composable
fun RecordPage(ui: Ui, act: Actions, back: () -> Unit, done: (Long) -> Unit) = Page("Record a workout", back) {
    var now by remember { mutableStateOf(act.recording()) }
    LaunchedEffect(ui.recording, ui.paused) { while (true) { now = act.recording(); delay(1000) } }
    var sport by rememberSaveable { mutableIntStateOf(-1) }
    var ending by rememberSaveable { mutableStateOf(false) }
    val r = now
    if (r == null) {
        val sports = Recording.SPORTS.keys.toList()
        Choice(Recording.SPORTS.values.toList(), sports.indexOf(sport)) { sport = sports[it] }
        Main("Start", Modifier.fillMaxWidth()) { act.record(sport); now = act.recording() }
        Group { SwitchRow("Tell me every kilometre", ui.kmBuzz, "Sends the time and pace to the watch, which makes it vibrate", change = act::kmBuzz) }
        Hint("Uses this phone's GPS, so take the phone with you. It keeps going with the screen off. For heart rate, wear the watch with Measure through the day turned on under Health monitoring.")
        return@Page
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.Black).padding(24.dp)) {
        Text(sportName(r.sport, ui.sports) + if (r.paused) ", paused" else if (!r.fix) ", waiting for GPS" else "", Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = if (r.paused || !r.fix) WatchGrey else WatchTeal)
        Text(time(r.seconds), color = Color.White, fontSize = 68.sp, fontWeight = FontWeight.Bold, lineHeight = 78.sp)
        Row(Modifier.padding(top = 8.dp)) {
            for ((label, value) in listOf("Distance" to km(r.metres), "Pace per km" to if (r.metres < 100) "–" else time((r.seconds * 1000L / r.metres).toInt()))) Column(Modifier.weight(1f)) {
                Text(label, color = WatchGrey, fontSize = 14.sp); Text(value, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
    r.route?.let { Column(Modifier.clip(RoundedCornerShape(16.dp))) { RouteLine(it, 200.dp) } }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Quiet(if (r.paused) "Go on" else "Pause", Modifier.weight(1f)) { act.pauseRecording(); now = act.recording() }
        Main("Finish", Modifier.weight(1f)) { ending = true }
    }
    if (ending) AlertDialog({ ending = false }, { TextButton({ ending = false; act.stopRecording(true)?.let(done) }) { Text("Save") } },
        dismissButton = { Row { TextButton({ ending = false; act.stopRecording(false); now = null }) { Text("Throw away") }; TextButton({ ending = false }) { Text("Go on") } } },
        title = { Text("Finish this workout?") }, text = { Text("${km(r.metres)} in ${time(r.seconds)}") })
}
