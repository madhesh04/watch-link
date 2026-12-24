package com.madhesh.watchlink.protocol

import com.madhesh.watchlink.protocol.Health.Kind
import com.madhesh.watchlink.protocol.Health.Reading
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class HealthTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val day = LocalDate.of(2026, 12, 23)
    private fun at(h: Int, m: Int = 0, s: Int = 0, d: LocalDate = day) = d.atTime(h, m, s).atZone(zone).toEpochSecond()
    private fun answer(kind: Kind, head: ByteArray, data: ByteArray) =
        byteArrayOf(0, kind.code.toByte(), if (kind.today) 1 else 0, 0, 0, 0, 0) + le16(head.size) + le32(data.size) + byteArrayOf(0) + head + data
    private fun read(kind: Kind, head: String, data: String) = Health.parse(answer(kind, hex(head), hex(data)), zone)

    @Test fun stepsBecomeOneReadingPerUsedSlot() {
        // Slots of 15 minutes; the first is empty.
        val r = read(Kind.STEPS, "00 ea07 0c 17 0000 0f", "00".repeat(10) + "00 7800 02 0000 5000 0500")
        assertEquals(listOf(Reading(Kind.STEPS, at(0, 15), 120, 80, 5)), r)
        assertEquals(emptyList<Reading>(), read(Kind.STEPS, "00 ea07 0c 17 0000 00", "00 7800 02 0000 5000 0500"))
    }

    @Test fun sleepStagesFollowEachOther() {
        val r = read(Kind.SLEEP, "0000 ea07 0c 16 17 0a", "021e 0314 0105 0600")
        assertEquals(listOf(2 to 30, 3 to 20, 1 to 5), r!!.map { it.a to it.b })
        assertEquals(at(23, 10, d = day.minusDays(1)), r[0].time)
        assertEquals(at(0, 0), r[2].time)
    }

    @Test fun heartRateCountsSecondsAndSkipsGaps() {
        val r = read(Kind.HEART, "ea07 0c 17 100e00", "0048 054a ff00 0a50 0100")
        assertEquals(listOf(at(1) to 72, at(1, 0, 5) to 74, at(1, 4, 30) to 80), r!!.map { it.time to it.a })
    }

    @Test fun slowSeriesCountMinutesAndDropImpossibleValues() {
        assertEquals(listOf(at(2) to 97, at(2, 10) to 96), read(Kind.OXYGEN, "ea07 0c 17 7800", "0061 0a60 0500 05c8")!!.map { it.time to it.a })
        assertEquals(1, read(Kind.STRESS, "ea07 0c 17 0000", "001f")!!.size)
        assertEquals(1, read(Kind.HRV, "ea07 0c 17 0000", "002e")!!.size)
    }

    @Test fun damagedAnswersGiveNothing() {
        val good = answer(Kind.HEART, hex("ea07 0c 17 000000"), hex("0048"))
        for (n in 0 until good.size) assertNull("$n", Health.parse(good.copyOf(n), zone))
        assertNull(read(Kind.HEART, "ea07 0d 17 000000", "0048")) // month 13
        assertNull(read(Kind.HEART, "ea07", "0048"))
        assertEquals(emptyList<Reading>(), read(Kind.HEART, "", ""))
        assertNull(Health.parse(answer(Kind.HEART, hex(""), hex("")).also { it[1] = 0x55 }, zone))
    }

    private fun answerTo(packet: ByteArray): Packet.Framed {
        val p = Wire.parse(packet) as Packet.Framed
        if (p.cmd == 5 || p.payload[0] == 1.toByte()) return p
        val kind = Kind.entries.first { it.code == p.payload.u8(1) }
        return Packet.Framed(4, p.seq, if (kind == Kind.HEART) answer(kind, hex("ea07 0c 17 000000"), hex("0048")) else answer(kind, hex(""), hex("")))
    }

    @Test fun aWholeRoundFetchesAndClosesEveryKind() {
        var seq = 0
        val round = HealthSync({ c, p -> Wire.framed(c, ++seq, p) }, zone)
        val sent = mutableListOf(round.start())
        while (!round.done && sent.size < 50) sent += round.onPacket(answerTo(sent.last())) ?: break
        assertTrue(round.done)
        assertEquals(1 + 2 * Kind.entries.size, sent.size)
        assertTrue(sent.all(Outgoing::isAllowed))
        assertEquals(listOf(Reading(Kind.HEART, at(0), 72)), round.readings)
        assertEquals(0, round.unreadable)
    }

    @Test fun strayAnswersDoNotMoveARoundOn() {
        val round = HealthSync({ c, p -> Wire.framed(c, 1, p) }, zone)
        round.start()
        assertNull(round.onPacket(Packet.Framed(0x60, 1, ByteArray(20))))
        assertNull(round.onPacket(Packet.Framed(4, 1, byteArrayOf(1, 1, 1, 0, 0))))
        round.onPacket(Packet.Framed(5, 1, ByteArray(100)))
        assertNull(round.onPacket(Packet.Framed(4, 1, answer(Kind.HEART, hex(""), hex("")))))
        assertFalse(round.done)
    }

    @Test fun onlyKnownHealthRequestsMayLeave() {
        fun ok(cmd: Int, p: String) = Outgoing.isAllowed(Wire.framed(cmd, 1, hex(p)))
        assertTrue(ok(4, "00 03 01 00 00")); assertTrue(ok(4, "01 09 00 00 00"))
        for (bad in listOf("02 03 01 00 00", "00 0e 01 00 00", "00 07 00 00 00", "00 03 00 00 00", "00 03 01 01 00", "00 03 01 00", "")) assertFalse(bad, ok(4, bad))
        assertFalse(ok(5, "03" + "00".repeat(99)))
    }

    @Test fun aDayIsSummedUp() {
        val y = day.minusDays(1)
        val d = HealthDay.of(day, zone, listOf(
            Reading(Kind.STEPS, at(8), 100, 70, 4), Reading(Kind.STEPS, at(8, 15), 50, 30, 2), Reading(Kind.STEPS, at(23, 45), 10, 5, 1),
            Reading(Kind.STEPS, at(23, d = y), 999, 1, 1),
            Reading(Kind.SLEEP, at(23, d = y), 2, 60), Reading(Kind.SLEEP, at(0), 1, 10), Reading(Kind.SLEEP, at(0, 10), 3, 30),
            Reading(Kind.SLEEP, at(22), 2, 60),
            Reading(Kind.HEART, at(9), 60), Reading(Kind.HEART, at(9, 1), 80), Reading(Kind.HEART, at(12), 100),
            Reading(Kind.OXYGEN, at(3), 95), Reading(Kind.OXYGEN, at(4), 97)))
        assertEquals(160, d.steps); assertEquals(105, d.metres); assertEquals(7, d.calories)
        assertEquals(150, d.stepsByHour[8]); assertEquals(10, d.stepsByHour[23])
        assertEquals(90, d.sleepMinutes); assertEquals(3, d.sleep.size)
        val heart = d.measures[Kind.HEART]!!
        assertEquals(listOf(60, 100, 80, 100, 720), listOf(heart.low, heart.high, heart.average, heart.last, heart.lastMinute))
        assertEquals(listOf(9 * 60 to 70, 12 * 60 to 100), heart.line)
        assertEquals(97, d.measures[Kind.OXYGEN]!!.last); assertNull(d.measures[Kind.STRESS])
        assertTrue(HealthDay.of(day, zone, emptyList()).empty)
    }

    @Test fun aNightIsSummedUp() {
        val y = day.minusDays(1)
        val n = HealthDay.of(day, zone, listOf(
            Reading(Kind.SLEEP, at(23, d = y), Health.AWAKE, 10), Reading(Kind.SLEEP, at(23, 10, d = y), Health.LIGHT, 60), Reading(Kind.SLEEP, at(0, 10), Health.AWAKE, 5), Reading(Kind.SLEEP, at(0, 15), Health.AWAKE, 5),
            Reading(Kind.SLEEP, at(0, 20), Health.DEEP, 100), Reading(Kind.SLEEP, at(2), Health.AWAKE, 20),
            Reading(Kind.HEART, at(22, d = y), 99), Reading(Kind.HEART, at(23, 30, d = y), 60), Reading(Kind.HEART, at(1), 50), Reading(Kind.OXYGEN, at(1), 94), Reading(Kind.OXYGEN, at(3), 88))).night!!
        assertEquals(1, n.wokeUp); assertEquals(80, n.asleep); assertEquals(50..60, n.heart); assertEquals(55, n.heartAverage); assertEquals(94..94, n.oxygen)
        assertEquals(mapOf(Health.AWAKE to 40, Health.LIGHT to 60, Health.DEEP to 100), n.stages)
    }

    /** The header is the real watch's; only its totals are kept here. */
    @Test fun loudnessIsReadOnlyWhenItsTotalsAgree() {
        val head = "ea070c17 13030f 68bd0000 7800 48 64 3f 0300" + "00".repeat(94)
        val first = at(0) + 48488
        assertEquals(listOf(Reading(Kind.NOISE, first + 120, 63), Reading(Kind.NOISE, first + 240, 100), Reading(Kind.NOISE, first + 360, 53 + 10)), read(Kind.NOISE, head.replace("48 64", "4b 64"), "783f 7864 783f"))
        assertNull(read(Kind.NOISE, head, "783f 7865 783f")); assertNull(read(Kind.NOISE, head, "783f 7864")); assertNull(read(Kind.NOISE, "ea070c17", "783f"))
    }

    @Test fun healthSettings() {
        fun h(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        assertEquals("0303" + "00401f0000" + "00000000" + "01" + "0000000000", h(Settings.stepGoal(8000)))
        assertEquals("0324" + "7285abbe" + "5f728598ab" + "14" + "0101" + "0000173b", h(Settings.heartRate(true, 30)))
        assertEquals("0347" + "013c00" + "09001500" + "7f000101" + "0c000e00", h(Settings.move(Settings.Reminder(true, 60, 540, 1260))))
        assertEquals("0360" + "00" + "09001500" + "7f5a00" + "010c000e00", h(Settings.drink(Settings.Reminder(false, 90, 540, 1260))))
        val r = Settings.Reminder(true, 60, 540, 1260)
        assertTrue(listOf(Settings.stepGoal(1), Settings.heartRate(false, 90), Settings.move(r), Settings.drink(r)).all(Outgoing::isAllowed))
    }
}
