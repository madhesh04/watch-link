package com.madhesh.watchlink.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import com.madhesh.watchlink.health.DayTotal
import com.madhesh.watchlink.protocol.*
import com.madhesh.watchlink.protocol.Settings.Reminder
import java.text.NumberFormat
import java.time.*
import java.time.format.DateTimeFormatter

enum class Metric(val title: String, val kind: Health.Kind? = null, val unit: String = "", val about: String = "") {
    STEPS("Steps"), SLEEP("Sleep"),
    HEART("Heart rate", Health.Kind.HEART, " bpm"),
    OXYGEN("Blood oxygen", Health.Kind.OXYGEN, "%", "The watch measures this by itself or when you open SpO2 on it. Sit still for a good reading."),
    STRESS("Stress", Health.Kind.STRESS, "", "From 1 to 100, worked out by the watch. Lower is calmer."),
    HRV("Heart rate variability", Health.Kind.HRV, " ms", "The small differences in time between heartbeats."),
    NOISE("Loudness", Health.Kind.NOISE, " dB", "How loud it was around the watch. Turn on ambient volume on the watch to have it measured.")
}

internal val heartColor @Composable get() = if (isSystemInDarkTheme()) Color(0xFFFF7A6B) else Color(0xFFC8402F)
private val sleepColor @Composable get() = if (isSystemInDarkTheme()) Color(0xFF6F92EA) else Color(0xFF4F78D8)
private val awakeColor @Composable get() = if (isSystemInDarkTheme()) Color(0xFFF0A53A) else Color(0xFFC77700)

internal fun number(n: Int) = NumberFormat.getIntegerInstance().format(n)
private fun length(minutes: Int) = if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"
internal fun clock(seconds: Long) = Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()).let { hour(it.hour * 60 + it.minute) }
internal fun name(date: LocalDate) = when (date) {
    LocalDate.now() -> "Today"
    LocalDate.now().minusDays(1) -> "Yesterday"
    else -> date.format(DateTimeFormatter.ofPattern("EEE d MMM"))
}

@Composable
private fun Days(date: LocalDate, back: Int, to: (Int) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    IconButton({ to(back + 1) }) { Icon(Glyph.Back, "Day before") }
    Text(name(date), Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    IconButton({ to(back - 1) }, enabled = back > 0) { Icon(Glyph.Next, "Day after") }
}

@Composable
fun HealthCards(ui: Ui, act: Actions, history: (Metric, Int) -> Unit) {
    // Counted back from today, so the page moves on by itself at midnight.
    var back by rememberSaveable { mutableIntStateOf(0) }
    val date = LocalDate.now().minusDays(back.toLong())
    val day by produceState<HealthDay?>(null, date, ui.healthVersion) { value = act.day(date) }
    Days(date, back) { back = it }
    if (ui.syncProblem != null) Problem(ui.syncProblem)
    val d = day?.takeIf { it.date == date }
    if (d != null && d.empty) Hint(if (back == 0) "No readings for today yet." else "No readings were saved for this day.")
    if (d != null && !d.empty) {
        StepsCard(d, ui.goal) { history(Metric.STEPS, back) }
        if (d.sleep.isNotEmpty()) SleepCard(d) { history(Metric.SLEEP, back) }
        d.measures[Health.Kind.HEART]?.let { LineCard(Metric.HEART, it, back == 0) { history(Metric.HEART, back) } }
        val rest = listOf(Metric.OXYGEN, Metric.STRESS, Metric.HRV, Metric.NOISE).filter { d.measures[it.kind] != null }
        for (row in rest.chunked(2)) Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (m in row) Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                .clickable(onClickLabel = "See more") { history(m, back) }.padding(14.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Text(m.title, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                Text("${d.measures[m.kind]!!.last}${m.unit}", fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
    if (back == 0) {
        Quiet(if (ui.syncing) "Reading from the watch" else "Sync now", Modifier.fillMaxWidth(), ui.ready && !ui.syncing, act::sync)
        val last = Instant.ofEpochMilli(ui.lastSync).atZone(ZoneId.systemDefault())
        Hint(if (ui.lastSync == 0L) "Not synced yet." else "Last synced ${if (last.toLocalDate() == LocalDate.now()) "at" else name(last.toLocalDate()) + " at"} ${clock(ui.lastSync / 1000)}.")
    }
}

@Composable
private fun Card(title: String, value: String, side: String?, open: (() -> Unit)?, chart: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer).then(if (open == null) Modifier else Modifier.clickable(onClickLabel = "See more", onClick = open)).padding(16.dp)
) {
    Row {
        Text(title, Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
        if (side != null) Text(side, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
    }
    Text(value, Modifier.padding(bottom = 10.dp), fontSize = 32.sp, fontWeight = FontWeight.SemiBold)
    chart()
}

/** Reports which part of the width a finger is on. A tap picks; a sideways drag follows. */
private fun Modifier.pick(at: (Float) -> Unit) = this
    .pointerInput(Unit) { detectTapGestures { at((it.x / size.width).coerceIn(0f, 0.999f)) } }
    .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> at((change.position.x / size.width).coerceIn(0f, 0.999f)) } }

@Composable
internal fun Axis(vararg labels: String) = Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
    for (l in labels) Text(l, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
}

private fun DrawScope.bar(color: Color, left: Float, width: Float, top: Float, bottom: Float) {
    val r = CornerRadius(minOf(4.dp.toPx(), width / 2))
    drawPath(Path().apply { addRoundRect(RoundRect(left, top, left + width, bottom, r, r)) }, color)
}

@Composable
private fun StepsCard(d: HealthDay, goal: Int?, open: (() -> Unit)?) {
    var hour by remember(d.date) { mutableStateOf<Int?>(null) }
    val at = hour
    Card("Steps", number(d.steps), if (goal != null) "Goal ${number(goal)}" else null, open) {
        Text(if (at != null) "${hour(at * 60)} to ${hour(at * 60 + 60)}: ${number(d.stepsByHour[at])} steps"
            else "%.1f km, %s kcal".format(d.metres / 1000f, number(d.calories)), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
        val color = MaterialTheme.colorScheme.primary
        val base = MaterialTheme.colorScheme.outlineVariant
        val most = maxOf(1, d.stepsByHour.max())
        Canvas(Modifier.fillMaxWidth().padding(top = 8.dp).height(80.dp).pick { hour = (it * 24).toInt() }.semantics {
            contentDescription = "Steps by hour, most at ${hour(d.stepsByHour.indexOf(d.stepsByHour.max()) * 60)}"
        }) {
            val slot = size.width / 24
            for ((h, steps) in d.stepsByHour.withIndex()) if (steps > 0)
                bar(if (at == null || at == h) color else color.copy(alpha = 0.4f), h * slot + 1.dp.toPx(), slot - 2.dp.toPx(), size.height * (1 - steps / most.toFloat()).coerceAtMost(0.97f), size.height)
            drawLine(base, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        }
        Axis("00", "06", "12", "18", "24")
    }
}

@Composable
private fun SleepCard(d: HealthDay, open: (() -> Unit)?) {
    val start = d.sleep.first().time
    val end = d.sleep.maxOf { it.time + it.b * 60 }
    Card("Sleep", length(d.sleepMinutes), "${clock(start)} to ${clock(end)}", open) {
        val rows = listOf(Health.AWAKE to "Awake", Health.REM to "REM", Health.LIGHT to "Light", Health.DEEP to "Deep")
        val track = MaterialTheme.colorScheme.outlineVariant
        for ((stage, label) in rows) {
            val color = if (stage == Health.AWAKE) awakeColor else sleepColor
            Row(Modifier.padding(vertical = 3.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(label, Modifier.width(with(LocalDensity.current) { 14.sp.toDp() * 3.6f }), fontSize = 14.sp, maxLines = 1, softWrap = false)
                Canvas(Modifier.weight(1f).height(14.dp)) {
                    drawLine(track, Offset(0f, center.y), Offset(size.width, center.y), 1.dp.toPx())
                    val k = size.width / (end - start)
                    for (s in d.sleep) if (s.a == stage) drawRoundRect(color, Offset((s.time - start) * k, 0f), Size(maxOf(s.b * 60 * k - 1.dp.toPx(), 2.dp.toPx()), size.height), CornerRadius(3.dp.toPx()))
                }
                Text(length(d.sleep.filter { it.a == stage }.sumOf { it.b }), Modifier.width(with(LocalDensity.current) { 14.sp.toDp() * 6f }), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
        }
    }
}

private val Metric.color @Composable get() = when (this) { Metric.HEART -> heartColor; Metric.SLEEP -> sleepColor; else -> MaterialTheme.colorScheme.primary }

@Composable
private fun LineCard(metric: Metric, m: Measure, today: Boolean, open: (() -> Unit)?) {
    var picked by remember(m) { mutableStateOf<Pair<Int, Int>?>(null) }
    val at = picked
    Card(metric.title, "${at?.second ?: m.last}${metric.unit}", "${m.low} to ${m.high}", open) {
        Text(if (at != null) "About ${hour(at.first)}" else "${if (today) "Latest reading" else "Last reading of the day"}, ${hour(m.lastMinute)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
        val color = metric.color
        val base = MaterialTheme.colorScheme.outlineVariant
        val ring = MaterialTheme.colorScheme.surfaceContainer
        val low = m.line.minOf { it.second } - 5
        val high = m.line.maxOf { it.second } + 5
        Canvas(Modifier.fillMaxWidth().padding(top = 8.dp).height(if (open == null) 150.dp else 90.dp).pick { x -> picked = m.line.minBy { Math.abs(it.first - x * 1440) } }
            .semantics { contentDescription = "${metric.title} through the day, from ${m.low} to ${m.high}${metric.unit}" }) {
            fun point(p: Pair<Int, Int>) = Offset(p.first / 1440f * size.width, size.height * (high - p.second) / (high - low))
            drawLine(base, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            val path = Path()
            for ((i, p) in m.line.withIndex()) {
                val o = point(p)
                val before = i > 0 && p.first - m.line[i - 1].first <= GAP
                val after = i < m.line.lastIndex && m.line[i + 1].first - p.first <= GAP
                if (before) path.lineTo(o.x, o.y) else path.moveTo(o.x, o.y)
                if (!before && !after) drawCircle(color, 3.dp.toPx(), o)
            }
            drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (at != null) { drawCircle(ring, 7.dp.toPx(), point(at)); drawCircle(color, 5.dp.toPx(), point(at)) }
        }
        Axis("00", "06", "12", "18", "24")
    }
}

/** Longer silences, in minutes, are left open in the line. */
private const val GAP = 20

/** One kind of reading: a day in detail, or the last 7 or 30 days. */
@Composable
fun MetricPage(metric: Metric, startBack: Int, ui: Ui, act: Actions, back: () -> Unit) = Page(metric.title, back) {
    var span by rememberSaveable { mutableIntStateOf(0) }
    Choice(listOf("Day", "7 days", "30 days"), span) { span = it }
    if (span == 0) DayDetail(metric, startBack, ui, act) else History(metric, if (span == 1) 7 else 30, ui, act)
    if (metric.about.isNotEmpty()) Hint(metric.about)
    if (metric != Metric.STEPS) Hint("Shown as the watch reports it. Not medical advice.")
}

@Composable
internal fun Facts(vararg items: Pair<String, String>?) = Group {
    for ((i, item) in items.filterNotNull().withIndex()) {
        if (i > 0) Line()
        Row(Modifier.fillMaxWidth().padding(16.dp, 13.dp).semantics(mergeDescendants = true) {}) {
            Text(item.first, Modifier.weight(1f)); Text(item.second, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun DayDetail(metric: Metric, startBack: Int, ui: Ui, act: Actions) {
    var back by rememberSaveable { mutableIntStateOf(startBack) }
    val date = LocalDate.now().minusDays(back.toLong())
    val day by produceState<HealthDay?>(null, date, ui.healthVersion) { value = act.day(date) }
    Days(date, back) { back = it }
    val d = day?.takeIf { it.date == date } ?: return
    when (metric) {
        Metric.STEPS -> if (d.steps == 0) Hint("No steps were saved for this day.") else {
            StepsCard(d, ui.goal, null)
            Facts("Distance" to "%.2f km".format(d.metres / 1000f), "Calories" to "${number(d.calories)} kcal", ui.goal?.let { "Goal reached" to "${d.steps * 100 / it}%" },
                "Busiest hour" to d.stepsByHour.indexOf(d.stepsByHour.max()).let { "${hour(it * 60)} to ${hour(it * 60 + 60)}" })
        }
        Metric.SLEEP -> {
            val n = d.night
            if (n == null) Hint("No sleep was saved for this night. Wear the watch to bed, and let it sync in the morning.") else {
                SleepCard(d, null)
                val total = n.stages.values.sum()
                fun share(stage: Int) = n.stages[stage]?.let { "${length(it)}, ${Math.round(it * 100f / total)}%" } ?: "None"
                Facts("Deep" to share(Health.DEEP), "Light" to share(Health.LIGHT), "REM" to share(Health.REM), "Awake" to share(Health.AWAKE))
                Facts("Fell asleep" to clock(d.sleep.first { it.a != Health.AWAKE }.time), "Woke up" to clock(d.sleep.last { it.a != Health.AWAKE }.let { it.time + it.b * 60 }),
                    "Times awake in between" to "${n.wokeUp}", "Asleep while in bed" to "${n.asleep}%",
                    n.heartAverage?.let { "Average heart rate" to "$it bpm" }, n.heart?.let { "Lowest heart rate" to "${it.first} bpm" },
                    n.oxygen?.let { "Blood oxygen" to if (it.first == it.last) "${it.first}%" else "${it.first} to ${it.last}%" })
            }
        }
        else -> {
            val m = d.measures[metric.kind]
            if (m == null) Hint("No readings were saved for this day.") else {
                LineCard(metric, m, back == 0, null)
                Facts("Average" to "${m.average}${metric.unit}", "Lowest" to "${m.low}${metric.unit}", "Highest" to "${m.high}${metric.unit}", "Readings" to "${m.count}")
            }
        }
    }
}

@Composable
private fun History(metric: Metric, count: Int, ui: Ui, act: Actions) {
    val loaded by produceState<List<DayTotal>?>(null, count, ui.healthVersion) { value = act.totals(count) }
    val days = loaded?.takeIf { it.size == count } ?: return
    val kind = metric.kind
    fun has(t: DayTotal) = when (metric) { Metric.STEPS -> t.steps > 0; Metric.SLEEP -> t.sleepMinutes > 0; else -> t.ranges[kind] != null }
    fun text(t: DayTotal) = when (metric) { Metric.STEPS -> number(t.steps); Metric.SLEEP -> length(t.sleepMinutes); else -> t.ranges[kind]?.let { "${it.first} to ${it.last}, average ${t.averages[kind]}" } ?: "–" }
    val used = days.filter(::has)
    if (used.isEmpty()) return Hint("Nothing saved for these days yet.")
    Group {
        Column(Modifier.padding(16.dp)) {
            Text(when (metric) {
                Metric.STEPS -> "${number(used.sumOf { it.steps } / used.size)} a day"
                Metric.SLEEP -> "${length(used.sumOf { it.sleepMinutes } / used.size)} a night"
                else -> "${used.minOf { it.ranges[kind]!!.first }} to ${used.maxOf { it.ranges[kind]!!.last }}${metric.unit}"
            }, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
            Text(if (kind != null) "Lowest and highest" else "Average of ${used.size} ${if (used.size == 1) "day" else "days"} with readings", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
            val color = metric.color
            val base = MaterialTheme.colorScheme.outlineVariant
            val goal = ui.goal.takeIf { metric == Metric.STEPS }
            Canvas(Modifier.fillMaxWidth().padding(top = 12.dp).height(120.dp).semantics { contentDescription = "Chart of the days listed below" }) {
                val slot = size.width / days.size
                val wide = minOf(slot * 0.7f, 28.dp.toPx())
                val low = if (kind != null) used.minOf { it.ranges[kind]!!.first } - 10 else 0
                val high = when (metric) { Metric.STEPS -> maxOf(used.maxOf { it.steps }, goal ?: 0); Metric.SLEEP -> used.maxOf { it.sleepMinutes }; else -> used.maxOf { it.ranges[kind]!!.last } }
                fun y(v: Int) = size.height * (high - v) / (high - low).coerceAtLeast(1)
                for ((i, t) in days.withIndex()) if (has(t)) {
                    val (from, to) = when (metric) { Metric.STEPS -> 0 to t.steps; Metric.SLEEP -> 0 to t.sleepMinutes; else -> t.ranges[kind]!!.let { it.first to it.last } }
                    bar(color, i * slot + (slot - wide) / 2, wide, minOf(y(to), y(from) - 3.dp.toPx()), y(from))
                }
                if (goal != null) drawLine(base, Offset(0f, y(goal)), Offset(size.width, y(goal)), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))
                drawLine(base, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            }
            Axis(days.first().date.format(DateTimeFormatter.ofPattern("d MMM")), name(days.last().date))
            if (goal != null) Text("Dashed line: your goal of ${number(goal)}", Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        }
    }
    Group {
        for ((i, t) in days.asReversed().withIndex()) {
            if (i > 0) Line()
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).semantics(mergeDescendants = true) {}) {
                Text(name(t.date), Modifier.weight(1f))
                Text(if (has(t)) text(t) else "No readings", color = if (has(t)) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private const val UNSET = "Not set from this phone yet"

@Composable
fun HealthSettings(ui: Ui, act: Actions, connect: () -> Unit, back: () -> Unit) = Page("Health monitoring", back) {
    Group {
        SwitchRow("Sync health", ui.health, "About every half hour while connected, and before midnight", change = act::health)
    }
    if (ui.health && !ui.stay) Hint("Turn on Stay connected on Today, or readings only sync while the app is open. The watch hands over the current day only, so days without a sync are lost.")
    NotConnected(ui)
    Group("Step goal") {
        var goal by remember(ui.goal) { mutableFloatStateOf((ui.goal ?: 8000).toFloat()) }
        Column(Modifier.padding(16.dp)) {
            Row { Text(if (ui.goal == null) UNSET else "Steps a day", Modifier.weight(1f)); Text(number(goal.toInt()), fontWeight = FontWeight.SemiBold) }
            Slider(goal, { goal = Math.round(it / 500) * 500f }, Modifier.semantics { contentDescription = "Step goal" }, enabled = ui.ready, valueRange = 2000f..20000f, onValueChangeFinished = { act.goal(goal.toInt()) })
        }
    }
    Group("Heart rate") {
        var age by rememberSaveable { mutableStateOf(ui.age?.toString() ?: "") }
        val years = age.toIntOrNull()?.takeIf { it in 10..100 }
        SwitchRow("Measure through the day", ui.measureHeart == true, if (ui.measureHeart == null) UNSET else "Uses more of the watch's battery", ui.ready && years != null) { act.measureHeart(it, years!!) }
        OutlinedTextField(age, { age = it.filter(Char::isDigit).take(3) }, Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), label = { Text("Your age") }, singleLine = true,
            supportingText = { Text("The watch needs it for its heart-rate zones. Fill it in first.") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        if (ui.measureHeart != null && years != null && years != ui.age) Quiet("Save the new age", Modifier.fillMaxWidth().padding(16.dp), ui.ready) { act.measureHeart(ui.measureHeart, years) }
    }
    ReminderGroup("Move reminder", ui.move, Reminder(false, 60, 9 * 60, 21 * 60), ui.ready, act::move)
    ReminderGroup("Drink reminder", ui.drink, Reminder(false, 90, 9 * 60, 21 * 60), ui.ready, act::drink)
    Hint("Reminders pause from 12:00 to 14:00. Watch Link cannot switch blood oxygen or stress measuring on or off.")
    Group("Your data") {
        if (ui.connect != null) { LinkRow("Health Connect", if (ui.connect.on) "On" else "Off", "Share readings with other apps", open = connect); Line() }
        LinkRow("Export readings as CSV", note = "Opens in any spreadsheet app", open = act::exportHealth)
        Line()
        var ask by remember { mutableStateOf(false) }
        LinkRow("Delete health data from this phone") { ask = true }
        if (ask) AlertDialog({ ask = false }, { TextButton({ ask = false; act.deleteHealth() }) { Text("Delete") } }, dismissButton = { TextButton({ ask = false }) { Text("Keep") } },
            title = { Text("Delete all readings and workouts?") }, text = { Text("This cannot be undone. Export what you want to keep first. The watch is not changed." + if (ui.connect?.on == true) " Copies in Health Connect stay there until you delete them in it." else "") })
    }
    Hint("Numbers are shown as the watch reports them. They are not medical advice.")
}

@Composable
private fun ReminderGroup(title: String, set: Reminder?, start: Reminder, ready: Boolean, save: (Reminder) -> Unit) = Group(title) {
    val now = set ?: start
    SwitchRow("Remind me", now.on, if (set == null) UNSET else null, ready) { save(now.copy(on = it)) }
    if (now.on) {
        val every = listOf(30, 60, 90, 120)
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("Every", Modifier.padding(bottom = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            Choice(every.map { "$it min" }, every.indexOf(now.every), ready) { save(now.copy(every = every[it])) }
        }
        TimeRow("From", now.from, ready) { save(now.copy(from = it)) }
        Line()
        TimeRow("Until", now.until, ready) { save(now.copy(until = it)) }
    }
}
