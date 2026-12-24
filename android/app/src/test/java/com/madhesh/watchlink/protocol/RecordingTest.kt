package com.madhesh.watchlink.protocol

import org.junit.Assert.*
import org.junit.Test

class RecordingTest {
    private val step = 10 / 111_195.0 // About ten metres north.

    @Test fun aWrongFirstPositionIsForgotten() {
        val r = Recording(0, -1, 0)
        r.move(12.0, 77.0, 5f, 0); r.move(12.01, 77.0, 5f, 2_000); assertEquals(1, r.points.size)
        r.move(12.0101, 77.0, 5f, 4_000); assertEquals(0.0, r.metres, 0.0); assertEquals(listOf(Route.Point(12.0101, 77.0)), r.points)
        r.move(12.0102, 77.0, 5f, 14_000); assertEquals(11.1, r.metres, 0.1)
    }

    @Test fun aSteadyRunAddsUp() {
        val r = Recording(100, -2, 0)
        val kms = (0..250).sumOf { r.move(11.0 + it * step, 77.0, 5f, it * 3000L) }
        assertEquals(2500.0, r.metres, 5.0); assertEquals(2, kms); assertEquals(251, r.points.size)
        val w = r.workout(750_000)
        assertEquals(100L, w.start); assertEquals(listOf(-2, 750, 750), listOf(w.sport, w.seconds, w.active)); assertEquals(300, w.secondsPerKm!!, 2)
    }
    private fun assertEquals(want: Int, got: Int, by: Int) = assertTrue("$got", Math.abs(want - got) <= by)

    @Test fun standingStillAndBadPositionsDoNotCount() {
        val r = Recording(0, -1, 0)
        r.move(11.0, 77.0, 5f, 0)
        for (i in 1..100) r.move(11.0 + if (i % 2 == 0) step / 5 else 0.0, 77.0, 5f, i * 1000L)
        r.move(12.0, 77.0, 5f, 101_000) // A hundred kilometres in a second.
        r.move(11.0 + step * 3, 77.0, 80f, 102_000) // Not sure where it is.
        assertEquals(0.0, r.metres, 0.0)
        r.move(11.0 + step, 77.0, 5f, 103_000); assertEquals(10.0, r.metres, 0.5)
    }

    @Test fun aPauseStopsTheClockAndTheDistance() {
        val r = Recording(0, -3, 1000)
        r.move(11.0, 77.0, 5f, 1000); r.move(11.0 + step, 77.0, 5f, 4000)
        r.pause(61_000); r.pause(70_000); r.move(11.1, 77.0, 5f, 80_000)
        assertEquals(60, r.seconds(100_000))
        r.resume(121_000); r.move(11.1, 77.0, 5f, 122_000); r.move(11.1 + step, 77.0, 5f, 125_000)
        assertEquals(20.0, r.metres, 0.5); assertEquals(64, r.seconds(125_000)); assertEquals(124, r.whole(125_000))
    }
}
