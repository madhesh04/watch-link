package com.madhesh.watchlink.protocol

import com.madhesh.watchlink.protocol.Health.Kind
import com.madhesh.watchlink.protocol.Health.Reading
import java.time.*

/** One day cut into the pieces that Health Connect takes. Nothing in it lies in the future. [heart] is by the start of its hour. */
class DayShare(val steps: List<Hour>, val sleeps: List<List<Reading>>, val heart: Map<Long, List<Reading>>, val oxygen: List<Reading>) {
    class Hour(val start: Long, val end: Long, val steps: Int, val metres: Int)

    companion object {
        private const val HOUR = 3600L
        /** A longer break starts another sleep. */
        private const val APART = HOUR

        fun of(date: LocalDate, zone: ZoneId, readings: List<Reading>, now: Long): DayShare {
            val start = date.atStartOfDay(zone).toEpochSecond()
            val past = readings.filter { it.time < now }.sortedBy { it.time }
            val day = past.filter { it.time in start until date.plusDays(1).atStartOfDay(zone).toEpochSecond() }.groupBy { it.kind }
            fun hours(kind: Kind) = day[kind].orEmpty().groupBy { it.time - Math.floorMod(it.time - start, HOUR) }
            return DayShare(hours(Kind.STEPS).map { (from, r) -> Hour(from, minOf(from + HOUR, now), r.sumOf { it.a }, r.sumOf { it.b }) },
                sleeps(HealthDay.of(date, zone, past).sleep, now), hours(Kind.HEART), day[Kind.OXYGEN].orEmpty())
        }

        /** Stages may not overlap, so one that runs into the next is cut short. */
        private fun sleeps(all: List<Reading>, now: Long): List<List<Reading>> {
            val out = mutableListOf<MutableList<Reading>>()
            for ((i, r) in all.withIndex()) {
                val end = minOf(r.time + r.b * 60L, all.getOrNull(i + 1)?.time ?: Long.MAX_VALUE, now)
                val minutes = ((end - r.time) / 60).toInt()
                if (minutes <= 0) continue
                val before = out.lastOrNull()?.last()
                if (before == null || r.time - (before.time + before.b * 60L) > APART) out += mutableListOf<Reading>()
                out.last() += r.copy(b = minutes)
            }
            return out.filter { s -> s.any { it.a != Health.AWAKE } }
        }
    }
}
