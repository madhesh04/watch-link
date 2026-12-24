package com.madhesh.watchlink.protocol

import com.madhesh.watchlink.protocol.Directions.Arrow

/** Decides what the watch should show from a stream of turns. Times are in milliseconds. */
class Guide {
    sealed interface Step {
        data class Show(val arrow: Arrow, val metres: Int) : Step
        /** The route is over; the watch can go back to its own face. */
        data object End : Step
    }

    /** The next turn with its real distance, or null without a route. */
    var current: Step.Show? = null; private set
    private var sent: Step.Show? = null
    private var sentAt = 0L
    private var heardAt = 0L
    private var missingSince: Long? = null

    /** OsmAnd reports type -1 when there is no next turn, which also happens briefly while it reroutes. */
    fun onTurn(type: Int, metres: Int, now: Long): Step? {
        heardAt = now
        val arrow = Arrow.ofOsmAnd(type)
        if (arrow == Arrow.NONE || metres < 0) {
            onClosed(now)
            return onTime(now)
        }
        return show(arrow, metres, now)
    }

    /** From Google Maps. Without a known direction the watch shows a dot with the distance, never a guess. */
    fun onMaps(arrow: Arrow?, metres: Int, now: Long): Step? { heardAt = now; return show(arrow ?: Arrow.NONE, metres, now) }

    private fun show(arrow: Arrow, metres: Int, now: Long): Step? {
        missingSince = null
        current = Step.Show(arrow, metres)
        val far = metres > Directions.MAX_METRES
        val next = Step.Show(if (far && arrow != Arrow.OFF_ROUTE) Arrow.STRAIGHT_FAR else arrow, minOf(metres, Directions.MAX_METRES))
        val last = sent
        if (last != null && last.arrow == next.arrow) {
            if (Directions.tens(last.metres) == Directions.tens(next.metres)) return null
            if (now - sentAt < if (next.metres > 300) 5_000 else 2_000) return null
        }
        sent = next
        sentAt = now
        return next
    }

    fun onClosed(now: Long) { if (current != null && missingSince == null) missingSince = now }

    /** Call every few seconds; a route also ends by silence. */
    fun onTime(now: Long): Step? {
        if (current == null) return null
        val missing = missingSince
        if (now - heardAt < SILENCE && (missing == null || now - missing < NO_TURN)) return null
        current = null; sent = null; missingSince = null
        return Step.End
    }

    private companion object {
        const val NO_TURN = 10_000L
        const val SILENCE = 120_000L
    }
}
