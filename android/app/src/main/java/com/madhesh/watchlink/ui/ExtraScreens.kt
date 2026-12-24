package com.madhesh.watchlink.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import com.madhesh.watchlink.protocol.*
import java.time.*
import java.time.format.TextStyle
import java.util.Locale

private fun days(mask: Int) = when (mask) {
    0 -> "Once"; 0x7F -> "Every day"; 0x1F -> "Weekdays"; 0x60 -> "Weekends"
    else -> DayOfWeek.entries.filter { mask shr it.ordinal and 1 == 1 }.joinToString(" ") { it.getDisplayName(TextStyle.SHORT, Locale.getDefault()) }
}

@Composable
private fun Field(value: String, label: String, maxBytes: Int, change: (String) -> Unit) =
    OutlinedTextField(value, { change(Messages.fit(it.replace('\n', ' '), maxBytes)) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(label) })

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlarmsPage(ui: Ui, act: Actions, back: () -> Unit) {
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    val table = ui.alarms
    val slot = editing
    if (slot != null && table != null && slot < table.alarms.size) return AlarmEditor(table.alarms[slot], ui.ready, { editing = null },
        { act.alarm(slot, it); editing = null })
    Page("Alarms", back) {
        NotConnected(ui, "change its alarms")
        if (ui.ready && table == null) Hint("The watch has not sent its alarms yet.")
        val set = table?.alarms.orEmpty().withIndex().filter { it.value != null }
        if (table != null && set.isEmpty()) Hint("No alarms on the watch.")
        if (set.isNotEmpty()) Group {
            for ((i, item) in set.withIndex()) {
                val a = item.value!!
                if (i > 0) Line()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { LinkRow(hour(a.minutes), note = listOf(a.name, days(a.days)).filter { it.isNotEmpty() }.joinToString(", "), enabled = ui.ready) { editing = item.index } }
                    Switch(a.on, { act.alarm(item.index, a.copy(on = it)) }, Modifier.padding(end = 16.dp).semantics { contentDescription = "Alarm at ${hour(a.minutes)}" }, enabled = ui.ready)
                }
            }
        }
        if (table != null) Main("Add an alarm", Modifier.fillMaxWidth(), ui.ready && table.free >= 0) { editing = table.free }
        if (table != null && table.free < 0) Hint("The watch has no room for more alarms.")
        Hint("These ring on the watch itself, also without the phone.")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlarmEditor(old: Alarm?, ready: Boolean, back: () -> Unit, save: (Alarm?) -> Unit) = Page(if (old == null) "New alarm" else "Edit alarm", back) {
    androidx.activity.compose.BackHandler(onBack = back)
    val time = rememberTimePickerState((old?.minutes ?: 420) / 60, (old?.minutes ?: 420) % 60, true)
    var repeat by rememberSaveable { mutableIntStateOf(old?.days ?: 0) }
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    Box(Modifier.fillMaxWidth(), Alignment.Center) { TimeInput(time) }
    Group("Repeat") {
        Row(Modifier.padding(8.dp)) {
            for (d in DayOfWeek.entries) {
                val on = repeat shr d.ordinal and 1 == 1
                Surface(Modifier.weight(1f).padding(2.dp).toggleable(on, role = Role.Checkbox) { repeat = repeat xor (1 shl d.ordinal) }
                    .semantics { contentDescription = d.getDisplayName(TextStyle.FULL, Locale.getDefault()) },
                    shape = androidx.compose.foundation.shape.CircleShape, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest) {
                    Text(d.getDisplayName(TextStyle.NARROW, Locale.getDefault()), Modifier.padding(vertical = 13.dp).clearAndSetSemantics {}, textAlign = TextAlign.Center)
                }
            }
        }
    }
    Hint(if (repeat == 0) "Rings once." else days(repeat))
    Field(name, "Name (optional)", 24) { name = it }
    Main("Save", Modifier.fillMaxWidth(), ready) { save(Alarm(true, time.hour * 60 + time.minute, repeat, name.trim())) }
    if (old != null) Quiet("Delete this alarm", Modifier.fillMaxWidth(), ready) { save(null) }
}

@Composable
fun RepliesPage(ui: Ui, act: Actions, back: () -> Unit) = Page("Quick replies", back) {
    NotConnected(ui)
    if (ui.replying && !ui.access) Problem("Android has not given Watch Link access to notifications, so messages cannot be answered.", "Open the setting", act::access)
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    Group {
        SwitchRow("Reply from the watch", ui.replying, "Tapping a reply on the watch sends it at once, through the app the message came from", ui.ready, act::replying)
    }
    if (ui.replying) {
        Group("Replies") {
            for ((i, text) in ui.replies.withIndex()) { if (i > 0) Line(); LinkRow(text, enabled = ui.ready) { editing = i } }
        }
        if (ui.replies.size < Extras.REPLIES_MAX) Quiet("Add a reply", Modifier.fillMaxWidth(), ui.ready) { editing = ui.replies.size }
    }
    Hint("Works for messages that Watch Link passed on, in apps that offer a reply in their notification. This list replaces the one on the watch.")
    val at = editing
    if (at != null) {
        var text by rememberSaveable { mutableStateOf(ui.replies.getOrNull(at).orEmpty()) }
        fun save(to: List<String>) { editing = null; act.replies(to) }
        AlertDialog({ editing = null }, { TextButton({ save(if (at < ui.replies.size) ui.replies.toMutableList().also { it[at] = text.trim() } else ui.replies + text.trim()) }, enabled = text.isNotBlank() && ui.ready) { Text("Save") } },
            dismissButton = { Row {
                if (at < ui.replies.size && ui.replies.size > 1) TextButton({ save(ui.replies.filterIndexed { i, _ -> i != at }) }) { Text("Delete") }
                TextButton({ editing = null }) { Text("Cancel") }
            } }, title = { Text(if (at < ui.replies.size) "Edit reply" else "New reply") }, text = { Field(text, "Reply", Extras.REPLY_BYTES) { text = it } })
    }
}

@Composable
fun ContactsPage(ui: Ui, act: Actions, back: () -> Unit) = Page("Contacts", back) {
    NotConnected(ui)
    var remove by rememberSaveable { mutableStateOf<Int?>(null) }
    val room = ui.contactRoom ?: 0
    if (ui.contactsTaken == false) Problem("The watch did not take the contacts.", "Send them again") { act.contacts(ui.contacts) }
    if (ui.contacts.isEmpty()) Hint("Add the people you want to call from the watch.")
    else Group {
        for ((i, c) in ui.contacts.withIndex()) { if (i > 0) Line(); LinkRow(c.name, note = c.number, enabled = ui.ready) { remove = i } }
    }
    Main("Add from your contacts", Modifier.fillMaxWidth(), ui.ready && ui.contacts.size < room, act::pickContact)
    Quiet("Add the people I call most", Modifier.fillMaxWidth(), ui.ready && ui.contacts.size < room, act::fillContacts)
    if (ui.ready && room == 0) Hint("The watch has not said how many contacts it can hold.")
    else if (ui.ready && ui.contacts.size >= room) Hint("The watch holds up to $room contacts.")
    Hint("The watch shows a caller's name only for people in this list. The list replaces the one on the watch, which cannot be read. Calling needs the pairing under Calls.")
    val at = remove
    if (at != null && at < ui.contacts.size) AlertDialog({ remove = null }, { TextButton({ remove = null; act.contacts(ui.contacts.filterIndexed { i, _ -> i != at }) }, enabled = ui.ready) { Text("Remove") } },
        dismissButton = { TextButton({ remove = null }) { Text("Cancel") } }, title = { Text("Remove ${ui.contacts[at].name}?") }, text = { Text("Only from the watch. Your phone's contacts stay as they are.") })
}

@Composable
fun FacesPage(ui: Ui, act: Actions, photo: () -> Unit, back: () -> Unit) = Page("Watch faces", back) {
    LaunchedEffect(ui.ready) { act.askFaces() }
    NotConnected(ui, "change its face")
    val list = ui.faces
    val free = ui.ready && !ui.busy
    var tapped by rememberSaveable { mutableStateOf<String?>(null) }
    var delete by rememberSaveable { mutableStateOf<String?>(null) }
    fun label(name: String) = name.removeSuffix(".iwf").replace('_', ' ')
    if (ui.problem != null) Problem(ui.problem)
    if (ui.ready && list == null) Hint("The watch has not sent its list of faces yet.")
    if (list != null) Group {
        for ((i, name) in list.names.withIndex()) {
            if (i > 0) Line()
            LinkRow(label(name), if (name == list.current) "Showing" else null, when (name) { ui.directionsFace -> "The Directions face"; in ui.photoFaces -> "Your photo face"; else -> null }, free) { tapped = name }
        }
    }
    if (ui.addingFace != null) {
        Text("Sending the face, ${ui.addingFace}%. Keep the watch close.")
        LinearProgressIndicator({ ui.addingFace / 100f }, Modifier.fillMaxWidth())
    }
    Main("Make a face from a photo", Modifier.fillMaxWidth(), click = photo)
    Quiet("Add a face from a file", Modifier.fillMaxWidth(), free && list != null, act::addFace)
    Hint("Takes .iwf face files made for this watch. The watch only tells Watch Link the file names of its faces, not the pictures.")
    val name = tapped
    if (name != null && list != null) {
        val canDelete = FaceList.isUploadName(name) && name != list.current && name != ui.directionsFace
        AlertDialog({ tapped = null }, { TextButton({ tapped = null; act.face(name) }, enabled = free) { Text("Show on the watch") } },
            dismissButton = { Row {
                if (canDelete) TextButton({ tapped = null; delete = name }, enabled = free) { Text("Delete") }
                TextButton({ tapped = null }) { Text("Cancel") }
            } }, title = { Text(label(name)) }, text = if (FaceList.isUploadName(name) && name == list.current) ({ Text("To delete this face, show another one first.") }) else null)
    }
    val gone = delete
    if (gone != null) AlertDialog({ delete = null }, { TextButton({ delete = null; act.deleteFace(gone) }, enabled = free) { Text("Delete") } },
        dismissButton = { TextButton({ delete = null }) { Text("Cancel") } }, title = { Text("Delete ${label(gone)}?") },
        text = { Text("It is removed from the watch for good. To get it back you need its file, or the app it came from.") })
}

@Composable
fun MusicWeatherPage(ui: Ui, act: Actions, back: () -> Unit) = Page("Weather", back) {
    if (ui.weather && ui.weatherProblem != null) Problem(ui.weatherProblem)
    Group {
        SwitchRow("Weather on the watch", ui.weather, "Updated about every hour while connected", change = act::weather)
        val f = ui.forecast
        if (ui.weather && f == null && ui.weatherProblem == null) { Line(); Text("Finding the weather for this place", Modifier.padding(16.dp)) }
        if (ui.weather && f != null) {
            Line()
            Column(Modifier.padding(16.dp)) {
                Text(ui.placeName ?: "My location", fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                Text("${Math.round(f.now)}°C, ${sky(f.code)}", fontSize = 18.sp)
                Text("${Math.round(f.low)}° to ${Math.round(f.high)}° today, loaded at ${clock(ui.weatherTime / 1000)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            }
        }
    }
    Hint("Weather is the only thing here that uses the internet. It sends your location, rounded to about 10 km, to Open-Meteo. The name of the place is looked up by Android, usually through Google. Both are updated when you open Watch Link.")
    Hint("Weather data by Open-Meteo.com")
}

private fun sky(code: Int) = when (code) { 1 -> "clear"; 2 -> "partly cloudy"; 3 -> "overcast"; 4 -> "rain"; 5 -> "heavy rain or storm"; 6 -> "showers"; 7 -> "snow"; 8 -> "sleet"; 17 -> "fog"; else -> "unknown" }

@Composable
fun CallPairing(ui: Ui, act: Actions) = Group("Calls on the watch") {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (ui.callsPaired) "The watch is paired for calls. Its connection is managed in Android's Bluetooth settings."
            else "To talk through the watch, pair its second Bluetooth connection. Accept it on the phone and the watch. Android may then also play music through the watch; you can turn that off in its Bluetooth settings.", lineHeight = 21.sp)
        if (ui.callsPaired) Quiet("Open Bluetooth settings", Modifier.fillMaxWidth(), click = act::bluetoothSettings)
        else Main("Pair for calls", Modifier.fillMaxWidth(), ui.ready && ui.callAddress, act::pairCalls)
    }
}
