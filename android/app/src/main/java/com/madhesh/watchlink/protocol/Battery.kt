package com.madhesh.watchlink.protocol

/** What the watch said its battery was at a moment, in seconds and percent. */
data class BatteryReading(val time: Long, val level: Int)

/** What the saved battery readings add up to. They must be in order of time. */
object BatteryHistory {
    private const val DAY = 24 * 3600L
    /** A step up this large is charging; smaller ones are the watch changing its mind. */
    private const val CHARGED = 2

    /** Percent used in a day while not charging. Null until there is enough to go by. */
    fun perDay(all: List<BatteryReading>): Double? {
        var used = 0; var seconds = 0L
        for ((a, b) in all.zipWithNext()) if (b.level - a.level < CHARGED && b.time - a.time in 1..DAY) { used += a.level - b.level; seconds += b.time - a.time }
        return if (seconds < DAY / 2 || used < 2) null else used * DAY.toDouble() / seconds
    }

    /** Where the last charge ended, as far as readings show it. */
    fun lastCharge(all: List<BatteryReading>): BatteryReading? {
        var at = (all.size - 1 downTo 1).firstOrNull { all[it].level - all[it - 1].level >= CHARGED } ?: return null
        while (at < all.lastIndex && all[at + 1].level > all[at].level) at++
        return all[at]
    }
}
