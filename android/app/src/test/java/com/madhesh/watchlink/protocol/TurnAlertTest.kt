package com.madhesh.watchlink.protocol

import com.madhesh.watchlink.protocol.Directions.Arrow.*
import org.junit.Assert.*
import org.junit.Test

class TurnAlertTest {
    /** Moves towards a turn and returns the distances at which the watch buzzed. */
    private fun approach(speed: Int, from: Int, arrow: Directions.Arrow = RIGHT, a: TurnAlert = TurnAlert(), start: Long = 0) =
        (0..from / speed).map { from - it * speed }.filterIndexed { i, m -> a.onTurn(arrow, m, start + i * 1_000L) }

    @Test fun buzzesOnceAndEarlierWhenFaster() {
        assertEquals(listOf(30), approach(1, 200))
        val car = approach(15, 1_500)
        assertEquals(1, car.size); assertTrue("$car", car[0] in 150..200)
        assertEquals(300, approach(50, 3_000).single())
    }

    @Test fun closeTurnBuzzesAtOnceAndEachTurnGetsItsOwn() {
        val a = TurnAlert()
        assertTrue(a.onTurn(RIGHT, 20, 0)); assertFalse(a.onTurn(RIGHT, 10, 1_000))
        assertTrue(a.onTurn(LEFT, 25, 2_000)); assertFalse(a.onTurn(LEFT, 5, 3_000))
        assertFalse(a.onTurn(LEFT, 200, 4_000)); assertEquals(1, approach(1, 199, LEFT, a, 5_000).size)
    }

    @Test fun gpsJitterDoesNotRepeatIt() {
        val a = TurnAlert()
        assertTrue(a.onTurn(RIGHT, 28, 0))
        for ((i, m) in listOf(35, 26, 40, 22, 45, 10).withIndex()) assertFalse(a.onTurn(RIGHT, m, (i + 1) * 1_000L))
    }

    @Test fun straightIsQuietAndOffRouteBuzzesOnce() {
        assertEquals(emptyList<Int>(), approach(1, 100, STRAIGHT))
        val a = TurnAlert()
        assertTrue(a.onTurn(OFF_ROUTE, 500, 0)); assertFalse(a.onTurn(OFF_ROUTE, 900, 1_000))
    }
}
