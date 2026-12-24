package com.madhesh.watchlink.protocol

import com.madhesh.watchlink.protocol.Health.Kind
import com.madhesh.watchlink.protocol.Health.Reading
import java.time.*

/** One kind of reading through a day. [line] pairs the minute of the day with the value, averaged over five minutes. */
class Measure(val line: List<Pair<Int, Int>>, val low: Int, val high: Int, val average: Int, val last: Int, val lastMinute: Int, val count: Int)

/** What the night adds up to. [asleep] is in percent of the time in bed. */
data class Night(val start: Long, val end: Long, val stages: Map<Int, Int>, val wokeUp: Int, val asleep: Int, val heart: IntRange?, val heartAverage: Int?, val oxygen: IntRange?)

/** What the screen shows for one day. A night counts for the day it ends on. */
data class HealthDay(
    val date: LocalDate, val steps: Int, val metres: Int, val calories: Int, val stepsByHour: List<Int>,
    val sleep: List<Reading>, val measures: Map<Kind, Measure>, val night: Night?
) {
    val sleepMinutes get() = sleep.filter { it.a != Health.AWAKE }.sumOf { it.b }
    val empty get() = steps == 0 && sleep.isEmpty() && measures.isEmpty()

    companion object {
        private const val EVENING = 18
        private const val BLOCK = 5
        /** Kinds that are a plain value at a time. */
        val VALUES = listOf(Kind.HEART, Kind.OXYGEN, Kind.STRESS, Kind.HRV, Kind.NOISE)

        /** The span to load for a day: from the evening before. */
        fun span(date: LocalDate, zone: ZoneId): LongRange =
            date.minusDays(1).atTime(EVENING, 0).atZone(zone).toEpochSecond() until date.plusDays(1).atStartOfDay(zone).toEpochSecond()

        fun of(date: LocalDate, zone: ZoneId, all: List<Reading>): HealthDay {
            val start = date.atStartOfDay(zone).toEpochSecond()
            val evening = span(date, zone).first until date.atTime(EVENING, 0).atZone(zone).toEpochSecond()
            val day = all.filter { it.time in start until date.plusDays(1).atStartOfDay(zone).toEpochSecond() }.sortedBy { it.time }.groupBy { it.kind }
            fun minute(r: Reading) = Instant.ofEpochSecond(r.time).atZone(zone).let { it.hour * 60 + it.minute }
            val steps = day[Kind.STEPS].orEmpty()
            val hours = steps.groupBy { minute(it) / 60 }
            val sleep = all.filter { it.kind == Kind.SLEEP && it.time in evening }.sortedBy { it.time }
            return HealthDay(date, steps.sumOf { it.a }, steps.sumOf { it.b }, steps.sumOf { it.c }, List(24) { h -> hours[h].orEmpty().sumOf { it.a } }, sleep,
                VALUES.mapNotNull { kind -> day[kind]?.let { r -> kind to Measure(r.groupBy { minute(it) / BLOCK }.map { (block, part) -> block * BLOCK to mean(part) },
                    r.minOf { it.a }, r.maxOf { it.a }, mean(r), r.last().a, minute(r.last()), r.size) } }.toMap(),
                night(sleep, all))
        }

        private fun mean(r: List<Reading>) = Math.round(r.sumOf { it.a } / r.size.toFloat())

        private fun night(sleep: List<Reading>, all: List<Reading>): Night? {
            if (sleep.isEmpty()) return null
            val start = sleep.first().time; val end = sleep.maxOf { it.time + it.b * 60 }
            val stages = sleep.groupBy { it.a }.mapValues { (_, r) -> r.sumOf { it.b } }
            val total = stages.values.sum()
            // Being awake before the first or after the last sleep is not waking up.
            val inner = sleep.dropWhile { it.a == Health.AWAKE }.dropLastWhile { it.a == Health.AWAKE }
            val during = all.filter { it.time in start until end }.groupBy { it.kind }
            fun range(kind: Kind) = during[kind]?.let { r -> r.minOf { it.a }..r.maxOf { it.a } }
            return Night(start, end, stages, inner.filterIndexed { i, r -> r.a == Health.AWAKE && inner[i - 1].a != Health.AWAKE }.size,
                (total - (stages[Health.AWAKE] ?: 0)) * 100 / total, range(Kind.HEART), during[Kind.HEART]?.let(::mean), range(Kind.OXYGEN))
        }
    }
}
