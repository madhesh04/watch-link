package com.madhesh.watchlink.protocol

import org.junit.Assert.*
import org.junit.Test

class DirectionsTest {
    private val now = java.time.LocalDateTime.of(2026, 12, 27, 13, 5, 9) // a Sunday

    @Test fun recordCarriesArrowDistanceAndRoad() {
        val b = Directions.record(Directions.Arrow.RIGHT, 200, "MG Road", now)
        assertEquals(201 + 7, b.size)
        assertEquals(listOf(3, 12, 27, 13, 5, 9, 7), (0..6).map { b.u8(it) })
        assertEquals(Directions.Arrow.RIGHT.code, b.u8(7))
        assertEquals(120, b.u8(8))               // 20 tens of metres, plus the watch's offset of 100
        assertEquals(7, b.u8(21)); assertEquals("MG Road", String(b, 201, 7))
        assertTrue(Outgoing.isAllowed(Wire.framed(0x3A, 1, b)))
        assertFalse(Outgoing.describe(Wire.framed(0x3A, 1, b)).contains("MG"))
    }

    @Test fun distanceIsInTensAndNeverOutOfRange() {
        val tens = { m: Int -> Directions.record(Directions.Arrow.LEFT, m, "", now).u8(8) - 100 }
        assertEquals(listOf(1, 1, 1, 2, 20, 99, 155, 155), listOf(-5, 0, 14, 15, 204, 990, 1550, 90_000).map(tens))
    }

    @Test fun weatherDisplayIsSwitchedOnAndNoOtherSettingIsAllowed() {
        assertArrayEquals(hex("032d aa000000"), Directions.switchOn)
        assertTrue(Outgoing.isAllowed(Directions.switchOn))
        assertFalse(Outgoing.isAllowed(hex("032d 55000000")))
        assertFalse(Outgoing.isAllowed(hex("032a aa000000")))
    }

    @Test fun placeNameIsNeverEmpty() {
        val b = Directions.record(Directions.Arrow.LEFT, 10, "", now)
        assertEquals(5, b.u8(21)); assertEquals("Route", String(b, 201, 5))
    }

    @Test fun roadNameIsCutAtTheWatchLimit() {
        val b = Directions.record(Directions.Arrow.LEFT, 10, "é".repeat(30), now)
        assertEquals(28, b.u8(21)); assertEquals(229, b.size)
    }

    @Test fun everyOsmAndTurnHasItsOwnPictureInTheKnownRange() {
        val codes = Directions.Arrow.entries.map { it.code }
        assertEquals(codes.distinct(), codes)
        assertTrue(codes.all { it in 0..17 })
        assertEquals(Directions.Arrow.LEFT, Directions.Arrow.ofOsmAnd(2))
        assertEquals(Directions.Arrow.RIGHT, Directions.Arrow.ofOsmAnd(5))
        assertEquals(Directions.Arrow.OFF_ROUTE, Directions.Arrow.ofOsmAnd(12))
        assertEquals(Directions.Arrow.ROUNDABOUT, Directions.Arrow.ofOsmAnd(14))
        assertTrue((1..14).none { Directions.Arrow.ofOsmAnd(it) == Directions.Arrow.NONE })
        assertEquals(Directions.Arrow.NONE, Directions.Arrow.ofOsmAnd(-1))
    }
}
