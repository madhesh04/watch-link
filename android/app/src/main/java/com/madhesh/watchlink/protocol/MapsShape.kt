package com.madhesh.watchlink.protocol

import com.madhesh.watchlink.protocol.Directions.Arrow
import kotlin.math.*

/**
 * Reads which way an arrow picture points. Google Maps' notification names the road but not the direction;
 * that is only in its picture: a solid arrow for the route and, paler, the roads not to take.
 */
object MapsShape {
    const val SIDE = 64
    private const val SOLID = 170
    private const val EMPTY = 50

    /** How strongly each dot is drawn, 0 to 255, from colours. */
    fun shades(pixels: IntArray): IntArray {
        if (pixels.any { it ushr 24 < 128 }) return IntArray(pixels.size) { pixels[it] ushr 24 }
        // Without see-through parts, whatever differs from the corner is the drawing.
        val far = IntArray(pixels.size) { p -> listOf(0, 8, 16).sumOf { abs((pixels[p] shr it and 0xFF) - (pixels[0] shr it and 0xFF)) } }
        val most = far.max()
        return if (most < 150) IntArray(pixels.size) else IntArray(pixels.size) { far[it] * 255 / most }
    }

    /** Null when no arrow is found or it is not certain what it means. */
    fun arrow(shades: IntArray): Arrow? {
        if (shades.size != SIDE * SIDE) return null
        val head = head(shades) ?: return null
        if (hasRing(shades)) return Arrow.ROUNDABOUT
        val angle = head.angle
        val right = angle > 0
        return when (abs(angle)) {
            in 0..20 -> ahead(shades, head)
            in 21..67 -> if (right) Arrow.SLIGHT_RIGHT else Arrow.SLIGHT_LEFT
            in 68..112 -> if (right) Arrow.RIGHT else Arrow.LEFT
            in 113..157 -> if (right) Arrow.SHARP_RIGHT else Arrow.SHARP_LEFT
            else -> tail(shades)?.let { t -> when { head.x < t - 6 -> Arrow.U_TURN; head.x > t + 6 -> Arrow.U_TURN_RIGHT; else -> null } }
        }
    }

    /** The arrow points up. A paler road beside it makes it a fork. */
    private fun ahead(s: IntArray, head: Head): Arrow? {
        // Only dots away from the route count: its own edges are pale too.
        val pale = s.indices.filter { i -> s[i] in EMPTY until SOLID && around(i).none { s[it] >= SOLID } }
        val left = pale.count { it % SIDE < head.x }
        val right = pale.size - left
        val bend = tail(s)?.let { head.x - it } ?: 0
        return when {
            right >= 12 && right > left * 3 -> Arrow.KEEP_LEFT
            left >= 12 && left > right * 3 -> Arrow.KEEP_RIGHT
            abs(bend) > 8 -> null
            else -> Arrow.STRAIGHT
        }
    }

    private fun around(i: Int) = buildList {
        for (y in i / SIDE - 1..i / SIDE + 1) for (x in i % SIDE - 1..i % SIDE + 1) if (x in 0 until SIDE && y in 0 until SIDE) add(y * SIDE + x)
    }

    /** The middle of the lowest solid row, where the route begins. */
    private fun tail(s: IntArray): Int? {
        for (y in SIDE - 1 downTo 0) { val row = (0 until SIDE).filter { s[y * SIDE + it] >= SOLID }; if (row.size >= 2) return (row.first() + row.last()) / 2 }
        return null
    }

    /** [angle] is in degrees from straight up, to the right; -180 to 180. */
    private class Head(val x: Int, val angle: Int)

    /**
     * An arrow head is a point with two arms going back at half a right angle and a shaft between them.
     * A bend has the arms but no shaft; the end of a line has a shaft but no arms.
     */
    private fun head(s: IntArray): Head? {
        fun solid(x: Double, y: Double): Boolean { val i = x.roundToInt(); val j = y.roundToInt(); return i in 0 until SIDE && j in 0 until SIDE && s[j * SIDE + i] >= SOLID }
        var best = 0; var sumX = 0.0; var east = 0.0; var north = 0.0; var n = 0
        for (angle in -165..180 step 15) {
            fun way(turn: Int) = Math.toRadians((angle + turn).toDouble()).let { sin(it) to -cos(it) }
            val rays = listOf(way(180) to 14, way(135) to 11, way(225) to 11)
            val outside = listOf(way(0), way(70), way(-70))
            for (i in s.indices) {
                if (s[i] < SOLID) continue
                val x = (i % SIDE).toDouble(); val y = (i / SIDE).toDouble()
                if (outside.any { (dx, dy) -> solid(x + dx * 5, y + dy * 5) || solid(x + dx * 8, y + dy * 8) }) continue
                val hit = rays.sumOf { (d, far) -> (1..far).count { solid(x + d.first * it, y + d.second * it) } }
                if (hit < 34 || hit < best) continue
                if (hit > best) { best = hit; sumX = 0.0; east = 0.0; north = 0.0; n = 0 }
                sumX += x; way(0).let { (dx, dy) -> east += dx; north -= dy }; n++
            }
        }
        // Two heads that point different ways cancel out.
        if (n == 0 || hypot(east, north) < n * 0.8) return null
        return Head((sumX / n).roundToInt(), Math.toDegrees(atan2(east, north)).roundToInt())
    }

    /** Whether the drawing closes around an empty middle. */
    private fun hasRing(s: IntArray): Boolean {
        val seen = BooleanArray(s.size)
        for (from in s.indices) {
            if (seen[from] || s[from] >= EMPTY) continue
            var size = 0; var open = false
            val todo = ArrayDeque(listOf(from)); seen[from] = true
            while (todo.isNotEmpty()) {
                val i = todo.removeLast(); size++
                val x = i % SIDE; val y = i / SIDE
                if (x == 0 || y == 0 || x == SIDE - 1 || y == SIDE - 1) { open = true; }
                for ((a, b) in listOf(x - 1 to y, x + 1 to y, x to y - 1, x to y + 1)) {
                    if (a !in 0 until SIDE || b !in 0 until SIDE) continue
                    val j = b * SIDE + a
                    if (!seen[j] && s[j] < EMPTY) { seen[j] = true; todo += j }
                }
            }
            if (!open && size >= 25) return true
        }
        return false
    }
}
