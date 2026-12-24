package com.madhesh.watchlink.protocol

import java.time.*

/** Reads the watch's health answers. The watch only offers the current day, and the last night. */
object Health {
    const val TYPES = 0x05
    const val DATA = 0x04
    private const val HEADER = 14
    private const val NOTHING = 0xFF

    /** In the order they are fetched. [today] is part of the request. */
    enum class Kind(val code: Int, val today: Boolean, val valid: IntRange) {
        OXYGEN(0x01, true, 50..100), STRESS(0x02, true, 1..100), STEPS(0x08, true, 0..65535),
        SLEEP(0x09, false, 1..4), HRV(0x11, true, 1..254), HEART(0x03, true, 25..250),
        WORKOUT(0x0E, false, IntRange.EMPTY), ROUTE(0x05, false, IntRange.EMPTY),
        /** How loud it is around the watch, in decibels. */
        NOISE(0x0B, true, 1..140)
    }

    /**
     * One reading, with its time in seconds. Steps: steps, metres, calories. Sleep: stage, minutes.
     * Everything else: the value.
     */
    data class Reading(val kind: Kind, val time: Long, val a: Int, val b: Int = 0, val c: Int = 0)

    const val AWAKE = 1
    const val LIGHT = 2
    const val DEEP = 3
    const val REM = 4

    /** Tells the watch which kinds are wanted: twenty slots of five bytes. */
    val announcement = ByteArray(100).also { for (k in Kind.entries) it[k.ordinal * 5] = k.code.toByte() }

    fun request(kind: Kind, close: Boolean) = byteArrayOf(if (close) 1 else 0, kind.code.toByte(), if (kind.today) 1 else 0, 0, 0)

    fun isAllowed(cmd: Int, payload: ByteArray) = when (cmd) {
        TYPES -> payload.contentEquals(announcement)
        DATA -> Kind.entries.any { payload.contentEquals(request(it, false)) || payload.contentEquals(request(it, true)) }
        else -> false
    }

    /** The two parts of an answer. Null when it is damaged. */
    internal fun split(p: ByteArray): Pair<ByteArray, ByteArray>? {
        if (p.size < HEADER) return null
        val headSize = p.u16(7)
        val dataSize = p.u16(9).toLong() or (p.u16(11).toLong() shl 16)
        if (HEADER + headSize + dataSize > p.size) return null
        return p.copyOfRange(HEADER, HEADER + headSize) to p.copyOfRange(HEADER + headSize, HEADER + headSize + dataSize.toInt())
    }

    /** Null when the answer is damaged; empty when the watch has nothing. */
    fun parse(p: ByteArray, zone: ZoneId): List<Reading>? {
        val (head, data) = split(p) ?: return null
        val kind = Kind.entries.firstOrNull { it.code == p.u8(1) } ?: return null
        if (data.isEmpty()) return emptyList()
        return try {
            when (kind) {
                Kind.STEPS -> steps(head, data, zone)
                Kind.SLEEP -> sleep(head, data, zone)
                Kind.HEART -> series(kind, data, midnight(head, 0, zone) + head.u16(4) + (head.u8(6) shl 16), 1)
                Kind.NOISE -> noise(head, data, zone)
                Kind.WORKOUT, Kind.ROUTE -> null
                else -> series(kind, data, midnight(head, 0, zone) + head.u16(4) * 60L, 60)
            }
        } catch (_: IndexOutOfBoundsException) { null } catch (_: DateTimeException) { null }
    }

    private fun date(head: ByteArray, at: Int) = LocalDate.of(head.u16(at), head.u8(at + 2), head.u8(at + 3))
    private fun midnight(head: ByteArray, at: Int, zone: ZoneId) = date(head, at).atStartOfDay(zone).toEpochSecond()

    private fun steps(head: ByteArray, data: ByteArray, zone: ZoneId): List<Reading> {
        val start = midnight(head, 1, zone)
        val slot = head.u8(7) * 60L
        if (slot == 0L) return emptyList()
        return (0..data.size - 10 step 10).map { Reading(Kind.STEPS, start + it / 10 * slot, data.u16(it + 1), data.u16(it + 6), data.u16(it + 8)) }
            .filter { it.a != 0 || it.b != 0 || it.c != 0 }
    }

    private fun sleep(head: ByteArray, data: ByteArray, zone: ZoneId): List<Reading> {
        var time = date(head, 2).atTime(head.u8(6), head.u8(7)).atZone(zone).toEpochSecond()
        val out = mutableListOf<Reading>()
        for (i in 0..data.size - 2 step 2) {
            val minutes = data.u8(i + 1)
            if (data.u8(i) in Kind.SLEEP.valid && minutes > 0) out += Reading(Kind.SLEEP, time, data.u8(i), minutes)
            time += minutes * 60L
        }
        return out
    }

    /**
     * The record's number was found by asking the watch, and its layout matches the maker's description of loudness.
     * The header repeats the average, highest and lowest value, so a record that means something else is noticed.
     */
    private fun noise(head: ByteArray, data: ByteArray, zone: ZoneId): List<Reading>? {
        val out = series(Kind.NOISE, data, midnight(head, 0, zone) + head.i32(7), 1)
        if (out.isEmpty()) return out
        val average = out.sumOf { it.a } / out.size
        return out.takeIf { head.u16(16) == data.size / 2 && out.maxOf { it.a } == head.u8(14) && out.minOf { it.a } == head.u8(15) && Math.abs(average - head.u8(13)) <= 3 }
    }

    /** Pairs of "time since the last one" and value. */
    private fun series(kind: Kind, data: ByteArray, start: Long, unit: Int): List<Reading> {
        var time = start
        val out = mutableListOf<Reading>()
        for (i in 0..data.size - 2 step 2) {
            val gap = data.u8(i)
            time += gap.toLong() * unit
            if (gap != NOTHING && data.u8(i + 1) in kind.valid) out += Reading(kind, time, data.u8(i + 1))
        }
        return out
    }
}

/** One round: say what is wanted, then fetch and close each kind in turn. */
class HealthSync(private val frame: (Int, ByteArray) -> ByteArray, private val zone: ZoneId) {
    val readings = mutableListOf<Health.Reading>()
    val workouts = mutableListOf<Workout>()
    val routes = mutableListOf<Route>()
    /** What could not be read: kinds and sizes only, never the readings. */
    val problems = mutableListOf<String>()
    /** Loudness is still new, so a record that does not add up is only noted. */
    val unreadable get() = problems.count { !it.startsWith(Health.Kind.NOISE.name) }
    var done = false; private set
    private var at = -1
    private var closing = false

    fun start() = frame(Health.TYPES, Health.announcement)

    /** The next request, or null when this packet does not belong to the round or ends it. */
    fun onPacket(p: Packet.Framed): ByteArray? {
        if (done) return null
        if (at < 0) return if (p.cmd == Health.TYPES) next() else null
        val kind = Health.Kind.entries[at]
        if (p.cmd != Health.DATA || p.payload.size < 5 || p.payload.u8(1) != kind.code || (p.payload.u8(0) == 1) != closing) return null
        if (closing) return next()
        if (!read(kind, p.payload)) problems += kind.name + if (p.payload.size < 13) ", ${p.payload.size} bytes" else ", header ${p.payload.u16(7)}, data ${p.payload.u16(9) + (p.payload.u16(11) shl 16)}"
        closing = true
        return frame(Health.DATA, Health.request(kind, true))
    }

    private fun read(kind: Health.Kind, payload: ByteArray): Boolean {
        if (kind != Health.Kind.WORKOUT && kind != Health.Kind.ROUTE) return Health.parse(payload, zone)?.let { readings += it } != null
        val (head, data) = Health.split(payload) ?: return false
        // Without data there is no workout, whatever the header holds.
        if (data.isEmpty()) return true
        return if (kind == Health.Kind.WORKOUT) Workout.parse(head, zone)?.let { workouts += it } != null
        else Route.parse(head, data, zone)?.let { if (it.points.isNotEmpty()) routes += it } != null
    }

    private fun next(): ByteArray? {
        closing = false
        at++
        val kind = Health.Kind.entries.getOrNull(at)
        if (kind == null) { done = true; return null }
        return frame(Health.DATA, Health.request(kind, false))
    }
}
