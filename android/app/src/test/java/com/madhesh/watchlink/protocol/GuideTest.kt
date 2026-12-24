package com.madhesh.watchlink.protocol

import com.madhesh.watchlink.protocol.Directions.Arrow.*
import org.junit.Assert.*
import org.junit.Test

class GuideTest {
    private val g = Guide()
    private fun show(a: Directions.Arrow, m: Int) = Guide.Step.Show(a, m)

    @Test fun firstTurnShowsAtOnceAndThenOnlyWhenTheWatchWouldChange() {
        assertEquals(show(RIGHT, 204), g.onTurn(5, 204, 0))
        assertNull(g.onTurn(5, 202, 3_000))          // still 200 m on the watch
        assertEquals(show(RIGHT, 190), g.onTurn(5, 190, 4_000))
    }

    @Test fun distancesArePacedButANewTurnIsNot() {
        g.onTurn(5, 200, 0)
        assertNull(g.onTurn(5, 180, 1_000))
        assertEquals(show(LEFT, 90), g.onTurn(2, 90, 1_500))
        assertEquals(show(LEFT, 60), g.onTurn(2, 60, 3_500))
    }

    @Test fun farDistancesArePacedMoreSlowly() {
        g.onTurn(5, 900, 0)
        assertNull(g.onTurn(5, 850, 3_000))
        assertEquals(show(RIGHT, 820), g.onTurn(5, 820, 5_000))
    }

    @Test fun sameTurnTwiceInARowIsJustALongerDistance() {
        g.onTurn(5, 10, 0)
        assertEquals(show(RIGHT, 150), g.onTurn(5, 150, 2_000))
    }

    @Test fun turnTooFarForTheWatchIsShownAsStraightAhead() {
        assertEquals(show(STRAIGHT_FAR, 1550), g.onTurn(5, 3_000, 0))
        assertNull(g.onTurn(5, 2_000, 60_000))       // nothing on the watch would change
        assertEquals(show(RIGHT, 1540), g.onTurn(5, 1_540, 61_000))
    }

    @Test fun offRouteShowsAndRecovers() {
        g.onTurn(5, 100, 0)
        assertEquals(show(OFF_ROUTE, 40), g.onTurn(12, 40, 500))
        assertEquals(show(LEFT, 300), g.onTurn(2, 300, 900))
        assertEquals(show(OFF_ROUTE, 1550), g.onTurn(12, 5_000, 1_000))
    }

    @Test fun shortGapWhileReroutingKeepsTheTurn() {
        g.onTurn(5, 100, 0)
        assertNull(g.onTurn(-1, -1, 1_000))
        assertNull(g.onTime(9_000))
        assertNull(g.onTurn(5, 100, 9_500))
        assertNull(g.onTime(15_000))
    }

    @Test fun endsOnceWhenThereIsNoTurnForAWhile() {
        g.onTurn(5, 100, 0)
        g.onTurn(-1, -1, 1_000); g.onTurn(-1, -1, 8_000)
        assertEquals(Guide.Step.End, g.onTime(11_000))
        assertNull(g.onTime(20_000)); assertNull(g.onTurn(-1, -1, 21_000))
        assertEquals(show(RIGHT, 100), g.onTurn(5, 100, 22_000))
    }

    @Test fun endsWhenOsmAndGoesSilentOrCloses() {
        g.onTurn(5, 100, 0)
        assertNull(g.onTime(119_000)); assertEquals(Guide.Step.End, g.onTime(120_000))
        g.onTurn(5, 100, 130_000); g.onClosed(131_000)
        assertNull(g.onTime(135_000)); assertEquals(Guide.Step.End, g.onTime(141_000))
    }

    @Test fun nothingHappensWithoutARoute() {
        assertNull(g.onTurn(-1, -1, 0)); assertNull(g.onTurn(0, 50, 0)); assertNull(g.onTurn(99, 50, 0)); assertNull(g.onTurn(5, -1, 0))
        assertNull(g.onTime(500_000))
        assertNull(g.current)
    }

    @Test fun currentKeepsTheRealDistanceForThePhone() {
        g.onTurn(5, 3_000, 0)
        assertEquals(show(RIGHT, 3_000), g.current)
        g.onTurn(5, 2_995, 100)
        assertEquals(show(RIGHT, 2_995), g.current)
        g.onTurn(-1, -1, 200); g.onTime(10_200)
        assertNull(g.current)
    }
}
