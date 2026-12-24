package com.madhesh.watchlink.ui

import android.text.format.DateUtils
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.madhesh.watchlink.phone.Song
import com.madhesh.watchlink.protocol.*
import java.util.Locale
import kotlinx.coroutines.delay

/** What the phone, music and find pages show. */
data class PhoneUi(
    val canContacts: Boolean, val canCalls: Boolean, val version: Int, val canSongs: Boolean, val song: Song?, val playing: Boolean, val shuffle: Boolean,
    val repeat: PlayQueue.Repeat, val problem: String?, val other: Extras.Track?, val loud: Boolean, val vibrate: Boolean, val light: Boolean
)

interface PhoneActions {
    fun askPhone(); fun call(number: String); fun fillContacts()
    suspend fun callLog(): List<Call>; suspend fun people(): List<Person>; suspend fun songs(): List<Song>
    fun askSongs(); fun play(songs: List<Song>, start: Int); fun press(button: Int); fun seek(seconds: Int); fun position(): Int
    fun shuffle(on: Boolean); fun repeat(how: PlayQueue.Repeat); fun closePlayer()
    fun tryRing(); fun loud(on: Boolean); fun vibrate(on: Boolean); fun light(on: Boolean)
}

private class Chosen(val name: String, val number: String)

@Composable
fun PhonePage(ui: Ui, act: Actions, calls: () -> Unit, contacts: () -> Unit) {
    var part by rememberSaveable { mutableIntStateOf(0) }
    var search by rememberSaveable { mutableStateOf("") }
    var typed by rememberSaveable { mutableStateOf("") }
    var chosen by remember { mutableStateOf<Chosen?>(null) }
    val history by produceState<List<Call>?>(null, ui.phone.version, ui.phone.canCalls) { value = act.callLog() }
    val people by produceState<List<Person>?>(null, ui.phone.version, ui.phone.canContacts) { value = act.people() }
    // The call history keeps old names, or none.
    val names = remember(people) { { number: String -> people?.firstOrNull { PhoneBook.same(it.number, number) }?.name } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PageTitle("Phone", null)
                Choice(listOf("Recents", "Contacts", "Keypad"), part) { part = it }
                Group {
                    LinkRow("Talk through the watch", if (ui.callsPaired) "Paired" else "Set up", open = calls)
                    Line()
                    LinkRow("People on the watch", "${ui.contacts.size}", open = contacts)
                }
                if (part == 0 && ui.phone.canCalls && !history.isNullOrEmpty()) {
                    var sent by remember { mutableStateOf(false) }
                    val lines = PhoneBook.grouped(history!!).take(12).map { row -> ((names(row.call.number) ?: row.call.name ?: row.call.number.ifEmpty { "Hidden number" }) + if (row.count > 1) " (${row.count})" else "") to row.call }
                    val texts = lines.map { (name, call) -> "$name: ${about(call)}" }
                    Quiet(if (sent) "Sent to the watch" else "Send recent calls to the watch", Modifier.fillMaxWidth(), ui.ready) { sent = act.message(PhoneBook.fitting(texts, Messages.MAX_TEXT), "Recent calls") }
                    Hint("The watch's own call log only holds calls it took part in. No app can add to it, so this sends your latest calls as a message.")
                }
                if (part == 1 && ui.phone.canContacts) OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text("Name or number") }, singleLine = true)
                Spacer(Modifier.height(2.dp))
            }
        }
        when (part) {
            0 -> if (!ui.phone.canCalls) item { Ask("Allow call history to see your recent calls here. Watch Link only shows it and never stores or sends it.", act) } else {
                val rows = history?.let(PhoneBook::grouped)
                if (rows == null) item { Hint("Loading your calls") } else if (rows.isEmpty()) item { Hint("No calls yet.") }
                else items(rows) { row ->
                    val c = row.call
                    val name = names(c.number) ?: c.name ?: c.number.ifEmpty { "Hidden number" }
                    PersonRow(name + if (row.count > 1) " (${row.count})" else "", about(c), c.kind == Call.Kind.MISSED, c.number, act) { chosen = Chosen(name, c.number) }
                }
            }
            1 -> if (!ui.phone.canContacts) item { Ask("Allow contacts to see and call them from here. Only the people you add go to the watch.", act) } else {
                val found = people?.let { PhoneBook.search(it, search) }
                if (found == null) item { Hint("Loading your contacts") } else if (found.isEmpty()) item { Hint("Nobody found.") }
                else items(found) { p -> PersonRow(p.name, p.number, false, p.number, act) { chosen = Chosen(p.name, p.number) } }
            }
            else -> item { Keypad(typed, { typed = it }, typed.takeIf { it.length > 2 }?.let(names), act) }
        }
    }
    val c = chosen
    if (c != null) {
        val onWatch = ui.contacts.firstOrNull { PhoneBook.same(it.number, c.number) }
        val number = Contact.number(c.number)
        AlertDialog({ chosen = null }, { TextButton({ chosen = null; act.call(c.number) }, enabled = c.number.isNotEmpty()) { Text("Call") } },
            dismissButton = { Row {
                if (onWatch != null) TextButton({ chosen = null; act.contacts(ui.contacts - onWatch) }, enabled = ui.ready) { Text("Take off the watch") }
                else if (number != null) TextButton({ chosen = null; act.contacts(ui.contacts + Contact(c.name, number)) }, enabled = ui.ready && ui.contacts.size < (ui.contactRoom ?: 0)) { Text("Add to the watch") }
                TextButton({ chosen = null }) { Text("Close") }
            } }, title = { Text(c.name) }, text = { Text(c.number.ifEmpty { "This caller hid their number." }) })
    }
}

@Composable
private fun Ask(why: String, act: Actions) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(why, lineHeight = 21.sp)
    Main("Allow", Modifier.fillMaxWidth(), click = act::askPhone)
}

@Composable
private fun about(c: Call): String {
    val kind = when (c.kind) { Call.Kind.IN -> "Incoming"; Call.Kind.OUT -> "Outgoing"; Call.Kind.MISSED -> "Missed"; Call.Kind.DECLINED -> "Declined" }
    val time = DateUtils.formatDateTime(LocalContext.current, c.time, DateUtils.FORMAT_SHOW_TIME or if (DateUtils.isToday(c.time)) 0 else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
    return "$kind, $time" + if (c.seconds > 0) ", ${length(c.seconds)}" else ""
}

private fun length(s: Int) = if (s >= 3600) "%d:%02d:%02d".format(Locale.ROOT, s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(Locale.ROOT, s / 60, s % 60)

@Composable
private fun PersonRow(name: String, note: String, alert: Boolean, number: String, act: Actions, open: () -> Unit) =
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open).heightIn(min = 60.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (alert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onBackground)
            Text(note, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        }
        if (number.isNotEmpty()) IconButton({ act.call(number) }) { Icon(Glyph.Phone, "Call $name", tint = MaterialTheme.colorScheme.primary) }
    }

@Composable
private fun Keypad(typed: String, type: (String) -> Unit, name: String?, act: Actions) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(typed.ifEmpty { "Enter a number" }, Modifier.fillMaxWidth().padding(top = 8.dp), textAlign = TextAlign.Center, fontSize = 30.sp, maxLines = 1, overflow = TextOverflow.StartEllipsis,
        color = if (typed.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground)
    Text(name.orEmpty(), Modifier.padding(bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    for (row in listOf("123", "456", "789", "*0#")) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        for (key in row) Surface({ if (typed.length < 30) type(typed + key) }, Modifier.padding(vertical = 6.dp).size(76.dp, 60.dp), shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
            Box(contentAlignment = Alignment.Center) { Text("$key", fontSize = 26.sp) }
        }
    }
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton({ type("$typed+") }, Modifier.width(76.dp), enabled = typed.isEmpty()) { Text("+", fontSize = 24.sp) }
        FilledIconButton({ act.call(typed) }, Modifier.size(76.dp, 60.dp), enabled = typed.isNotEmpty(), shape = RoundedCornerShape(20.dp)) { Icon(Glyph.Phone, "Call") }
        IconButton({ type(typed.dropLast(1)) }, Modifier.width(76.dp), enabled = typed.isNotEmpty()) { Icon(Glyph.Erase, "Delete the last digit") }
    }
}

@Composable
fun PlayerPage(ui: Ui, act: Actions, back: () -> Unit) {
    val p = ui.phone
    var search by rememberSaveable { mutableStateOf("") }
    val songs by produceState<List<Song>?>(null, p.canSongs, p.version) { value = act.songs() }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PageTitle("Music player", back)
                if (p.problem != null) Problem(p.problem)
                if (p.song != null) NowPlaying(p, act)
                else if (p.other != null) Group("Playing in another app") {
                    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) { Title(p.other.title, p.other.artist); Buttons(p.other.playing, act) }
                }
                Group { SwitchRow("Control from the watch", ui.music, "Shows the song on the watch, with play, skip and volume", change = act::music) }
                if (ui.music && !ui.access) Problem("Android has not given Watch Link access to notifications. It needs that to see what is playing.", "Open the setting", act::access)
                if (!p.canSongs) { Text("Allow music to play the songs stored on this phone.", lineHeight = 21.sp); Main("Allow", Modifier.fillMaxWidth(), click = act::askSongs) }
                else if (!songs.isNullOrEmpty()) OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text("Song or artist") }, singleLine = true)
            }
        }
        val shown = songs?.filter { it.title.contains(search.trim(), true) || it.artist.contains(search.trim(), true) }
        if (p.canSongs) {
            if (shown == null) item { Hint("Loading your songs") }
            else if (songs!!.isEmpty()) item { Hint("No songs are stored on this phone. Music from streaming apps still shows on the watch when you play it there.") }
            else if (shown.isEmpty()) item { Hint("No song with that name.") }
            else itemsIndexed(shown, { _, s -> s.id }) { i, s ->
                Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { act.play(shown, i) }.heightIn(min = 60.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.title, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (s.id == p.song?.id) FontWeight.Bold else null,
                            color = if (s.id == p.song?.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground)
                        if (s.artist.isNotEmpty()) Text(s.artist, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(length(s.seconds), Modifier.padding(start = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun Title(title: String, artist: String) {
    Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    if (artist.isNotEmpty()) Text(artist, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** The numbers are the watch's own for the same buttons. */
@Composable
private fun Buttons(playing: Boolean, act: Actions) = Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
    IconButton({ act.press(4) }, Modifier.size(52.dp)) { Icon(Glyph.Previous, "Previous song") }
    FilledIconButton({ act.press(if (playing) 2 else 1) }, Modifier.size(64.dp)) { Icon(if (playing) Glyph.Pause else Glyph.Play, if (playing) "Pause" else "Play") }
    IconButton({ act.press(5) }, Modifier.size(52.dp)) { Icon(Glyph.Skip, "Next song") }
}

@Composable
private fun NowPlaying(p: PhoneUi, act: Actions) = Group {
    val song = p.song!!
    var at by remember(song.id) { mutableIntStateOf(act.position()) }
    var drag by remember(song.id) { mutableStateOf<Float?>(null) }
    LaunchedEffect(song.id, p.playing) { while (true) { at = act.position(); delay(500) } }
    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Title(song.title, song.artist)
        Slider(drag ?: at.toFloat(), { drag = it }, Modifier.padding(top = 8.dp).semantics { contentDescription = "Position in the song" }, valueRange = 0f..song.seconds.coerceAtLeast(1).toFloat(),
            onValueChangeFinished = { drag?.let { act.seek(it.toInt()); at = it.toInt() }; drag = null })
        Row(Modifier.fillMaxWidth()) {
            Text(length((drag ?: at.toFloat()).toInt()), Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
            Text(length(song.seconds), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        }
        Buttons(p.playing, act)
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(p.shuffle, { act.shuffle(!p.shuffle) }, { Text("Shuffle") })
            FilterChip(p.repeat != PlayQueue.Repeat.OFF, { act.repeat(PlayQueue.Repeat.entries[(p.repeat.ordinal + 1) % 3]) },
                { Text(when (p.repeat) { PlayQueue.Repeat.OFF -> "Repeat"; PlayQueue.Repeat.ALL -> "Repeat all"; PlayQueue.Repeat.ONE -> "Repeat this song" }) })
            TextButton(act::closePlayer) { Text("Close player") }
        }
    }
}

@Composable
fun FindPage(ui: Ui, act: Actions, back: () -> Unit) = Page("Find phone and watch", back) {
    NotConnected(ui, "use these")
    Group("Find this phone") {
        SwitchRow("Let the watch ring this phone", ui.findPhone == true, if (ui.findPhone == null) "Not set from this phone yet" else "Tap Find phone on the watch. Rings for up to a minute.", ui.ready, act::findPhone)
        Line()
        SwitchRow("Ring at full volume", ui.phone.loud, "Also when the phone is on silent. Your alarm volume comes back afterwards.", change = act::loud)
        Line()
        SwitchRow("Vibrate", ui.phone.vibrate, change = act::vibrate)
        Line()
        SwitchRow("Flash the camera light", ui.phone.light, change = act::light)
    }
    Quiet(if (ui.ringing) "Stop ringing" else "Try the ringing", Modifier.fillMaxWidth(), click = act::tryRing)
    Group("Find the watch") {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Makes the watch alert until you stop it.")
            Main(if (ui.finding) "Stop alert" else "Find watch", Modifier.fillMaxWidth(), ui.ready) { act.findWatch(!ui.finding) }
        }
    }
    Hint("Both work only while the phone and the watch are connected, so within Bluetooth range.")
}

/** Where an app on the watch has its counterpart here. */
enum class Place { PHONE, PLAYER, WEATHER, ALARMS, FIND, TODAY, WORKOUTS, HEALTH, LOUDNESS, CAMERA, DISPLAY }

private val LINKED = listOf(
    Triple("Phone", "Calls, call log, dial pad and contacts", Place.PHONE), Triple("Music", "Controls what this phone plays", Place.PLAYER),
    Triple("Weather", "Sent from this phone", Place.WEATHER), Triple("Alarm", "Read and changed from here", Place.ALARMS),
    Triple("Find phone", "Rings this phone", Place.FIND), Triple("Activity, heart rate and sleep", "Shown under Today", Place.TODAY),
    Triple("Exercise and workout records", "Shown with their routes", Place.WORKOUTS), Triple("SpO2 and stress", "Read from the watch, with charts", Place.HEALTH),
    Triple("Ambient volume", "How loud it was through the day", Place.LOUDNESS), Triple("Camera", "Takes photos with this phone", Place.CAMERA),
    Triple("Settings", "Brightness, dimming and raise to wake", Place.DISPLAY))
private val ALONE = listOf("Stopwatch, timer and world clock", "Calculator, calendar and compass", "Breathing and running courses", "Body energy", "Flashlight and water ejection")

@Composable
fun WatchAppsPage(back: () -> Unit, open: (Place) -> Unit) = Page("Apps on the watch", back) {
    Group("Work with Watch Link") {
        LINKED.forEachIndexed { i, (name, note, place) -> if (i > 0) Line(); LinkRow(name, note = note) { open(place) } }
    }
    Group("Work on the watch alone") {
        ALONE.forEachIndexed { i, name -> if (i > 0) Line(); Text(name, Modifier.padding(16.dp), fontSize = 16.sp) }
    }
    Group("Not available through Watch Link") {
        listOf("Notes" to "The watch has no notes app, so notes arrive as messages", "Event reminder" to "Set these in realme Link or on the watch",
            "Music stored on the watch" to "Copying songs to it still needs realme Link", "Cycle tracking" to "Left out, as you chose",
            "Bluetooth walkie-talkie" to "Needs a second watch with the same feature", "NFC" to "Needs an access card system that supports the watch")
            .forEachIndexed { i, (name, why) -> if (i > 0) Line(); Column(Modifier.fillMaxWidth().padding(16.dp)) { Text(name, fontSize = 16.sp); Text(why, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp) } }
    }
    Hint("The list comes from a published review of the Watch 5. The watch cannot be asked for it, so your version may differ a little.")
}
