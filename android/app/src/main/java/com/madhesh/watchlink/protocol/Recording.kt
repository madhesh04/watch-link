package com.madhesh.watchlink.protocol

import kotlin.math.*

/** A workout measured by this phone. Times come from a clock that never jumps, in milliseconds. */
class Recording(val start: Long, val sport: Int, private val from: Long) {
    var metres = 0.0; private set
    var paused = false; private set
    val points = mutableListOf<Route.Point>()
    private var active = 0L
    private var since = from
    private var last: Route.Point? = null
    private var lastAt = 0L
    private var doubt: Route.Point? = null
    private var doubtAt = 0L

    fun seconds(now: Long) = ((active + if (paused) 0 else now - since) / 1000).toInt()
    fun whole(now: Long) = ((now - from) / 1000).toInt()

    fun pause(now: Long) { if (!paused) { active += now - since; paused = true; last = null } }
    /** What was moved during the pause does not count. */
    fun resume(now: Long) { if (paused) { since = now; paused = false } }

    /** Returns how many whole kilometres were just completed, usually 0. */
    fun move(lat: Double, lon: Double, accuracy: Float, now: Long): Int {
        if (paused || accuracy > WORST) return 0
        val here = Route.Point(lat, lon)
        val before = last
        if (before != null) {
            val step = distance(before, here)
            // Standing still wanders a little; that must not add up.
            if (step < max(4.0, accuracy / 2.0)) return 0
            // A jump no runner or cyclist can make is a bad position.
            if (step * 1000 / max(1L, now - lastAt) > FASTEST) {
                val other = doubt
                // Two positions that agree with each other mean the earlier one was wrong: go on from here, without counting the jump.
                if (other != null && distance(other, here) * 1000 / max(1L, now - doubtAt) <= FASTEST) {
                    if (points.size == 1) points.clear()
                    last = here; lastAt = now; points += here; doubt = null
                } else { doubt = here; doubtAt = now }
                return 0
            }
            doubt = null
            val km = (metres / 1000).toInt()
            metres += step
            last = here; lastAt = now; points += here
            return (metres / 1000).toInt() - km
        }
        last = here; lastAt = now; points += here
        return 0
    }

    fun workout(now: Long) = Workout(start, sport, whole(now), seconds(now), metres.roundToInt(), 0, 0, 0, 0, 0)
    fun route() = Route(start, points.toList())

    companion object {
        /** The watch numbers its sports from 0 up, so the phone's own go down. */
        val SPORTS = linkedMapOf(-1 to "Walk", -2 to "Run", -3 to "Ride", -4 to "Other")
        private const val WORST = 35f
        private const val FASTEST = 30.0

        fun distance(a: Route.Point, b: Route.Point): Double {
            val y = Math.toRadians(b.lat - a.lat); val x = Math.toRadians(b.lon - a.lon) * cos(Math.toRadians((a.lat + b.lat) / 2))
            return 6_371_000 * sqrt(x * x + y * y)
        }
    }
}
