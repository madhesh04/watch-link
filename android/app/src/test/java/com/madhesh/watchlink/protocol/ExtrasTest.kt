package com.madhesh.watchlink.protocol

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class ExtrasTest {
    private var now = 0L
    private fun ready() = Session(ByteArray(12)) { now }.also { it.start(); it.onPacket(hex("0405 00")) }
    private fun payload(p: ByteArray) = (Wire.parse(p) as Packet.Framed).payload

    private fun slot(n: Int, use: Int, h: Int, m: Int, repeat: Int, name: String, extra: Int = 7) =
        ByteArray(34).also { b ->
            b[0] = n.toByte(); b[1] = use.toByte(); b[2] = extra.toByte(); b[3] = h.toByte(); b[4] = m.toByte(); b[5] = repeat.toByte(); b[7] = 5; b[9] = 2
            name.toByteArray().copyInto(b, 10)
        }
    private val table = byteArrayOf(0, 3) + slot(1, 0x55, 7, 30, 0b00111111, "Work") + slot(2, 0xAA, 0, 0, 0, "") + slot(3, 0x55, 22, 5, 0, "")

    @Test fun alarmsAreRead() {
        val t = AlarmTable.parse(table)!!
        assertEquals(listOf(Alarm(true, 7 * 60 + 30, 0b0011111, "Work"), null, Alarm(false, 22 * 60 + 5, 0, "")), t.alarms)
        assertNull(AlarmTable.parse(table.copyOf(table.size - 1))); assertNull(AlarmTable.parse(byteArrayOf(0))); assertNull(AlarmTable.parse(byteArrayOf(0, 0)))
    }

    @Test fun changingOneAlarmLeavesTheOthersAsTheyWere() {
        val out = AlarmTable.parse(table)!!.with(0, Alarm(false, 6 * 60, 0x7F, "Up")).payload()
        assertArrayEquals(slot(1, 0x55, 6, 0, 0xFE, "Up"), out.copyOfRange(2, 36))
        assertArrayEquals(table.copyOfRange(36, table.size), out.copyOfRange(36, out.size))
        assertTrue(Outgoing.isAllowed(Wire.framed(0x0E, 1, out)))
    }

    @Test fun alarmsAreAddedAndRemoved() {
        val t = AlarmTable.parse(table)!!
        assertEquals(1, t.free)
        val added = t.with(1, Alarm(true, 61, 0, "ééééééééééééé"))
        assertEquals(Alarm(true, 61, 0, "éééééééééééé"), added.alarms[1]); assertEquals(-1, added.free)
        assertArrayEquals(byteArrayOf(2, 0xAA.toByte(), 0, 0, 0, 0, 0, 10, 0, 3) + ByteArray(24), added.with(1, null).payload().copyOfRange(36, 70))
    }

    @Test fun alarmChangesOnTheWatchAreReadAgain() {
        val s = ready()
        s.onPacket(Wire.framed(0x0F, 1, table)); assertEquals(3, s.alarms!!.alarms.size)
        s.onPacket(Wire.framed(0x0F, 1, byteArrayOf(0, 9))); assertEquals(3, s.alarms!!.alarms.size)
        val out = s.onPacket(hex("0740 00 00 01 00"))
        assertEquals(2, out.size); assertEquals(0x0F, (Wire.parse(out[1]) as Packet.Framed).cmd)
        assertEquals(1, s.onPacket(hex("0740 00 00 02 00")).size)
        val sent = s.setAlarms(s.alarms!!)
        assertEquals(listOf(0x0E, 0x0F), sent.map { (Wire.parse(it) as Packet.Framed).cmd }); assertTrue(sent.all(Outgoing::isAllowed))
    }

    @Test fun repliesAreSentAsNumberedSlots() {
        val p = Extras.replies(listOf("OK", "x".repeat(80)))
        assertEquals(2 + 2 * 71, p.size); assertArrayEquals(byteArrayOf(0, 2, 1, 0, 2, 'O'.code.toByte(), 'K'.code.toByte(), 0), p.copyOf(8))
        assertEquals(2, p[73].toInt()); assertEquals(68, p[75].toInt())
        assertTrue(Outgoing.isAllowed(Wire.framed(0xFFF, 1, p))); assertFalse(Outgoing.isAllowed(Wire.framed(0xFFF, 1, p.copyOf(100))))
        assertEquals(2 + 10 * 71, Extras.replies(List(12) { "a" }).size)
    }

    @Test fun aPickIsPassedOnOnceAndAnswered() {
        val s = ready(); val picks = mutableListOf<Pair<Int, Int>>(); var works = true
        s.onReply = { id, slot -> picks += id to slot; works }
        val pick = "0000 78563412 02"
        assertArrayEquals(hex("0760 01 $pick"), s.onPacket(hex("0760 $pick")).single())
        assertEquals(listOf(0x12345678 to 1), picks)
        now = 1000; assertTrue(s.onPacket(hex("0760 $pick")).isEmpty()); assertEquals(1, picks.size)
        now = 9000; works = false
        assertArrayEquals(hex("0760 00 $pick"), s.onPacket(hex("0760 $pick")).single()); assertEquals(2, picks.size)
        assertTrue(s.onPacket(hex("0760 0000")).isEmpty())
        assertTrue(Outgoing.isAllowed(hex("0760 01 $pick")))
    }

    @Test fun messagesTellTheirNumber() {
        val s = ready(); s.sendMessage("a", "b", "c"); val first = s.lastMessage
        val p = payload(s.sendMessage("a", "b", "c").last())
        assertEquals(first + 1, s.lastMessage); assertArrayEquals(le32(s.lastMessage), p.copyOfRange(6, 10))
    }

    @Test fun contactsGoTenAtATime() {
        val s = ready()
        assertNull(s.contactRoom); s.onPacket(hex("02f9 0f00 0000")); assertEquals(15, s.contactRoom)
        val first = payload(s.sendContacts(List(12) { Contact("Name $it", "+9198765432$it") }).single())
        assertArrayEquals(byteArrayOf(0x10, 1, 12, 0, 10, 12), first.copyOf(6)); assertEquals(5 + 10 * 49, first.size)
        assertEquals("+91987654320", String(first, 6, 12)); assertEquals(6, first[21].toInt()); assertEquals("Name 0", String(first, 22, 6))
        val next = s.onPacket(Wire.framed(0x39, 1, byteArrayOf(0x10, 0, 1, 12, 10, 10))).single()
        assertArrayEquals(byteArrayOf(0x10, 1, 12, 10, 2), payload(next).copyOf(5)); assertTrue(Outgoing.isAllowed(next))
        assertNull(s.contactsTaken)
        assertTrue(s.onPacket(Wire.framed(0x39, 1, byteArrayOf(0x10, 0, 1, 12, 12, 2))).isEmpty()); assertEquals(true, s.contactsTaken)
    }

    @Test fun refusedOrStuckContactsStop() {
        for (answer in listOf(byteArrayOf(0x10, 3, 1, 12, 0, 0), byteArrayOf(0x10, 0, 1, 12, 0, 0))) {
            val s = ready(); s.sendContacts(List(12) { Contact("a", "1") })
            assertTrue(s.onPacket(Wire.framed(0x39, 1, answer)).isEmpty()); assertEquals(false, s.contactsTaken)
        }
        assertTrue(Outgoing.isAllowed(ready().sendContacts(emptyList()).single()))
    }

    @Test fun phoneNumbersAreCleanedOrRefused() {
        assertEquals("+919876543210", Contact.number("+91 98765-43210")); assertEquals("100", Contact.number("(100)"))
        assertNull(Contact.number("1234567890123456")); assertNull(Contact.number("abc"))
    }

    @Test fun musicRecord() {
        val p = Extras.music(Extras.Track("Song", "Band", true, 65, 300), 7)
        assertEquals(139, p.size); assertArrayEquals(byteArrayOf(1, 65, 0, 0x2C, 1, 4, 0) + "Song".toByteArray(), p.copyOf(11))
        assertArrayEquals(byteArrayOf(15, 7, 4, 0) + "Band".toByteArray(), p.copyOfRange(71, 79))
        assertArrayEquals(byteArrayOf(3) + ByteArray(138), Extras.music(null, 7))
        for (ok in listOf(Wire.framed(0x0A, 1, p), Extras.musicScreen(true), Extras.musicScreen(false), Extras.musicOn)) assertTrue(Outgoing.isAllowed(ok))
        assertFalse(Outgoing.isAllowed(Wire.framed(0x0A, 1, ByteArray(20))))
    }

    @Test fun mediaButtonsAndCallAddress() {
        val s = ready(); val seen = mutableListOf<Pair<Int, Int>>(); s.onMedia = { a, b -> seen += a to b }
        s.onPacket(hex("0701 0f 50")); s.onPacket(hex("0701 01")); assertEquals(listOf(15 to 80, 1 to 0), seen)
        s.onPacket(hex("0204 010203040506 A1B2C3D4E5F6")); assertEquals("A1:B2:C3:D4:E5:F6", s.callAddress)
        val t = ready(); t.onPacket(hex("0204 010203040506 000000000000")); assertNull(t.callAddress)
        assertTrue(s.askExtras().all(Outgoing::isAllowed))
    }

    @Test fun weatherRecord() {
        val f = Forecast(Forecast.codeFor(0), 28.6, 31.0, -3.4, 64, 7.6, false, LocalTime.of(6, 35), LocalTime.of(17, 58), List(6) { Forecast.Day(4, 30.0 + it, 20.0) })
        val b = f.record("Chennai", LocalDateTime.of(2026, 12, 23, 21, 4, 5))
        assertEquals(201 + 7, b.size)
        assertArrayEquals(byteArrayOf(3, 12, 23, 21, 4, 5, 3, 11, 129.toByte(), 131.toByte(), 97), b.copyOf(11))
        assertEquals(64, b[15].toInt()); assertEquals(8, b[16].toInt()); assertEquals(7, b[21].toInt())
        assertArrayEquals(byteArrayOf(6, 35, 17, 58), b.copyOfRange(32, 36)); assertArrayEquals(byteArrayOf(6, 35, 17, 58), b.copyOfRange(115, 119))
        assertArrayEquals(byteArrayOf(4, 130.toByte(), 120, 4, 131.toByte(), 120), b.copyOfRange(180, 186)); assertArrayEquals(b.copyOfRange(180, 195), b.copyOfRange(119, 134))
        assertArrayEquals(ByteArray(6), b.copyOfRange(195, 201)); assertEquals("Chennai", String(b, 201, 7)); assertEquals("Chennai", String(b, 151, 7))
    }

    @Test fun weatherCodes() {
        assertEquals(listOf(1, 1, 2, 3, 17, 6, 4, 5, 8, 7, 6, 5, 5, 0), listOf(0, 1, 2, 3, 45, 53, 61, 65, 66, 75, 80, 82, 95, 42).map(Forecast::codeFor))
    }

    @Test fun nothingElseSlipsThrough() {
        for (bad in listOf("0601 00", "03f0 0f", "0760 01", "032a aa")) assertFalse(bad, Outgoing.isAllowed(hex(bad)))
        assertFalse(Outgoing.isAllowed(Wire.framed(0x0F, 1, ByteArray(5)))); assertFalse(Outgoing.isAllowed(Wire.framed(0x39, 1, ByteArray(5))))
        assertFalse(Outgoing.isAllowed(Wire.framed(0x0E, 1, byteArrayOf(0, 0))))
    }

    /** What the real watch sends before any alarm was ever set: ten blank slots, all numbered 0. */
    @Test fun anUnusedTableIsNumberedBeforeItGoesBack() {
        val blank = ByteArray(34).also { it[7] = 10; it[9] = 3 }
        val fresh = byteArrayOf(0, 10) + (1..10).fold(ByteArray(0)) { all, _ -> all + blank }
        val table = AlarmTable.parse(fresh)!!
        assertEquals(0, table.free)
        val out = table.with(0, Alarm(true, 7 * 60 + 5, 0, "Up")).payload()
        assertEquals((1..10).toList(), (0 until 10).map { out[2 + it * 34].toInt() })
        assertEquals(listOf(0x55) + List(9) { 0xAA }, (0 until 10).map { out[3 + it * 34].toInt() and 0xFF })
        assertEquals(Alarm(true, 425, 0, "Up"), AlarmTable.parse(out)!!.alarms[0])
    }
}
