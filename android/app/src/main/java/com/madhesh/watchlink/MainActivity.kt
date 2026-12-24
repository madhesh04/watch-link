package com.madhesh.watchlink

import android.Manifest.permission.*
import android.content.*
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.database.ContentObserver
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telephony.PhoneNumberUtils
import android.os.*
import android.provider.Settings.*
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.*
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.runtime.*
import com.madhesh.watchlink.ble.WatchConnection.Status
import com.madhesh.watchlink.health.Shared
import com.madhesh.watchlink.osmand.OsmAndLink
import com.madhesh.watchlink.phone.NotificationRelay
import com.madhesh.watchlink.phone.Song
import com.madhesh.watchlink.protocol.Alarm
import com.madhesh.watchlink.protocol.Contact
import com.madhesh.watchlink.protocol.Directions
import com.madhesh.watchlink.protocol.FaceFile
import com.madhesh.watchlink.protocol.Note
import com.madhesh.watchlink.protocol.PhoneAlerts
import com.madhesh.watchlink.protocol.PhoneBook
import com.madhesh.watchlink.protocol.PlayQueue
import com.madhesh.watchlink.protocol.Settings
import com.madhesh.watchlink.protocol.Workout
import com.madhesh.watchlink.ui.*
import java.time.*
import kotlinx.coroutines.*

class MainActivity : ComponentActivity(), Actions {
    private val app get() = application as WatchLinkApp
    private val watch get() = app.watch
    private val options get() = app.options
    private val bluetooth = if (Build.VERSION.SDK_INT >= 31) arrayOf(BLUETOOTH_SCAN, BLUETOOTH_CONNECT) else arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION)
    private var ui by mutableStateOf<Ui?>(null)
    private val main = Handler(Looper.getMainLooper())
    private val redraw = Runnable { ui = snapshot() }
    private val listener: () -> Unit = { main.removeCallbacks(redraw); main.post(redraw) }

    /** What to do once the Bluetooth permission is given. */
    private var afterPermission: () -> Unit = {}
    private val ask = registerForActivityResult(RequestMultiplePermissions()) {
        if (allowed()) afterPermission()
        else {
            say("Watch Link needs the Nearby devices permission to reach your watch.")
            // Android stops asking after two refusals; its settings page is then the only way.
            if (bluetooth.none(::shouldShowRequestPermissionRationale)) appInfo()
        }
    }
    private val osmandAnswer = registerForActivityResult(StartActivityForResult()) { app.navigator.retry() }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        enableEdgeToEdge()
        ui = snapshot()
        setContent { AppTheme { ui?.let { App(it, this) } } }
        if (saved == null) arrived(intent)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); arrived(intent) }

    /** Something from outside that opens a page: text for a note, or the watch asking for the camera. */
    private var asked by mutableStateOf<Asks?>(null)
    override val asks get() = asked
    override fun answered() { asked = null }
    private fun arrived(from: Intent) {
        when (from.action) {
            CAMERA -> asked = Asks.Camera(true)
            // Health Connect asks why Watch Link wants to write there.
            Intent.ACTION_VIEW_PERMISSION_USAGE -> asked = Asks.Connect
            Intent.ACTION_SEND, Intent.ACTION_PROCESS_TEXT -> {
                val text = from.getCharSequenceExtra(if (from.action == Intent.ACTION_SEND) Intent.EXTRA_TEXT else Intent.EXTRA_PROCESS_TEXT)?.toString()
                val note = Note.shared(from.getStringExtra(Intent.EXTRA_SUBJECT), text, java.lang.System.currentTimeMillis())
                if (note == null) say("There is no text in what was shared.") else asked = Asks.Write(note)
            }
        }
    }

    /** The volume buttons are the shutter while the camera is open; many watches press them over Bluetooth. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val shutter = app.onShutter?.takeIf { keyCode in SHUTTERS } ?: return super.onKeyDown(keyCode, event)
        if (event.repeatCount == 0) shutter()
        return true
    }
    override fun onKeyUp(keyCode: Int, event: KeyEvent) = app.onShutter != null && keyCode in SHUTTERS || super.onKeyUp(keyCode, event)

    override fun onStart() {
        super.onStart()
        app.listen(listener)
        app.onCamera = { asked = Asks.Camera(it) }
        LinkService.update(this)
        app.navigator.retry()
        watch.refresh()
        app.syncIfOlderThan(10)
        app.weather.locate(); app.weather.update()
        phoneVersion++; watchPhone()
        ui = snapshot()
    }

    override fun onStop() {
        app.unlisten(listener)
        app.onCamera = null
        contentResolver.unregisterContentObserver(phoneChanges)
        super.onStop()
    }

    private fun snapshot() = Ui(watch.status, watch.problem, watch.battery, watch.firmware, if (watch.addingFace) null else watch.installPercent, watch.directionsTestRunning,
        watch.finding, app.ringer.ringing, watch.display, app.navigator.turn, app.navigator.state,
        app.navigator.state == OsmAndLink.State.NOT_ALLOWED && OsmAndLink.permissionRequest(this) != null,
        options.stayConnected, options.directions, options.buzz, options.notifications, options.apps, options.calls, options.onlyWhenScreenOff,
        options.keepTime, options.metric, options.clock24, options.language, options.raiseToWake, options.findPhone,
        NotificationRelay.allowed(this), !getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName), watch.log.toList(),
        options.health, watch.syncing, watch.syncProblem, options.lastSync, app.healthVersion,
        options.measureHeart, options.goal, options.age, options.move, options.drink, watch.detection, options.sports,
        watch.alarms, options.replying, options.replies, options.contacts, watch.contactRoom, watch.contactsTaken, watch.faces, watch.directionsFace, watch.showingDirections, if (watch.addingFace) watch.installPercent ?: 0 else null,
        options.music, options.weather, options.placeName, app.weather.forecast, options.weatherTime, app.weather.problem, watch.callAddress != null, allowed() && watch.callsPaired,
        PhoneUi(has(READ_CONTACTS), has(READ_CALL_LOG), phoneVersion, has(songs), app.player.song, app.player.playing, app.player.shuffle, app.player.repeat, app.player.problem,
            if (options.music) app.music.elsewhere() else null, options.ringLoud, options.ringVibrate, options.ringLight),
        options.maps, app.navigator.mapsText, options.mapsIcons, app.notes.all, app.recorder.running, app.recorder.paused, options.kmBuzz, has(CAMERA_PERMISSION),
        app.batteryVersion, watch.photoFaces, app.connect.run { if (available) ConnectUi(options.shareHealth, given, problem, busy, options.sharedAt) else null })

    private val songs = if (Build.VERSION.SDK_INT >= 33) READ_MEDIA_AUDIO else READ_EXTERNAL_STORAGE
    private fun has(permission: String) = checkSelfPermission(permission) == PERMISSION_GRANTED

    /** Goes up when the phone's calls or contacts may have changed, so the page reads them again. */
    private var phoneVersion = 0
    private val phoneChanges = object : ContentObserver(main) { override fun onChange(self: Boolean) { phoneVersion++; listener() } }
    private fun watchPhone() {
        contentResolver.unregisterContentObserver(phoneChanges)
        if (has(READ_CALL_LOG)) contentResolver.registerContentObserver(CallLog.Calls.CONTENT_URI, true, phoneChanges)
        if (has(READ_CONTACTS)) contentResolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, phoneChanges)
    }

    /** Runs [then] once everything in [names] is given. After repeated refusals Android stops asking, and its settings page is the only way. */
    private fun with(vararg names: String, otherwise: (() -> Unit)? = null, then: () -> Unit) {
        if (names.all(::has)) return then()
        afterPhone = Asked(names.toList(), then, otherwise)
        askPhoneFor.launch(arrayOf(*names))
    }
    private class Asked(val names: List<String>, val then: () -> Unit, val otherwise: (() -> Unit)?)
    private var afterPhone: Asked? = null
    private val askPhoneFor = registerForActivityResult(RequestMultiplePermissions()) { answers ->
        val asked = afterPhone ?: return@registerForActivityResult
        phoneVersion++; watchPhone(); ui = snapshot()
        if (asked.names.all(::has)) asked.then()
        else if (asked.otherwise != null) asked.otherwise.invoke()
        else if (answers.filterValues { !it }.keys.none(::shouldShowRequestPermissionRationale)) { say("Allow this under Permissions in App info."); appInfo() }
    }
    override fun askPhone() = with(READ_CONTACTS, READ_CALL_LOG, CALL_PHONE) { }
    override fun call(number: String) {
        val to = Uri.fromParts("tel", number, null)
        // Android only lets the phone app itself call emergency numbers.
        if (PhoneNumberUtils.isEmergencyNumber(number)) return open(Intent(Intent.ACTION_DIAL, to))
        // Without the permission the phone app opens with the number filled in.
        with(CALL_PHONE, otherwise = { open(Intent(Intent.ACTION_DIAL, to)) }) { open(Intent(Intent.ACTION_CALL, to)) }
    }
    override suspend fun callLog() = withContext(Dispatchers.IO) { app.phoneData.calls() }
    override suspend fun people() = withContext(Dispatchers.IO) { app.phoneData.people() }
    override suspend fun songs() = withContext(Dispatchers.IO) { app.phoneData.songs() }
    override fun fillContacts() = with(READ_CONTACTS, READ_CALL_LOG) {
        val room = watch.contactRoom ?: 0
        val before = options.contacts
        Thread {
            val next = PhoneBook.mostCalled(app.phoneData.calls(), app.phoneData.people(), before, room)
            main.post { if (next.size == before.size) say("Nobody to add from your recent calls.") else if (options.contacts == before) { contacts(next) } }
        }.start()
    }
    override fun askSongs() = with(songs) { }
    override fun play(songs: List<Song>, start: Int) {
        // The notification with the controls; the music plays without it too.
        if (Build.VERSION.SDK_INT >= 33 && !has(POST_NOTIFICATIONS)) ask.launch(arrayOf(POST_NOTIFICATIONS))
        app.player.play(songs, start)
    }
    override fun press(button: Int) {
        val own = app.player
        if (own.song == null) app.music.button(button, 0)
        else when (button) { 1 -> own.resume(); 2 -> own.pause(); 4 -> own.previous(); 5 -> own.next() }
    }
    override fun seek(seconds: Int) = app.player.seek(seconds)
    override fun position() = app.player.position
    override fun shuffle(on: Boolean) = app.player.shuffle(on)
    override fun repeat(how: PlayQueue.Repeat) = app.player.repeat(how)
    override fun closePlayer() = app.player.close()
    override fun tryRing() { if (app.ringer.ringing) app.ringer.stop() else app.ringer.start() }
    override fun loud(on: Boolean) { options.ringLoud = on }
    override fun vibrate(on: Boolean) { options.ringVibrate = on }
    override fun light(on: Boolean) { options.ringLight = on }

    private fun allowed() = bluetooth.all { checkSelfPermission(it) == PERMISSION_GRANTED } ||
        Build.VERSION.SDK_INT < 31 && checkSelfPermission(ACCESS_FINE_LOCATION) == PERMISSION_GRANTED

    private fun withBluetooth(background: Boolean = false, then: () -> Unit) {
        val names = if (background && Build.VERSION.SDK_INT >= 33) bluetooth + POST_NOTIFICATIONS else bluetooth
        if (names.all { checkSelfPermission(it) == PERMISSION_GRANTED }) return then()
        afterPermission = then
        ask.launch(names)
    }

    private fun open(intent: Intent) { try { startActivity(intent) } catch (_: ActivityNotFoundException) { say("This phone has no page for that.") } }
    private fun say(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    override fun connect() = withBluetooth { watch.connect() }
    override fun disconnect() = watch.disconnect()
    override fun findWatch(start: Boolean) = watch.findWatch(start)
    override fun stopRinging() = app.ringer.stop()

    override fun stay(on: Boolean) = background(on) { options.stayConnected = it }
    override fun directions(on: Boolean) = background(on) { options.directions = it }
    private fun background(on: Boolean, set: (Boolean) -> Unit) {
        if (!on) { set(false); LinkService.update(this) }
        else withBluetooth(true) { set(true); LinkService.update(this); if (watch.status == Status.DISCONNECTED) watch.connect() }
    }

    override fun buzz(on: Boolean) { options.buzz = on }
    override fun osmandHelp() {
        if (app.navigator.state == OsmAndLink.State.NOT_INSTALLED) open(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=net.osmand")))
        else OsmAndLink.permissionRequest(this)?.let {
            try { osmandAnswer.launch(it) } catch (_: ActivityNotFoundException) { say("Open OsmAnd, go to Plugins and turn on Watch Link.") }
        }
    }
    override fun test() = if (watch.directionsTestRunning) watch.stopDirectionsTest() else watch.startDirectionsTest()

    override fun notifications(on: Boolean) { options.notifications = on; if (on && !NotificationRelay.allowed(this)) access() }
    override fun app(name: String, on: Boolean) { options.apps = if (on) options.apps + name else options.apps - name }
    override fun calls(on: Boolean) { options.calls = on; if (on && !NotificationRelay.allowed(this)) access() }
    override fun onlyScreenOff(on: Boolean) { options.onlyWhenScreenOff = on }
    override fun access() = open(NotificationRelay.settings(this))
    override fun batterySettings() = open(Intent(ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))

    override fun setTime() { say(if (app.setTime()) "Time sent to the watch." else BUSY) }
    override fun keepTime(on: Boolean) { options.keepTime = on; if (on) app.setTime() }
    override fun units(metric: Boolean, clock24: Boolean, language: String) {
        val code = if (language in Settings.LANGUAGES) language else "en"
        if (!watch.change { listOf(Settings.units(metric, clock24, code)) }) return say(BUSY)
        options.metric = metric; options.clock24 = clock24; options.language = code
    }
    override fun display(to: Settings.Display) { if (!watch.change { it.setDisplay(to) }) say(BUSY) }
    override fun raise(on: Boolean) { if (watch.change { listOf(Settings.raiseToWake(on)) }) options.raiseToWake = on else say(BUSY) }
    override fun findPhone(on: Boolean) { if (watch.change { listOf(Settings.findPhone(on)) }) options.findPhone = on else say(BUSY) }
    override fun message(text: String, title: String) = watch.sendMessage("Watch Link", title, text)

    override fun maps(on: Boolean) {
        if (on && !NotificationRelay.allowed(this)) access()
        background(on) { options.maps = it }
    }
    override fun mapsArrow(icon: String, arrow: Directions.Arrow?) { options.mapsIcons = options.mapsIcons + (icon to arrow) }
    override fun mapsNotifications() = open(Intent(ACTION_APP_NOTIFICATION_SETTINGS).putExtra(EXTRA_APP_PACKAGE, "com.google.android.apps.maps"))

    override fun saveNote(note: Note) = app.notes.save(note)
    override fun deleteNote(id: Long) = app.notes.delete(id)
    /** The last part goes first, so the watch's list starts with the first. */
    override fun sendNote(note: Note): Boolean {
        val sent = note.messages().asReversed().map { (title, text) -> watch.sendMessage("Notes", title, text, PhoneAlerts.appId("notes")) }.all { it }
        if (!sent) say(BUSY)
        return sent
    }

    override fun askCamera() {
        if (Build.VERSION.SDK_INT < 29) with(CAMERA_PERMISSION, WRITE_EXTERNAL_STORAGE) { ui = snapshot() } else with(CAMERA_PERMISSION) { ui = snapshot() }
    }
    override fun shutter(press: (() -> Unit)?) { app.onShutter = press }
    override fun openPhoto(photo: Uri) = open(Intent(Intent.ACTION_VIEW).setDataAndType(photo, "image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))

    override fun record(sport: Int) = with(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION, otherwise = { say("Recording needs your precise location. Allow it under Permissions in App info."); appInfo() }) {
        if (!app.recorder.gpsOn()) { say("Turn on Location on this phone first."); open(Intent(ACTION_LOCATION_SOURCE_SETTINGS)) }
        else if (!app.recorder.start(sport)) say("The recording could not start. Try again.")
        else if (Build.VERSION.SDK_INT >= 33) with(POST_NOTIFICATIONS, otherwise = { }) { }
    }
    override fun recording() = app.recorder.now()
    override fun pauseRecording() = app.recorder.pause()
    override fun stopRecording(save: Boolean) = app.recorder.stop(save)
    override fun kmBuzz(on: Boolean) { options.kmBuzz = on }
    override fun deleteWorkout(w: Workout) = app.disk.execute { app.health.delete(w); app.connect.forget(w); app.healthChanged() }

    override fun appInfo() = open(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))

    override fun health(on: Boolean) { options.health = on; if (on) app.syncIfOlderThan(0) }
    override fun sync() { if (!watch.syncHealth()) say(if (watch.status == Status.READY) "The watch is busy with directions." else "Connect the watch first.") }
    override fun goal(steps: Int) { if (watch.change { listOf(Settings.stepGoal(steps)) }) options.goal = steps else say(BUSY) }
    override fun measureHeart(on: Boolean, age: Int) {
        if (watch.change { listOf(Settings.heartRate(on, age)) }) { options.age = age; options.measureHeart = on } else say(BUSY)
    }
    override fun move(to: Settings.Reminder) { if (watch.change { listOf(Settings.move(to)) }) options.move = to else say(BUSY) }
    override fun drink(to: Settings.Reminder) { if (watch.change { listOf(Settings.drink(to)) }) options.drink = to else say(BUSY) }

    private val connectAnswer = registerForActivityResult(RequestMultiplePermissions()) {
        if (app.connect.given.isEmpty()) { say("Nothing was allowed. Allow Watch Link in Health Connect first."); openConnect() }
        else { options.shareHealth = true; app.connect.startOver() }
        ui = snapshot()
    }
    override fun shareHealth(on: Boolean) {
        if (!on) options.shareHealth = false
        else if (app.connect.given.size == Shared.entries.size) { options.shareHealth = true; app.connect.startOver() }
        else connectAnswer.launch(Shared.entries.map { it.permission }.toTypedArray())
    }
    override fun openConnect() = open(Intent("android.health.connect.action.HEALTH_HOME_SETTINGS"))
    override suspend fun batteryReadings(days: Int) = withContext(disk) { app.health.battery(java.lang.System.currentTimeMillis() / 1000 - days * 86_400L) }

    private val disk by lazy { app.disk.asCoroutineDispatcher() }
    override suspend fun day(date: LocalDate) = withContext(disk) { app.health.day(date, ZoneId.systemDefault()) }
    override suspend fun totals(days: Int) = withContext(disk) { app.health.totals(LocalDate.now(), days, ZoneId.systemDefault()) }

    private val exportTo = registerForActivityResult(CreateDocument("text/csv")) { file ->
        if (file != null) app.disk.execute {
            val result = try {
                val rows = contentResolver.openOutputStream(file, "wt")!!.bufferedWriter().use { app.health.export(it, ZoneId.systemDefault()) }
                "Saved $rows readings."
            } catch (_: Exception) { "The file could not be written." }
            main.post { say(result) }
        }
    }
    override fun exportHealth() { try { exportTo.launch("watch-health-${LocalDate.now()}.csv") } catch (_: ActivityNotFoundException) { say("This phone has no file picker.") } }
    override fun alarm(slot: Int, to: Alarm?) {
        val now = watch.alarms
        if (now == null || !watch.change { it.setAlarms(now.with(slot, to)) }) say(BUSY)
    }
    override fun replying(on: Boolean) {
        if (on && !watch.change { it.sendReplies(options.replies) }) return say(BUSY)
        options.replying = on
        if (on && !NotificationRelay.allowed(this)) access()
    }
    override fun replies(to: List<String>) { if (watch.change { it.sendReplies(to) }) options.replies = to else say(BUSY) }

    private val picked = registerForActivityResult(StartActivityForResult()) { answer ->
        val uri = answer.data?.data ?: return@registerForActivityResult
        val columns = arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER)
        val row = contentResolver.query(uri, columns, null, null, null)?.use { if (it.moveToFirst()) it.getString(0).orEmpty() to it.getString(1).orEmpty() else null }
        val number = row?.let { Contact.number(it.second) } ?: return@registerForActivityResult say("This contact has no number the watch can use.")
        val contact = Contact(row.first.replace(Regex("\\s+"), " ").trim().ifEmpty { number }, number)
        if (options.contacts.none { it.number == number }) contacts(options.contacts + contact)
    }
    /** Android's own picker, which hands over only the one that was tapped. */
    override fun pickContact() { try { picked.launch(Intent(Intent.ACTION_PICK, Phone.CONTENT_URI)) } catch (_: ActivityNotFoundException) { say("This phone has no contact picker.") } }
    override fun contacts(to: List<Contact>) { if (watch.change { it.sendContacts(to) }) options.contacts = to else say(BUSY) }
    override fun askFaces() { if (!watch.showingDirections) watch.change { it.askFaces() } }
    override fun face(name: String) { if (watch.showingDirections || !watch.change { it.setFace(name) }) say(BUSY) }
    override fun deleteFace(name: String) { if (watch.showingDirections || !watch.deleteFace(name)) say(BUSY) }
    private val faceFile = registerForActivityResult(OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        val file = try { contentResolver.openInputStream(uri)?.use { it.readUpTo(FaceFile.MAX + 1) } } catch (_: java.io.IOException) { null } catch (_: SecurityException) { null }
        val problem = if (file == null) "This file could not be read." else FaceFile.problem(file)
        if (problem != null) say(problem) else if (!watch.addFace(file!!)) say(BUSY)
    }
    private fun java.io.InputStream.readUpTo(most: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val part = ByteArray(65536)
        while (out.size() < most) { val n = read(part); if (n < 0) break; out.write(part, 0, n) }
        return out.toByteArray()
    }
    override fun photoFace(file: ByteArray): Boolean {
        val taken = FaceFile.problem(file) == null && watch.addFace(file, true)
        if (!taken) say(BUSY)
        return taken
    }
    override fun addFace() = faceFile.launch(arrayOf("*/*"))
    override fun music(on: Boolean) { options.music = on; if (on && !NotificationRelay.allowed(this)) access() }

    private val place = registerForActivityResult(RequestPermission()) { given ->
        if (given) { options.weather = true; app.weather.locate() } else say("Weather needs your approximate location.")
    }
    override fun weather(on: Boolean) {
        if (!on) { options.weather = false; app.weather.clear() }
        else if (app.weather.allowed()) { options.weather = true; app.weather.locate() } else place.launch(ACCESS_COARSE_LOCATION)
    }
    override fun pairCalls() { say(if (watch.pairCalls()) "Accept the pairing on the phone and the watch." else "Pairing could not start. Keep the watch close and try again.") }
    override fun bluetoothSettings() = open(Intent(ACTION_BLUETOOTH_SETTINGS))
    override fun detect(which: Int, on: Boolean) {
        val now = watch.detection
        if (now == null || !watch.change { it.setDetection(now.with(which, on)) }) say(BUSY)
    }
    override fun nameSport(sport: Int, name: String) = options.nameSport(sport, name)
    override suspend fun workouts() = withContext(disk) { app.health.workouts() }
    override suspend fun workout(w: Workout) = withContext(disk) { app.health.detail(w) }

    /** The start of the workout being exported; kept if Android closes the app while a folder is picked. */
    private val routeTo = registerForActivityResult(CreateDocument("application/gpx+xml")) { file ->
        val start = options.exporting
        if (file != null) app.disk.execute {
            val result = try {
                val w = app.health.workouts().first { it.start == start }
                val gpx = app.health.detail(w).route!!.gpx(sportName(w.sport, options.sports), w)
                contentResolver.openOutputStream(file, "wt")!!.use { it.write(gpx.toByteArray()) }
                "Route saved."
            } catch (_: Exception) { "The file could not be written." }
            main.post { say(result) }
        }
    }
    override fun exportRoute(workout: Workout) {
        options.exporting = workout.start
        val time = Instant.ofEpochSecond(workout.start).atZone(ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm"))
        try { routeTo.launch("workout-$time.gpx") } catch (_: ActivityNotFoundException) { say("This phone has no file picker.") }
    }
    override fun deleteHealth() = app.disk.execute { app.health.clear(); app.healthChanged() }

    override fun copyLog() {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Watch Link log", watch.log.joinToString("\n")))
        if (Build.VERSION.SDK_INT < 33) say("Copied")
    }

    companion object {
        /** Opens the camera page. */
        const val CAMERA = "com.madhesh.watchlink.CAMERA"
        private val SHUTTERS = listOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_CAMERA)
        private const val CAMERA_PERMISSION = android.Manifest.permission.CAMERA
        private const val BUSY = "The watch is not ready. Try again in a moment."
    }
}
