package com.madhesh.watchlink.ble

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.*
import android.os.*
import com.madhesh.watchlink.protocol.*
import java.text.SimpleDateFormat
import java.util.*

/**
 * Finds the watch, pairs, connects, and sends packets one at a time.
 * Everything runs on the main thread. The caller must hold the Bluetooth permissions.
 */
@SuppressLint("MissingPermission")
class WatchConnection(private val context: Context) {
    enum class Status { DISCONNECTED, SEARCHING, PAIRING, CONNECTING, READY }

    var status = Status.DISCONNECTED; private set
    /** Why the last attempt ended, in words for the user; null when nothing went wrong. */
    var problem: String? = null; private set
    val battery get() = session?.battery
    val firmware get() = session?.firmware
    val log = ArrayDeque<String>()
    var onChange: (() -> Unit)? = null
    /** The watch has said what it supports, shortly after connecting. */
    var onFeatures: (() -> Unit)? = null
    var onFindPhone: ((Boolean) -> Unit)? = null
    /** The watch has just said how full its battery is. */
    var onBattery: ((Int) -> Unit)? = null
    val display get() = session?.display
    val detection get() = session?.detection
    val alarms get() = session?.alarms
    val faces get() = session?.faces
    val contactRoom get() = session?.contactRoom
    val contactsTaken get() = session?.contactsTaken
    var onReply: ((Int, Int) -> Boolean)? = null
    var onMedia: ((Int, Int) -> Unit)? = null
    /** Directions have the watch's screen, or are about to. */
    val showingDirections get() = facing || live != null || setup != null || directionsTestRunning
    val directionsFace get() = gatt?.let { prefs.getString(faceKey(faceFile), null) }
    /** The watch takes calls over a second, classic Bluetooth connection. */
    val callAddress get() = session?.callAddress
    val callsPaired get() = callAddress?.let { a -> adapter?.bondedDevices?.any { it.address == a && it.type != BluetoothDevice.DEVICE_TYPE_LE } } == true
    /** A sync has ended, not always completely. */
    var onHealth: ((HealthSync) -> Unit)? = null
    val syncing get() = sync != null
    var syncProblem: String? = null; private set
    /** The watch is sounding because the user is looking for it. */
    var finding = false; private set
    val directionsTestRunning get() = demoWanted || demoStep >= 0
    /** Percent of the directions face sent, while it is being installed. */
    val installPercent get() = setup?.percent

    private val main = Handler(Looper.getMainLooper())
    private val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val prefs = context.getSharedPreferences("watch", Context.MODE_PRIVATE)
    private val clock = SimpleDateFormat("HH:mm:ss", Locale.ROOT)

    private var device: BluetoothDevice? = null
    private var gatt: BluetoothGatt? = null
    private var writeTo: BluetoothGattCharacteristic? = null
    private var session: Session? = null
    private val reassembler = Reassembler()
    private val queue = ArrayDeque<ByteArray>()
    private var writing = false
    private var chunk = 20
    private var retriedConnect = false
    private var receiving = false
    private var demoStep = -1
    private var setup: FaceSetup? = null
    private var sync: HealthSync? = null
    private var setupFailed = false
    /** The face being sent is the user's own, not the one for directions. */
    var addingFace = false; private set
    private var addingPhoto = false
    private val photoKey get() = "photos ${gatt?.device?.address}"
    /** The faces on this watch that were made from a photo. */
    val photoFaces: Set<String> get() = if (gatt == null) emptySet() else prefs.getStringSet(photoKey, null)?.toSet().orEmpty()
    private fun markPhoto(name: String, photo: Boolean) = prefs.edit().putStringSet(photoKey, if (photo) photoFaces + name else photoFaces - name).apply()

    fun deleteFace(name: String) = change { it.deleteFace(name) }.also { if (it) markPhoto(name, false) }
    /** Clears the watch's screen for directions. */
    var beforeDirections: (() -> Unit)? = null
    private var demoWanted = false
    /** Our face is on the watch and ready for turns. */
    private var facing = false
    private var live: Guide.Step.Show? = null

    /** While true, a lost connection is opened again until the user disconnects. */
    var keepConnected = false
        set(on) { field = on; if (!on) main.removeCallbacks(reconnect) }
    private var wanted = false
    private var attempts = 0
    private val reconnect = Runnable { connect() }
    /** Messages that arrived while a face was being sent; the two must not mix. */
    private val waiting = ArrayDeque<() -> Unit>()

    /** For moments when the phone was asleep and the planned attempt did not run. */
    fun nudge() { if (keepConnected && wanted && status == Status.DISCONNECTED) connect() }

    /** Reads today's health data. Waits for another time while directions or a face need the link. */
    fun syncHealth(): Boolean {
        val s = session
        if (status != Status.READY || s == null || syncing || setup != null || live != null || directionsTestRunning) return false
        syncProblem = null
        val round = HealthSync(s::frame, java.time.ZoneId.systemDefault())
        sync = round
        main.postDelayed(syncTimeout, SYNC_LIMIT)
        send(listOf(round.start()))
        onChange?.invoke()
        return true
    }

    private fun advanceSync(packet: ByteArray): List<ByteArray> {
        val round = sync ?: return emptyList()
        val next = round.onPacket(Wire.parse(packet) as? Packet.Framed ?: return emptyList())
        if (round.done) {
            note("Health sync done, ${round.readings.size} readings, ${round.workouts.size} workouts, ${round.routes.size} routes" + if (round.problems.isNotEmpty()) ", unreadable: ${round.problems.joinToString("; ")}" else "")
            android.util.Log.i("WatchLink", "sync: ${round.workouts.size} workouts, ${round.routes.size} routes, unreadable: ${round.problems}")
            stopSync(if (round.unreadable > 0) "Some health data could not be read." else null)
        } else if (next != null) {
            main.removeCallbacks(syncTimeout)
            main.postDelayed(syncTimeout, SYNC_LIMIT)
        }
        return listOfNotNull(next)
    }

    /** Whatever arrived before a sync broke off is still good. */
    private fun stopSync(reason: String?) {
        val round = sync ?: return
        main.removeCallbacks(syncTimeout)
        sync = null
        syncProblem = reason
        if (!round.done) note("Health sync stopped early")
        onHealth?.invoke(round)
        onChange?.invoke()
    }

    /** Connects and stays connected, unless the user has disconnected. */
    fun hold() {
        if (keepConnected) return
        keepConnected = true
        connect()
    }

    private val setupTimeout = Runnable { failSetup("The watch stopped answering while a face was being sent.") }
    private val syncTimeout = Runnable { stopSync("The watch stopped answering during the health sync.") }
    private val timeout = Runnable { end(timeoutMessage()) }
    private val writeTimeout = Runnable { end("The watch stopped responding. Move closer and connect again.") }

    fun connect() {
        if (status != Status.DISCONNECTED) return
        main.removeCallbacks(reconnect)
        wanted = true
        problem = null
        if (adapter == null || !adapter.isEnabled) return end("Turn on Bluetooth, then connect again.")
        retriedConnect = false
        val known = paired()
        if (known != null) return open(known)
        val scanner = adapter.bluetoothLeScanner ?: return end("Turn on Bluetooth, then connect again.")
        note("Searching for $WATCH_NAME")
        move(Status.SEARCHING, 25_000)
        scanner.startScan(
            listOf(ScanFilter.Builder().setDeviceName(WATCH_NAME).build()),
            ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scan
        )
    }

    fun disconnect() {
        wanted = false
        main.removeCallbacks(reconnect)
        stopDemo()
        live = null
        if (status != Status.READY || !restoreFace()) return end(null)
        // Give the watch a moment to go back to its own face first.
        val current = gatt
        main.postDelayed({ if (gatt === current && current != null) end(null) }, 600)
    }

    /** Installs the directions face if needed, then plays a made-up route on it. */
    fun startDirectionsTest() {
        if (status != Status.READY || directionsTestRunning || live != null) return
        note("Directions test started")
        demoWanted = true
        beginSetup()
    }

    fun stopDirectionsTest() {
        if (demoStep < 0) return
        stopDemo()
        restoreFace()
        note("Directions test ended")
    }

    /** Shows a turn now, or as soon as the watch is ready for it. */
    fun showDirections(turn: Guide.Step.Show) {
        if (live?.arrow != turn.arrow) note("Route: ${turn.arrow.name.lowercase().replace('_', ' ')}, ${turn.metres} m")
        live = turn
        stopDemo()
        showLive()
    }

    fun endDirections() {
        if (live == null) return
        live = null
        note("Directions ended")
        if (status == Status.READY && setup == null) restoreFace()
    }

    private fun showLive() {
        val turn = live ?: return
        if (status != Status.READY) return
        if (facing) sendTurn(turn.arrow, turn.metres)
        else if (setup == null && !setupFailed) beginSetup()
    }

    private fun sendTurn(arrow: Directions.Arrow, metres: Int) {
        val s = session ?: return
        send(listOf(Directions.switchOn, s.frame(0x3A, Directions.record(arrow, metres, "", java.time.LocalDateTime.now()))))
    }

    private fun beginSetup() {
        val s = session ?: return
        beforeDirections?.invoke()
        setupFailed = false
        val face = face()
        startSetup(FaceSetup(prefs.getString(faceKey(face), null), face, minOf(241, chunk - 3), frame = s::frame))
    }

    /** Adds the user's face and shows it. The file must have been checked. */
    fun addFace(file: ByteArray, photo: Boolean = false): Boolean {
        val s = session
        if (status != Status.READY || s == null || showingDirections) return false
        addingFace = true; addingPhoto = photo
        startSetup(FaceSetup(null, file, minOf(241, chunk - 3), "face", s::frame))
        onChange?.invoke()
        return true
    }

    private fun startSetup(next: FaceSetup) {
        stopSync(null)
        problem = null
        setup = next
        main.postDelayed(setupTimeout, SETUP_LIMIT)
        send(next.askList())
    }

    /** Goes back to the face from before directions. Remembered, so it also works after a lost connection. */
    private fun restoreFace(): Boolean {
        facing = false
        val s = session ?: return false
        val key = previousKey() ?: return false
        val back = prefs.getString(key, null) ?: return false
        prefs.edit().remove(key).apply()
        send(listOf(s.frame(0x08, FaceList.select(back))))
        return true
    }

    private fun advanceSetup(packet: ByteArray): List<ByteArray> {
        val task = setup ?: return emptyList()
        val wasSettling = task.settling
        val reply = task.onPacket(packet)
        main.removeCallbacks(setupTimeout)
        main.postDelayed(setupTimeout, SETUP_LIMIT)
        when (val now = task.state) {
            FaceSetup.State.Working -> if (task.settling && !wasSettling) {
                note("Face sent, checking")
                main.postDelayed({ if (setup === task) send(task.askList()) }, 1_500)
            }
            is FaceSetup.State.Failed -> failSetup(now.reason)
            is FaceSetup.State.Ready -> {
                val own = addingFace
                stopSetup()
                if (own) {
                    val s = session ?: return reply
                    note("Face added")
                    markPhoto(now.name, addingPhoto)
                    // Directions may have started meanwhile, and take over after this.
                    main.post { if (session === s && live != null) showLive() }
                    return reply + s.setFace(now.name)
                }
                prefs.edit().putString(faceKey(face()), now.name).apply()
                if (now.previous != null) prefs.edit().putString(previousKey(), now.previous).apply()
                val s = session ?: return reply
                facing = true
                val demoNext = demoWanted
                demoWanted = false
                main.post {
                    if (session !== s) return@post
                    if (live != null) showLive()
                    else if (demoNext) { demoStep = 0; demo.run() }
                    else restoreFace()
                }
                return reply + s.frame(0x08, FaceList.select(now.name))
            }
        }
        return reply
    }

    private fun failSetup(reason: String) {
        val own = addingFace
        stopSetup()
        demoWanted = false
        if (!own) setupFailed = true
        queue.clear()
        problem = reason
        note(reason)
    }

    private fun stopSetup() {
        main.removeCallbacks(setupTimeout)
        setup = null
        addingFace = false
        while (waiting.isNotEmpty()) { val next = waiting.removeFirst(); main.post { if (status == Status.READY) next() } }
    }

    private fun stopDemo() {
        main.removeCallbacks(demo)
        demoStep = -1
        demoWanted = false
    }

    private val faceFile by lazy { context.assets.open("directions.iwf").use { it.readBytes() } }
    private fun face() = faceFile

    /** A redrawn face gets a new key, so it is installed again. Kept per watch. */
    private fun faceKey(face: ByteArray) = "face ${gatt?.device?.address} ${face.contentHashCode()}"
    private fun previousKey() = gatt?.device?.address?.let { "previous $it" }

    private val demo = object : Runnable {
        override fun run() {
            val step = ScreenDemo.steps.getOrNull(demoStep) ?: return stopDirectionsTest()
            demoStep++
            main.postDelayed(this, ScreenDemo.STEP_MS.toLong())
            sendTurn(step.first, step.second)
        }
    }

    fun refresh() = send(session?.refresh().orEmpty())

    /** False when the watch is not ready. */
    fun sendMessage(source: String, title: String, text: String, appId: Int? = null, sent: (Int) -> Unit = {}): Boolean {
        val s = session
        if (status != Status.READY || s == null) return false
        val now = { send(if (appId == null) s.sendMessage(source, title, text) else s.sendMessage(source, title, text, appId)); sent(s.lastMessage) }
        if (setup == null) now() else { waiting += now; while (waiting.size > 10) waiting.removeFirst() }
        return true
    }

    /** Changes a setting. False when the watch is not ready. */
    fun change(packets: (Session) -> List<ByteArray>): Boolean {
        val s = session
        if (status != Status.READY || s == null || setup != null) return false
        send(packets(s))
        return true
    }

    fun showWeather(record: ByteArray): Boolean = change { listOf(Directions.switchOn, it.frame(0x3A, record)) }

    /** Android asks the user to confirm. False when it cannot start. */
    fun pairCalls(): Boolean = callAddress?.let { adapter?.getRemoteDevice(it)?.createBond() } == true

    /** The alert usually ends on the watch, which does not tell us. */
    private val findEnds = Runnable { finding = false; onChange?.invoke() }

    fun findWatch(start: Boolean) {
        if (change { listOf(Settings.findWatch(start)) }) finding = start
        main.removeCallbacks(findEnds)
        if (finding) main.postDelayed(findEnds, 20_000)
        onChange?.invoke()
    }

    private val scan = object : ScanCallback() {
        override fun onScanResult(type: Int, result: ScanResult) {
            main.post { if (status == Status.SEARCHING) { stopScan(); pair(result.device) } }
        }
        override fun onScanFailed(code: Int) {
            main.post { if (status == Status.SEARCHING) end("Bluetooth search failed (code $code). Turn Bluetooth off and on.") }
        }
    }

    private fun stopScan() {
        try { adapter?.bluetoothLeScanner?.stopScan(scan) } catch (_: IllegalStateException) { /* Bluetooth is off */ }
    }

    private fun pair(found: BluetoothDevice) {
        if (found.bondState == BluetoothDevice.BOND_BONDED) return open(found)
        device = found
        note("Found the watch, pairing")
        move(Status.PAIRING, 60_000)
        // A system broadcast, so it still arrives with a receiver that is closed to other apps.
        val filter = IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(bonds, filter, Context.RECEIVER_EXPORTED)
        else context.registerReceiver(bonds, filter)
        receiving = true
        if (found.bondState == BluetoothDevice.BOND_NONE && !found.createBond()) end("Pairing could not start. Try again.")
    }

    private val bonds = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action != BluetoothDevice.ACTION_BOND_STATE_CHANGED || status != Status.PAIRING) return
            @Suppress("DEPRECATION")
            val d = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
            if (d == null || d != device) return
            when (i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1)) {
                BluetoothDevice.BOND_BONDED -> { stopReceiving(); open(d) }
                BluetoothDevice.BOND_NONE -> end("Pairing was declined or failed. Accept it on both the phone and the watch.")
            }
        }
    }

    private fun stopReceiving() {
        if (receiving) context.unregisterReceiver(bonds)
        receiving = false
    }

    private fun open(target: BluetoothDevice) {
        device = target
        note("Connecting")
        move(Status.CONNECTING, 40_000)
        gatt = target.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, main)
        if (gatt == null) end("The connection could not start. Turn Bluetooth off and on.")
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, code: Int, state: Int) {
            if (g !== gatt) return
            if (state == BluetoothProfile.STATE_CONNECTED && code == BluetoothGatt.GATT_SUCCESS) {
                if (!g.requestMtu(247)) g.discoverServices()
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                note("Bluetooth closed the link (code $code)")
                val target = device
                // First attempts often fail on Android for no lasting reason.
                if (status == Status.CONNECTING && session == null && !retriedConnect && target != null) {
                    retriedConnect = true
                    g.close()
                    gatt = null
                    main.postDelayed({ if (status == Status.CONNECTING && gatt == null) open(target) }, 800)
                } else end(if (status == Status.READY) "The watch disconnected." else CLOSED)
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, code: Int) {
            if (g !== gatt) return
            if (code == BluetoothGatt.GATT_SUCCESS) chunk = maxOf(20, mtu - 3)
            if (writeTo == null) g.discoverServices()
        }

        override fun onServicesDiscovered(g: BluetoothGatt, code: Int) {
            if (g !== gatt || writeTo != null) return
            val service = g.getService(uuid("0af0"))
            val notify = service?.getCharacteristic(uuid("0af7"))
            val cccd = notify?.getDescriptor(uuid("2902"))
            val write = service?.getCharacteristic(uuid("0af6"))
            if (code != BluetoothGatt.GATT_SUCCESS || notify == null || cccd == null || write == null)
                return end("This watch does not offer the expected connection. Nothing was sent to it.")
            writeTo = write
            g.setCharacteristicNotification(notify, true)
            val on = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            val ok = if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(cccd, on) == BluetoothStatusCodes.SUCCESS
            else @Suppress("DEPRECATION") { cccd.value = on; g.writeDescriptor(cccd) }
            if (!ok) end("The watch refused the connection setup. Try again.")
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, code: Int) {
            if (g !== gatt || session != null) return
            if (code != BluetoothGatt.GATT_SUCCESS) return end("The watch refused the connection setup (code $code). Try again.")
            note("Connected, identifying to the watch")
            val s = Session(loadAuth(g.device.address))
            s.onFindPhone = { onFindPhone?.invoke(it) }
            s.onReply = { message, which -> onReply?.invoke(message, which) == true }
            s.onMedia = { button, value -> onMedia?.invoke(button, value) }
            session = s
            send(s.start())
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, code: Int) {
            if (g !== gatt) return
            main.removeCallbacks(writeTimeout)
            writing = false
            if (code != BluetoothGatt.GATT_SUCCESS) return end("Sending failed (code $code).")
            pump()
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) = received(g, value)

        @Deprecated("Used by Android 12 and older")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < 33) received(g, c.value?.copyOf() ?: return)
        }
    }

    private fun received(g: BluetoothGatt, value: ByteArray) {
        val s = session
        if (g !== gatt || s == null) return
        val packet = reassembler.accept(value) ?: return
        when (val p = Wire.parse(packet)) {
            is Packet.Short -> if ((p.group != FaceUpload.MARKER || p.key != 2) && !(p.group == 3 && p.key == 0x2D)) note("← %02x %02x, %d bytes".format(p.group, p.key, packet.size))
            is Packet.Framed -> note("← frame %04x, %d bytes".format(p.cmd, packet.size) + answer(p.cmd == 0x3A, p.payload))
            null -> note("← unreadable, ${packet.size} bytes")
        }
        val reply = s.onPacket(packet) + advanceSetup(packet) + advanceSync(packet)
        saveAuth(g.device.address, s.auth)
        if (s.state == Session.State.REFUSED) {
            wanted = false
            return end("The watch refused to pair. Remove it from realme Link first, then connect again.")
        }
        if (s.state == Session.State.READY && status != Status.READY) {
            note("The watch accepted this phone")
            wanted = true
            attempts = 0
            move(Status.READY, null)
            main.post { if (session === s) { if (live != null) showLive() else restoreFace() } }
        }
        send(reply)
        (Wire.parse(packet) as? Packet.Short)?.let {
            if (it.group == 2 && it.key == 0x07) onFeatures?.invoke()
            if (it.group == 2 && it.key == 0x05) s.battery?.let { level -> onBattery?.invoke(level) }
        }
        onChange?.invoke()
    }

    /** The watch's answer to directions, which says whether it took them. Other answers may be private. */
    private fun answer(show: Boolean, payload: ByteArray) =
        if (show) ": " + payload.take(8).joinToString(" ") { "%02x".format(it) } else ""

    private fun send(packets: List<ByteArray>) {
        for (p in packets) {
            check(Outgoing.isAllowed(p)) { "Blocked a command that is not on the allowed list" }
            // A face is hundreds of pieces; only its other steps are worth a line. The switch goes with every turn.
            if ((p[0] != FaceUpload.MARKER.toByte() || p[1] != 2.toByte()) && !p.contentEquals(Directions.switchOn)) note("→ " + Outgoing.describe(p))
            queue += Wire.split(p, chunk)
        }
        pump()
    }

    private fun pump() {
        val g = gatt ?: return
        val c = writeTo ?: return
        if (writing) return
        val next = queue.pollFirst() ?: return
        writing = true
        main.postDelayed(writeTimeout, 6_000)
        val ok = if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(c, next, c.writeType) == BluetoothStatusCodes.SUCCESS
        else @Suppress("DEPRECATION") { c.value = next; g.writeCharacteristic(c) }
        if (!ok) end("Sending failed. Connect again.")
    }

    /** Closes everything and returns to the start. */
    private fun end(message: String?) {
        if (status == Status.SEARCHING) stopScan()
        stopReceiving()
        main.removeCallbacks(timeout)
        main.removeCallbacks(writeTimeout)
        stopSync(null)
        stopSetup()
        stopDemo()
        facing = false; setupFailed = false; finding = false
        gatt?.run { disconnect(); close() }
        gatt = null; writeTo = null; session = null; device = null
        queue.clear(); reassembler.reset(); writing = false; chunk = 20
        problem = message
        note(message ?: "Disconnected")
        move(Status.DISCONNECTED, null)
        if (message != null && keepConnected && wanted && (paired() != null || !adapterOn())) {
            val wait = minOf(300, 5 shl minOf(attempts++, 6))
            note("Trying again in $wait seconds")
            main.postDelayed(reconnect, wait * 1_000L)
        }
    }

    private fun move(to: Status, limitMs: Long?) {
        status = to
        main.removeCallbacks(timeout)
        if (limitMs != null) main.postDelayed(timeout, limitMs)
        onChange?.invoke()
    }

    private fun adapterOn() = adapter?.isEnabled == true
    /** Not the entry for calls, which can have the same name but cannot carry our connection. */
    private fun paired() = adapter?.bondedDevices?.firstOrNull { it.name == WATCH_NAME && it.type != BluetoothDevice.DEVICE_TYPE_CLASSIC }

    private fun timeoutMessage() = when (status) {
        Status.SEARCHING -> "Could not find the watch. Disconnect it from realme Link, keep it close and wake its screen." +
            if (Build.VERSION.SDK_INT < 31) " Location must also be on." else ""
        Status.PAIRING -> "Pairing took too long. Try again and accept it on both devices."
        else -> CLOSED
    }

    private fun note(line: String) {
        log += "${clock.format(Date())}  $line"
        while (log.size > 200) log.removeFirst()
        onChange?.invoke()
    }

    private fun loadAuth(address: String): ByteArray? =
        prefs.getString(address, null)?.let { Base64.getDecoder().decode(it) }?.takeIf { it.size == 12 }

    private fun saveAuth(address: String, auth: ByteArray?) {
        val text = auth?.let { Base64.getEncoder().encodeToString(it) }
        if (text != prefs.getString(address, null)) prefs.edit().putString(address, text).apply()
    }

    private companion object {
        const val SETUP_LIMIT = 20_000L
        const val SYNC_LIMIT = 30_000L
        const val WATCH_NAME = "realme Watch 5"
        const val CLOSED = "The watch did not complete the connection. Close realme Link, or turn off its Bluetooth access, then try again."
        fun uuid(short: String): UUID = UUID.fromString("0000$short-0000-1000-8000-00805f9b34fb")
    }
}
