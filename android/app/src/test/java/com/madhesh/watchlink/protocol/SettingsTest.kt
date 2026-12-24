package com.madhesh.watchlink.protocol

import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class SettingsTest {
    private fun hexOf(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    private val now = ZonedDateTime.parse("2026-12-27T13:05:09+05:30") // a Sunday

    @Test fun timeCarriesHalfHourZonesOnlyWhereSupported() {
        assertEquals("0301ea070c1b0d050906" + "00000000" + "2602", hexOf(Settings.time(now, byteArrayOf(0, 4))))
        assertEquals("0500", hexOf(Settings.time(now, byteArrayOf(0, 0))).takeLast(4))
        assertEquals("0301ea070c1b0d050906", hexOf(Settings.time(now, null)))
        val west = ZonedDateTime.parse("2026-12-27T13:05:09-03:30")
        assertEquals(1200 + 350, Settings.time(west, byteArrayOf(0, 4)).let { it.u16(it.size - 2) })
    }

    @Test fun unitsLanguageAndClock() {
        assertEquals("0311" + "0101014b0201" + "00000101000001", hexOf(Settings.units(true, true, "en")))
        assertEquals("0311" + "0202024b1602" + "00000101000002", hexOf(Settings.units(false, false, "hi")))
        assertEquals(2, Settings.units(true, true, "xx").u8(6))
    }

    @Test fun switches() {
        assertEquals("0328aa05010000173b", hexOf(Settings.raiseToWake(true)))
        assertEquals("032855", hexOf(Settings.raiseToWake(false)).take(6))
        assertEquals("0326aa000000", hexOf(Settings.findPhone(true)))
        assertEquals("060400000000", hexOf(Settings.findWatch(true)))
        assertEquals("060401000000", hexOf(Settings.findWatch(false)))
    }

    @Test fun brightnessKeepsWhatTheWatchReported() {
        val d = Settings.Display.parse(hex("50 01 00 03 16 00 07 1e 14 06"))!!
        assertEquals(Settings.Display(80, true, 22 * 60, 7 * 60 + 30), d)
        assertEquals("03325001000316" + "00071e1406", hexOf(d.packet()))
        assertEquals("033214010001", hexOf(Settings.Display(1, false, 0, 0).packet()).take(12))
        assertEquals(100, Settings.Display(100, false, 0, 0).packet().u8(2))
        assertNull(Settings.Display.parse(ByteArray(9)))
    }

    @Test fun allStepOneCommandsAreAllowedAndRiskyOnesAreNot() {
        val ok = listOf(Settings.time(now, null), Settings.units(true, true, "en"), Settings.raiseToWake(true), Settings.findPhone(true),
            Settings.findWatch(true), Settings.Display(80, false, 0, 0).packet(), hex("0207"), hex("02b0"))
        assertTrue(ok.all(Outgoing::isAllowed))
        for (bad in listOf("f001", "0101", "0402", "0303 00", "0324 aa")) assertFalse(bad, Outgoing.isAllowed(hex(bad)))
    }
}
