package com.madhesh.watchlink.protocol

import org.junit.Assert.*
import org.junit.Test

class BatteryTest {
    private fun of(vararg hoursAndLevels: Pair<Int, Int>) = hoursAndLevels.map { (h, l) -> BatteryReading(h * 3600L, l) }

    @Test fun usageLeavesOutCharging() {
        assertEquals(10.0, BatteryHistory.perDay(of(0 to 50, 12 to 45, 13 to 100, 25 to 95))!!, 0.001)
    }

    @Test fun aOnePercentStepUpIsNotACharge() {
        val r = of(0 to 50, 6 to 49, 7 to 50, 24 to 45)
        assertEquals(5.0, BatteryHistory.perDay(r)!!, 0.001)
        assertNull(BatteryHistory.lastCharge(r))
    }

    @Test fun littleDataOrLongSilenceGivesNoEstimate() {
        assertNull(BatteryHistory.perDay(emptyList()))
        assertNull(BatteryHistory.perDay(of(0 to 90, 11 to 80)))
        assertNull(BatteryHistory.perDay(of(0 to 90, 20 to 90)))
        assertNull(BatteryHistory.perDay(of(0 to 90, 100 to 20)))
        assertNull(BatteryHistory.perDay(of(5 to 90, 5 to 80)))
    }

    @Test fun lastChargeIsWhereItStoppedRising() {
        assertEquals(BatteryReading(5 * 3600L, 100), BatteryHistory.lastCharge(of(0 to 20, 1 to 80, 2 to 50, 3 to 70, 4 to 99, 5 to 100, 6 to 99)))
        assertEquals(BatteryReading(1 * 3600L, 60), BatteryHistory.lastCharge(of(0 to 20, 1 to 60)))
        assertNull(BatteryHistory.lastCharge(emptyList()))
    }
}
