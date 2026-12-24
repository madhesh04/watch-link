package com.madhesh.watchlink.protocol

/** [minutes] from midnight. [days] has a bit per weekday, Monday first; none means it rings once. */
data class Alarm(val on: Boolean, val minutes: Int, val days: Int, val name: String)

/**
 * The watch's alarms. It always takes the whole table, with the slots numbered from 1. A watch that never had
 * an alarm sends blank slots that are all numbered 0; sent back like that, they wipe out the new alarm.
 */
class AlarmTable private constructor(private val slots: List<ByteArray>) {
    val alarms = slots.map { r ->
        if (r.u8(1) != IN_USE) null
        else Alarm(r.u8(5) and 1 != 0, (r.u8(3) * 60 + r.u8(4)).coerceAtMost(1439), r.u8(5) shr 1, String(r, NAME_AT, NAME).substringBefore('\u0000'))
    }
    /** The first empty slot, or -1. */
    val free get() = alarms.indexOf(null)

    /** Null empties the slot. */
    fun with(slot: Int, alarm: Alarm?) = AlarmTable(slots.mapIndexed { i, old ->
        if (i != slot) old else {
            val r = if (alarm == null || old.u8(1) != IN_USE) empty(i) else old.copyOf()
            if (alarm != null) {
                r[1] = IN_USE.toByte()
                r[3] = (alarm.minutes / 60).toByte(); r[4] = (alarm.minutes % 60).toByte()
                r[5] = ((alarm.days and 0x7F shl 1) or if (alarm.on) 1 else 0).toByte()
                Messages.fit(alarm.name, NAME).toByteArray().copyOf(NAME).copyInto(r, NAME_AT)
            }
            r
        }
    })

    fun payload() = slots.fold(byteArrayOf(0, slots.size.toByte())) { all, r -> all + r }

    companion object {
        private const val SIZE = 34
        private const val NAME = 24
        private const val NAME_AT = 10
        private const val IN_USE = 0x55

        private fun empty(slot: Int) = ByteArray(SIZE).also { it[0] = (slot + 1).toByte(); it[1] = 0xAA.toByte(); it[7] = 10; it[9] = 3 }
        fun isWhole(p: ByteArray) = p.size > 2 && p[0] == 0.toByte() && p.size == 2 + p.u8(1) * SIZE
        fun parse(p: ByteArray): AlarmTable? {
            if (p.size < 2 || p.u8(1) == 0 || p.size < 2 + p.u8(1) * SIZE) return null
            return AlarmTable(List(p.u8(1)) {
                val r = p.copyOfRange(2 + it * SIZE, 2 + (it + 1) * SIZE)
                if (r[0] == 0.toByte() && r.u8(1) != IN_USE) empty(it) else r.also { r -> r[0] = (it + 1).toByte() }
            })
        }
    }
}

data class Contact(val name: String, val number: String) {
    companion object {
        const val NUMBER_MAX = 15

        /** Only digits and a leading plus. Null when nothing is left or it is too long; a cut number would call someone else. */
        fun number(text: String) = text.filter { it in '0'..'9' }.takeIf { it.isNotEmpty() }
            ?.let { if (text.trim().startsWith("+")) "+$it" else it }?.takeIf { it.length <= NUMBER_MAX }
    }
}

/** Quick replies, favourite contacts and music. */
object Extras {
    const val REPLIES_MAX = 10
    const val REPLY_BYTES = 68
    private const val REPLY = 71
    private const val CONTACT = 49
    const val CONTACTS_AT_ONCE = 10
    private const val MUSIC = 139
    private const val MUSIC_TEXT = 64
    const val VOLUME_STEPS = 15

    fun replies(texts: List<String>): ByteArray {
        val kept = texts.take(REPLIES_MAX)
        val out = ByteArray(2 + kept.size * REPLY)
        out[1] = kept.size.toByte()
        kept.forEachIndexed { i, text ->
            val at = 2 + i * REPLY
            val b = Messages.fit(text, REPLY_BYTES).toByteArray()
            out[at] = (i + 1).toByte(); out[at + 2] = b.size.toByte()
            b.copyInto(out, at + 3)
        }
        return out
    }

    fun contacts(all: List<Contact>, done: Int): ByteArray {
        val part = all.drop(done).take(CONTACTS_AT_ONCE)
        val out = ByteArray(5 + part.size * CONTACT)
        byteArrayOf(0x10, 1, all.size.toByte(), done.toByte(), part.size.toByte()).copyInto(out)
        part.forEachIndexed { i, c ->
            val at = 5 + i * CONTACT
            val number = Messages.fit(c.number, Contact.NUMBER_MAX).toByteArray(); val name = Messages.fit(c.name, 32).toByteArray()
            out[at] = number.size.toByte(); number.copyInto(out, at + 1)
            out[at + 16] = name.size.toByte(); name.copyInto(out, at + 17)
        }
        return out
    }

    /** Times in seconds. */
    data class Track(val title: String, val artist: String, val playing: Boolean, val position: Int, val duration: Int)

    /** Null means nothing is playing. */
    fun music(t: Track?, volume: Int): ByteArray {
        val out = ByteArray(MUSIC)
        if (t == null) { out[0] = 3; return out }
        out[0] = if (t.playing) 1 else 2
        le16(t.position.coerceIn(0, 0xFFFF)).copyInto(out, 1); le16(t.duration.coerceIn(0, 0xFFFF)).copyInto(out, 3)
        fun text(at: Int, s: String) { val b = Messages.fit(s, MUSIC_TEXT).toByteArray(); le16(b.size).copyInto(out, at); b.copyInto(out, at + 2) }
        text(5, t.title); text(73, t.artist)
        out[71] = VOLUME_STEPS.toByte(); out[72] = volume.toByte()
        return out
    }

    val musicOn = Wire.short(0x03, 0x2A, byteArrayOf(0xAA.toByte(), 0x55))
    fun musicScreen(open: Boolean) = Wire.short(0x06, 0x01, byteArrayOf(if (open) 0 else 1, 0, 0, 0))

    /** Only whole, well-formed lists may leave the phone, because each one replaces what the watch has. */
    fun isAllowed(cmd: Int, p: ByteArray) = when (cmd) {
        0x0E -> AlarmTable.isWhole(p)
        0x0F -> p.size == 1 && p[0] == 0.toByte()
        0x0FFF -> p.size >= 2 && p[0] == 0.toByte() && p.u8(1) <= REPLIES_MAX && p.size == 2 + p.u8(1) * REPLY
        0x39 -> p.size >= 5 && p[0] == 0x10.toByte() && p[1] == 1.toByte() && p.u8(4) <= CONTACTS_AT_ONCE && p.size == 5 + p.u8(4) * CONTACT
        0x0A -> p.size == MUSIC
        else -> false
    }
}
