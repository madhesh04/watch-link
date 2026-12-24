package com.madhesh.watchlink.protocol

/** Decides what to say to the watch. Knows nothing about Bluetooth. */
class Session(savedAuth: ByteArray?, private val clock: () -> Long = System::currentTimeMillis) {
    enum class State { PAIRING, READY, REFUSED }

    var state = State.PAIRING; private set
    var battery: Int? = null; private set
    var firmware: String? = null; private set
    /** Brightness as the watch last reported it. */
    var display: Settings.Display? = null; private set
    /** Which movements start a workout, as the watch last reported it. */
    var detection: Detection? = null; private set
    /** The watch's alarms, as it last reported them. */
    var alarms: AlarmTable? = null; private set
    var faces: FaceList? = null; private set
    /** How many contacts the watch has room for. */
    var contactRoom: Int? = null; private set
    /** Whether the watch took the last list of contacts; null while it is still being sent. */
    var contactsTaken: Boolean? = null; private set
    /** The watch's second Bluetooth address, which carries calls. */
    var callAddress: String? = null; private set
    /** A quick reply was picked: the message's number and which reply, from 0. Returns whether it was sent. */
    var onReply: ((Int, Int) -> Boolean)? = null
    /** A button or the volume on the watch's music screen. */
    var onMedia: ((Int, Int) -> Unit)? = null
    /** The number of the message sent last. */
    val lastMessage get() = messageId
    /** The watch's second feature table. */
    var features: ByteArray? = null; private set
    /** True when the watch asks to ring the phone, false when it asks to stop. */
    var onFindPhone: ((Boolean) -> Unit)? = null

    /** The credential the watch last accepted; null means a saved one should be forgotten. */
    var auth: ByteArray? = savedAuth; private set

    private var offered: ByteArray? = null
    private var retried = false
    private val registered = mutableSetOf<Int>()
    private var seq = 0
    private var contacts: List<Contact> = emptyList()
    private var contactsDone = -1
    private var lastPick: ByteArray? = null
    private var lastPickAt = 0L
    private var messageId = (System.currentTimeMillis() / 1000).toInt()

    fun start(): List<ByteArray> = auth?.let(::offer) ?: askToPair()

    fun onPacket(data: ByteArray): List<ByteArray> {
        val p = when (val any = Wire.parse(data)) {
            is Packet.Framed -> return onFrame(any)
            is Packet.Short -> any
            null -> return emptyList()
        }
        return when (p.group shl 8 or p.key) {
            0x0401 -> onChallenge(p.payload)
            0x0405 -> onVerdict(p.payload)
            0x0205 -> { if (p.payload.size >= 5 && p.payload.u8(4) <= 100) battery = p.payload.u8(4); emptyList() }
            0x02EB -> { if (p.payload.size >= 3) firmware = (0..2).joinToString(".") { "${p.payload.u8(it)}" }; emptyList() }
            0x0207 -> { if (p.payload.isNotEmpty()) features = p.payload; emptyList() }
            0x02B0 -> { display = Settings.Display.parse(p.payload) ?: display; emptyList() }
            0x02EA -> { detection = Detection.parse(p.payload) ?: detection; emptyList() }
            0x0702 -> { if (state == State.READY) onFindPhone?.invoke(p.payload.firstOrNull() != 1.toByte()); emptyList() }
            0x0204 -> {
                if (p.payload.size >= 12) callAddress = (6..11).map { p.payload.u8(it) }.takeIf { it.any { b -> b != 0 } }?.joinToString(":") { "%02X".format(it) }
                emptyList()
            }
            0x02F9 -> { if (p.payload.size >= 2) contactRoom = p.payload.u16(0); emptyList() }
            0x0701 -> { if (state == State.READY && p.payload.isNotEmpty()) onMedia?.invoke(p.payload.u8(0), if (p.payload.size > 1) p.payload.u8(1) else 0); emptyList() }
            0x0760 -> onPick(p.payload)
            // The watch expects its event back, minus the address it adds after 12 bytes.
            0x0740 -> listOf(Wire.short(0x07, 0x40, p.payload.copyOf(minOf(12, p.payload.size)))) +
                if (p.payload.size > 2 && p.payload.u8(0) == 0 && p.payload.u8(2) == 1) listOf(askAlarms()) else emptyList()
            else -> emptyList()
        }
    }

    private fun onFrame(p: Packet.Framed): List<ByteArray> {
        when (p.cmd) {
            0x0F -> alarms = AlarmTable.parse(p.payload) ?: alarms
            0x31 -> faces = FaceList.parse(p.payload) ?: faces
            0x39 -> return onContacts(p.payload)
        }
        return emptyList()
    }

    private fun askAlarms() = frame(0x0F, byteArrayOf(0))

    /** What the pages for alarms, contacts and calls need to know. */
    fun askExtras() = if (state != State.READY) emptyList() else
        listOf(Wire.short(0x02, 0x02), Wire.short(0x02, 0x04), Wire.short(0x02, 0xF9), askAlarms())
    fun askFaces() = listOf(frame(0x31, ByteArray(0)))

    /** Sends the whole table and reads back what the watch made of it. */
    fun setAlarms(to: AlarmTable) = listOf(frame(0x0E, to.payload()), askAlarms())
    fun setFace(name: String) = listOf(frame(0x08, FaceList.select(name))) + askFaces()
    fun deleteFace(name: String) = listOf(frame(0x08, FaceList.delete(name))) + askFaces()
    fun sendReplies(texts: List<String>) = listOf(frame(0x0FFF, Extras.replies(texts)))

    /** Replaces the watch's contacts. The rest follow as the watch asks for them. */
    fun sendContacts(all: List<Contact>): List<ByteArray> {
        contacts = all; contactsDone = 0; contactsTaken = null
        return listOf(frame(0x39, Extras.contacts(all, 0)))
    }

    private fun onContacts(p: ByteArray): List<ByteArray> {
        if (p.size < 6 || contactsDone < 0) return emptyList()
        val done = p.u8(4)
        val taken = p.u8(1) == 0
        if (taken && done < contacts.size && done > contactsDone) { contactsDone = done; return listOf(frame(0x39, Extras.contacts(contacts, done))) }
        contactsDone = -1
        contactsTaken = taken && done >= contacts.size
        return emptyList()
    }

    /** The watch repeats a pick when it gets the answer; that must not send the reply twice. */
    private fun onPick(p: ByteArray): List<ByteArray> {
        if (state != State.READY || p.size < 7) return emptyList()
        val pick = p.copyOf(7)
        if (lastPick.contentEquals(pick) && clock() - lastPickAt < 3_000) return emptyList()
        lastPick = pick; lastPickAt = clock()
        val sent = onReply?.invoke(pick.i32(2), pick.u8(6) - 1) == true
        return listOf(Wire.short(0x07, 0x60, byteArrayOf(if (sent) 1 else 0) + pick))
    }

    fun refresh(): List<ByteArray> =
        if (state == State.READY) listOf(Wire.short(0x02, 0x05), Wire.short(0x02, 0xEB)) else emptyList()

    /** Changes brightness and reads back what the watch made of it. */
    fun setDisplay(to: Settings.Display) = listOf(to.packet(), Wire.short(0x02, 0xB0))

    fun setDetection(to: Detection) = listOf(to.packet(), Wire.short(0x02, 0xEA))

    fun sendMessage(source: String, title: String, text: String, appId: Int = APP_ID): List<ByteArray> {
        if (state != State.READY) return emptyList()
        val out = mutableListOf<ByteArray>()
        if (registered.add(appId)) out += Wire.framed(0x3C, nextSeq(), Messages.registerApp(appId))
        out += Wire.framed(0x60, nextSeq(), Messages.notification(++messageId, appId, source, title, text))
        return out
    }

    /** Wraps a longer command with the next sequence number. */
    fun frame(cmd: Int, payload: ByteArray) = Wire.framed(cmd, nextSeq(), payload)

    private fun askToPair() = listOf(Wire.short(0x04, 0x01, byteArrayOf(2, 2, 1, 3)))

    private fun offer(answer: ByteArray): List<ByteArray> {
        offered = answer
        return listOf(Wire.short(0x04, 0x05, le16(answer.size) + answer))
    }

    /** Challenge: status, length, address(6), nonce(6). Answer: nonce, address xor nonce. */
    private fun onChallenge(p: ByteArray): List<ByteArray> {
        if (state != State.PAIRING) return emptyList()
        if (p.isNotEmpty() && p[0] != 0.toByte()) { state = State.REFUSED; return emptyList() }
        if (p.size < 15 || p.u16(1) < 12) return emptyList()
        val address = p.copyOfRange(3, 9)
        val nonce = p.copyOfRange(9, 15)
        return offer(nonce + ByteArray(6) { (address[it].toInt() xor nonce[it].toInt()).toByte() })
    }

    private fun onVerdict(p: ByteArray): List<ByteArray> {
        if (state != State.PAIRING || p.isEmpty()) return emptyList()
        if (p[0] == 0.toByte()) {
            auth = offered
            state = State.READY
            return refresh() + Wire.short(0x02, 0x07) + Wire.short(0x02, 0xB0) + Wire.short(0x02, 0xEA)
        }
        auth = null
        if (retried) { state = State.REFUSED; return emptyList() }
        retried = true
        return askToPair()
    }

    private fun nextSeq(): Int { seq = (seq + 1) and 0xFFFF; return seq }

    private companion object { const val APP_ID = 0x1D57 }
}
