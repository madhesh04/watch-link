package com.madhesh.watchlink.protocol

import com.madhesh.watchlink.protocol.Directions.Arrow
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class MapsShapeTest {
    private class Drawing(private val thick: Double = 3.3) {
        val s = IntArray(64 * 64)
        fun line(vararg p: Pair<Double, Double>, shade: Int = 255) = apply {
            for ((a, b) in p.toList().zipWithNext()) for (i in s.indices) {
                val x = i % 64; val y = i / 64
                val dx = b.first - a.first; val dy = b.second - a.second
                val t = (((x - a.first) * dx + (y - a.second) * dy) / max(1e-9, dx * dx + dy * dy)).coerceIn(0.0, 1.0)
                val d = hypot(x - a.first - t * dx, y - a.second - t * dy)
                s[i] = max(s[i], (shade * (thick + 0.5 - d).coerceIn(0.0, 1.0)).toInt())
            }
        }
        fun ring(x: Double, y: Double, r: Double, shade: Int = 255, from: Int = 0, to: Int = 360) = apply { line(*(from..to step 10).map { x + r * sin(Math.toRadians(it.toDouble())) to y - r * cos(Math.toRadians(it.toDouble())) }.toTypedArray(), shade = shade) }
        fun head(x: Double, y: Double, angle: Int, long: Double = 14.0) = apply {
            for (side in listOf(135, 225)) { val a = Math.toRadians((angle + side).toDouble()); line(x to y, x + long * sin(a) to y - long * cos(a)) }
        }
    }
    private fun read(d: Drawing) = MapsShape.arrow(d.s)

    @Test fun turnsToEitherSide() {
        assertEquals(Arrow.RIGHT, read(Drawing().line(9.0 to 54.0, 9.0 to 30.0, 13.0 to 25.0, 56.0 to 25.0).head(56.0, 25.0, 90)))
        assertEquals(Arrow.LEFT, read(Drawing().line(54.0 to 54.0, 54.0 to 25.0, 8.0 to 25.0).head(8.0, 25.0, -90)))
        assertEquals(Arrow.SLIGHT_RIGHT, read(Drawing().line(20.0 to 58.0, 20.0 to 36.0, 46.0 to 10.0).head(46.0, 10.0, 45)))
        assertEquals(Arrow.SLIGHT_LEFT, read(Drawing().line(44.0 to 58.0, 44.0 to 36.0, 18.0 to 10.0).head(18.0, 10.0, -45)))
        assertEquals(Arrow.SHARP_RIGHT, read(Drawing().line(14.0 to 58.0, 14.0 to 10.0, 46.0 to 42.0).head(46.0, 42.0, 135)))
        assertEquals(Arrow.SHARP_LEFT, read(Drawing().line(50.0 to 58.0, 50.0 to 10.0, 18.0 to 42.0).head(18.0, 42.0, -135)))
    }

    @Test fun straightAheadAndBack() {
        assertEquals(Arrow.STRAIGHT, read(Drawing().line(32.0 to 58.0, 32.0 to 8.0).head(32.0, 8.0, 0)))
        assertEquals(Arrow.U_TURN, read(Drawing().line(48.0 to 58.0, 48.0 to 14.0, 20.0 to 14.0, 20.0 to 48.0).head(20.0, 48.0, 180)))
        assertEquals(Arrow.U_TURN_RIGHT, read(Drawing().line(16.0 to 58.0, 16.0 to 14.0, 44.0 to 14.0, 44.0 to 48.0).head(44.0, 48.0, 180)))
    }

    /** The paler branch is the road not to take. */
    @Test fun forks() {
        fun fork(mirror: Boolean, pale: Boolean): Drawing { fun x(v: Double) = if (mirror) 63 - v else v
            return Drawing().line(x(18.0) to 56.0, x(22.0) to 44.0, x(34.0) to 32.0, x(34.0) to 8.0).head(x(34.0), 8.0, 0).also { if (pale) it.line(x(34.0) to 36.0, x(44.0) to 34.0, x(56.0) to 40.0, shade = 115) } }
        assertEquals(Arrow.KEEP_LEFT, read(fork(false, true))); assertEquals(Arrow.KEEP_RIGHT, read(fork(true, true)))
        assertNull(read(fork(false, false)))
    }

    @Test fun roundaboutsWithEveryExit() {
        for ((angle, x, y) in listOf(Triple(0, 32.0, 6.0), Triple(90, 58.0, 30.0), Triple(-90, 6.0, 30.0))) {
            val a = Math.toRadians(angle.toDouble())
            assertEquals("$angle", Arrow.ROUNDABOUT, read(Drawing(2.8).ring(32.0, 34.0, 9.5, 115).ring(32.0, 34.0, 9.5, 255, 180, 360).line(32.0 to 44.0, 32.0 to 58.0)
                .line(32 + 9.5 * sin(a) to 34 - 9.5 * cos(a), x to y).head(x, y, angle, 11.0)))
        }
    }

    /** Newer or older drawings: filled heads, thinner lines, dark on light. */
    @Test fun otherStyles() {
        val filled = Drawing(2.5).line(12.0 to 56.0, 12.0 to 26.0, 40.0 to 26.0).also { d -> for (i in 0..16) d.line(58.0 - i to 26.0 - i, 58.0 - i to 26.0 + i) }
        assertEquals(Arrow.RIGHT, read(filled))
        val s = Drawing().line(9.0 to 54.0, 9.0 to 25.0, 56.0 to 25.0).head(56.0, 25.0, 90).s
        fun over(back: Int, ink: Int) = IntArray(s.size) { i -> (0xFF shl 24) or listOf(16, 8, 0).fold(0) { n, k -> n or (((back shr k and 0xFF) * (255 - s[i]) + (ink shr k and 0xFF) * s[i]) / 255 shl k) } }
        assertEquals(Arrow.RIGHT, MapsShape.arrow(MapsShape.shades(over(0x188038, 0xFFFFFF)))); assertEquals(Arrow.RIGHT, MapsShape.arrow(MapsShape.shades(over(0xFFFFFF, 0x202124))))
    }

    @Test fun otherPicturesSayNothing() {
        assertNull(MapsShape.arrow(IntArray(4096))); assertNull(MapsShape.arrow(IntArray(4096) { 255 })); assertNull(MapsShape.arrow(IntArray(9)))
        assertNull("line", read(Drawing().line(32.0 to 58.0, 32.0 to 8.0))); assertNull("bend", read(Drawing().line(12.0 to 58.0, 12.0 to 12.0, 58.0 to 12.0)))
        val pin = Drawing().ring(32.0, 24.0, 13.0).line(20.0 to 32.0, 32.0 to 56.0, 44.0 to 32.0); assertNull("pin", read(pin))
        assertNull("both ways", read(Drawing().line(6.0 to 32.0, 58.0 to 32.0).head(6.0, 32.0, -90).head(58.0, 32.0, 90)))
    }
}
