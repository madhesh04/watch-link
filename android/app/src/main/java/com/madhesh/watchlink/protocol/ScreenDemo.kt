package com.madhesh.watchlink.protocol

import com.madhesh.watchlink.protocol.Directions.Arrow

/** A made-up route for checking the directions face on the watch. */
object ScreenDemo {
    const val STEP_MS = 2_000

    val steps: List<Pair<Arrow, Int>> = (200 downTo 20 step 20).map { Arrow.RIGHT to it } + listOf(
        Arrow.LEFT to 150, Arrow.LEFT to 100, Arrow.STRAIGHT_FAR to 1550, Arrow.STRAIGHT to 1200, Arrow.ROUNDABOUT to 80, Arrow.OFF_ROUTE to 30
    )
}
