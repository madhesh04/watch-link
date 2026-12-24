package com.madhesh.watchlink.protocol

/**
 * The only commands this app may send. Everything passes through here just before Bluetooth, so
 * firmware and restart commands cannot leave the phone even by mistake. Settings are listed
 * one by one: time, units and language, find phone, raise to wake, brightness, weather display,
 * music, step goal, workout detection, heart-rate measuring, and the move and drink reminders.
 */
object Outgoing {
    private val SHORT = setOf(0x0401, 0x0405, 0x0205, 0x02EB, 0x0740, 0x0207, 0x02B0, 0x02EA, 0x0204, 0x02F9, 0x0202)
    /** Settings, with the only data lengths they may have. */
    private val SETTINGS = mapOf(0x0301 to setOf(8, 14), 0x0311 to setOf(13), 0x0326 to setOf(4), 0x0328 to setOf(7),
        0x0332 to setOf(10), 0x0604 to setOf(4), 0x0303 to setOf(15), 0x0349 to setOf(10), 0x0324 to setOf(16), 0x0347 to setOf(15), 0x0360 to setOf(13),
        0x032A to setOf(2), 0x0601 to setOf(4), 0x0760 to setOf(8))
    private val FRAMED = setOf(0x003C, 0x0060, 0x0031, 0x003A)

    fun isAllowed(packet: ByteArray): Boolean = when (val p = Wire.parse(packet)) {
        is Packet.Short -> (p.group shl 8 or p.key) in SHORT || p.payload.size in SETTINGS[p.group shl 8 or p.key].orEmpty() ||
            packet.contentEquals(Directions.switchOn) ||
            p.group == FaceUpload.MARKER && FaceUpload.isAllowed(p.key, p.payload)
        is Packet.Framed -> p.cmd in FRAMED || p.cmd == 0x08 && FaceList.isAllowed(p.payload) ||
            Health.isAllowed(p.cmd, p.payload) || Extras.isAllowed(p.cmd, p.payload)
        null -> false
    }

    /** Log text. Never includes the pairing credential or what a message says. */
    fun describe(packet: ByteArray): String = when (val p = Wire.parse(packet)) {
        is Packet.Short -> when (p.group shl 8 or p.key) {
            0x0401 -> "ask to pair"
            0x0405 -> "pairing answer (hidden)"
            0x0202 -> "ask the limits"
            0x0205 -> "ask battery"
            0x02EB -> "ask firmware version"
            0x0207 -> "ask what the watch supports"
            0x02EA -> "ask workout detection"
            0x0349 -> "set workout detection"
            0x02B0 -> "ask brightness"
            0x0301 -> "set the time"
            0x0311 -> "set units, clock and language"
            0x0326 -> "set find phone"
            0x0328 -> "set raise to wake"
            0x0332 -> "set brightness"
            0x0303 -> "set step goal"
            0x0324 -> "set heart-rate measuring"
            0x0347 -> "set move reminder"
            0x0360 -> "set drink reminder"
            0x0604 -> "find watch"
            0x0204 -> "ask for the call address"
            0x02F9 -> "ask for room for contacts"
            0x032A -> "turn on music"
            0x0601 -> "music screen"
            0x0760 -> "say whether the reply was sent"
            0x032D -> "turn on weather display"
            0x0740 -> "acknowledge watch event"
            else -> if (p.group == FaceUpload.MARKER) "face file, step ${p.key}" else "unknown"
        }
        is Packet.Framed -> when (p.cmd) {
            0x3C -> "register this app"
            Health.TYPES, Health.DATA -> "health sync"
            0x08 -> "show a face"
            0x31 -> "ask which faces are installed"
            0x3A -> "directions or weather"
            0x0E -> "set alarms"
            0x0F -> "ask alarms"
            0x0FFF -> "set quick replies"
            0x39 -> "set contacts"
            0x0A -> "now playing"
            else -> "message"
        } + ", ${packet.size} bytes"
        null -> "invalid"
    }
}
