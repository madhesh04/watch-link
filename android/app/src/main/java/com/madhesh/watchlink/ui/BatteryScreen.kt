package com.madhesh.watchlink.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import com.madhesh.watchlink.protocol.*
import java.time.*
import java.time.format.DateTimeFormatter

/** Longer silences are left open in the line. */
private const val SILENCE = 3 * 3600L

@Composable
fun BatteryPage(ui: Ui, act: Actions, back: () -> Unit) = Page("Battery", back) {
    var span by rememberSaveable { mutableIntStateOf(1) }
    val days = listOf(1, 7, 30)[span]
    Choice(listOf("Day", "7 days", "30 days"), span) { span = it }
    val now = System.currentTimeMillis() / 1000
    val loaded by produceState<List<BatteryReading>?>(null, ui.batteryVersion) { value = act.batteryReadings(30) }
    val all = loaded ?: return@Page
    val shown = all.filter { it.time >= now - days * 86_400L }
    val last = all.lastOrNull()
    if (last == null) Hint("No battery readings yet. Watch Link saves one about every half hour while the watch is connected.")
    else {
        Group {
            Column(Modifier.padding(16.dp)) {
                Text("${ui.battery ?: last.level}%", fontSize = 32.sp, fontWeight = FontWeight.SemiBold)
                Text(if (ui.battery != null) "Now" else "At ${moment(last.time)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp)
                val color = MaterialTheme.colorScheme.primary; val base = MaterialTheme.colorScheme.outlineVariant
                Canvas(Modifier.fillMaxWidth().padding(top = 12.dp).height(150.dp).semantics {
                    contentDescription = if (shown.isEmpty()) "No readings in this time" else "Battery from ${shown.minOf { it.level }} to ${shown.maxOf { it.level }}% in this time"
                }) {
                    for (p in listOf(0, 50, 100)) (size.height * (100 - p) / 100).let { y -> drawLine(base, Offset(0f, y), Offset(size.width, y), 1.dp.toPx()) }
                    fun at(r: BatteryReading) = Offset((r.time - now + days * 86_400L) / (days * 86_400f) * size.width, size.height * (100 - r.level) / 100)
                    val path = Path()
                    for ((i, r) in shown.withIndex()) {
                        val o = at(r)
                        val joined = i > 0 && r.time - shown[i - 1].time <= SILENCE
                        if (joined) path.lineTo(o.x, o.y) else path.moveTo(o.x, o.y)
                        if (!joined && (i == shown.lastIndex || shown[i + 1].time - r.time > SILENCE)) drawCircle(color, 3.dp.toPx(), o)
                    }
                    drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                Axis(moment(now - days * 86_400L), "Now")
                Text("Lines at 0, 50 and 100%. Gaps are times without a connection.", Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            }
        }
        val use = BatteryHistory.perDay(all.filter { it.time >= now - 14 * 86_400L })
        val charge = BatteryHistory.lastCharge(all)
        if (use != null || charge != null) Facts(
            use?.let { "Used in a day" to "about ${maxOf(1, Math.round(it))}%" },
            use?.let { "Should last" to ((ui.battery ?: last.level) / it).let { d -> if (d < 1.5) "about ${maxOf(1, Math.round(d * 24))} hours" else "about ${Math.round(d)} days" } },
            charge?.let { "Last charged" to "${moment(it.time)}, to ${it.level}%" })
        if (use == null) Hint("How long it lasts appears after about half a day of readings.")
        else Hint("Worked out from the last 14 days. It changes with how you use the watch.")
    }
    if (!ui.stay) Hint("Turn on Stay connected on Today to save readings all day.")
}

private fun moment(seconds: Long) = Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault()).let {
    (if (it.toLocalDate() == LocalDate.now()) "" else it.format(DateTimeFormatter.ofPattern("d MMM")) + ", ") + hour(it.hour * 60 + it.minute)
}

/** Sharing with other health apps through Android's own store. */
@Composable
fun ConnectPage(ui: Ui, act: Actions, back: () -> Unit) = Page("Health Connect", back) {
    val c = ui.connect
    if (c == null) { Hint("Health Connect needs Android 14 or later."); return@Page }
    if (c.on && c.problem != null) Problem(c.problem, "Open Health Connect", act::openConnect)
    Group {
        SwitchRow("Share with Health Connect", c.on, "Other apps that you allow there can then use your watch's readings", change = act::shareHealth)
    }
    if (c.on && !ui.health) Hint("Turn on Sync health under Health monitoring, or there is nothing new to share.")
    if (c.on) {
        Facts(*com.madhesh.watchlink.health.Shared.entries.map { it.label to if (it in c.given) "Shared" else "Not allowed" }.toTypedArray())
        Hint(when { c.busy -> "Copying now."; c.at == 0L -> "Nothing copied yet."; else -> "Last copied at ${moment(c.at / 1000)}." })
        if (c.given.size < com.madhesh.watchlink.health.Shared.entries.size) Quiet("Choose what to share", Modifier.fillMaxWidth(), click = act::openConnect)
    }
    if (!(c.on && c.problem != null)) Quiet("Open Health Connect", Modifier.fillMaxWidth(), click = act::openConnect)
    Group("What happens with your data") {
        Text("Health Connect is part of Android and keeps the readings on this phone. Watch Link copies the last 30 days once, then new readings after every sync. It only writes, and never reads what other apps put there.\n\n" +
            "Turning this off stops the copying. What is already there stays until you delete it in Health Connect.", Modifier.padding(16.dp), lineHeight = 21.sp)
    }
    Hint("Stress, loudness, heart rate variability, calories and routes are not shared: either Health Connect has no place for them, or it is not certain that the watch means the same thing.")
}
