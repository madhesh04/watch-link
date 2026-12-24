package com.madhesh.watchlink.protocol

import com.madhesh.watchlink.protocol.Directions.Arrow

/** Picks the moment to buzz: once per turn, about 12 seconds before it, between 30 and 300 m. */
class TurnAlert {
    private var arrow: Arrow? = null
    private var metres = 0
    private var at = 0L
    private var speed = 0.0
    private var done = false

    fun onTurn(next: Arrow, distance: Int, now: Long): Boolean {
        val same = next == arrow && (next == Arrow.OFF_ROUTE || distance - metres <= NOISE)
        if (same && now > at) {
            val seen = ((metres - distance) * 1000.0 / (now - at)).coerceIn(0.0, 60.0)
            speed = if (speed == 0.0) seen else speed * 0.7 + seen * 0.3
        }
        if (!same) done = false
        arrow = next; metres = distance; at = now
        if (done) return false
        val due = when (next) {
            Arrow.STRAIGHT, Arrow.STRAIGHT_FAR -> false
            Arrow.OFF_ROUTE -> true
            else -> distance <= (speed * 12).toInt().coerceIn(30, 300)
        }
        done = due
        return due
    }

    private companion object { const val NOISE = 50 }
}
