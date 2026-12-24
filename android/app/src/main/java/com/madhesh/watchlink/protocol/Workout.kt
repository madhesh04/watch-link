package com.madhesh.watchlink.protocol

import java.time.*
import java.util.Locale

/** The totals of one workout. Times in seconds; [active] leaves out pauses. */
data class Workout(
    val start: Long, val sport: Int, val seconds: Int, val active: Int, val metres: Int, val steps: Int, val calories: Int,
    val heartAverage: Int, val heartMax: Int, val heartMin: Int
) {
    val secondsPerKm get() = if (metres < 10 || active <= 0) null else Math.round(active * 1000.0 / metres).toInt()

    companion object {
        const val OUTDOOR_WALK = 0x10
        private const val SIZE = 118
        private const val DAY = 24 * 3600L

        fun parse(p: ByteArray, zone: ZoneId): Workout? {
            if (p.size < SIZE) return null
            val start = startOf(p) ?: return null
            val active = p.i32(21)
            // The watch counts the end in its own local time.
            val whole = (p.i32(102).toLong() and 0xFFFFFFFFL) - start.toEpochSecond(ZoneOffset.UTC)
            return Workout(start.atZone(zone).toEpochSecond(), p.u8(0), if (whole in 1..DAY) whole.toInt() else active, active,
                p.i32(29), p.i32(17), p.i32(25), p.u8(33), p.u8(34), p.u8(35))
        }

        /** Workouts and their routes are matched by the second they started. */
        internal fun startOf(head: ByteArray) = try {
            LocalDateTime.of(head.u16(1), head.u8(3), head.u8(4), head.u8(5), head.u8(6), head.u8(7)).takeIf { it.year in 2020..2099 }
        } catch (_: DateTimeException) { null }
    }
}

/** Where a workout went. The watch gives the points no times. */
class Route(val start: Long, val points: List<Point>) {
    data class Point(val lat: Double, val lon: Double)

    /** Eight bytes a point, in ten-millionths of a degree. */
    fun pack(): ByteArray = java.nio.ByteBuffer.allocate(points.size * 8).also { b ->
        for (p in points) b.putInt(Math.round(p.lat * SCALE).toInt()).putInt(Math.round(p.lon * SCALE).toInt())
    }.array()

    /** A file for map and sports apps. The times are spread evenly over the workout. */
    fun gpx(name: String, workout: Workout) = buildString {
        val title = name.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"Watch Link\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        append("<trk><name>$title</name><desc>Point times are estimated.</desc><trkseg>\n")
        for ((i, p) in points.withIndex()) {
            val time = Instant.ofEpochSecond(workout.start + workout.seconds.toLong() * i / maxOf(1, points.size - 1))
            append(String.format(Locale.ROOT, "<trkpt lat=\"%.7f\" lon=\"%.7f\"><time>%s</time></trkpt>\n", p.lat, p.lon, time))
        }
        append("</trkseg></trk>\n</gpx>\n")
    }

    companion object {
        private const val SCALE = 1e7
        private const val HEAD = 21
        private const val BLOCK = 9
        private const val FIX = 5
        private const val POSITIVE = 0x8000

        fun unpack(start: Long, data: ByteArray): Route {
            val b = java.nio.ByteBuffer.wrap(data)
            return Route(start, List(data.size / 8) { Point(b.getInt() / SCALE, b.getInt() / SCALE) })
        }

        /** Blocks with a full position, each followed by points given as offsets from it. */
        fun parse(head: ByteArray, data: ByteArray, zone: ZoneId): Route? {
            if (head.size < HEAD) return null
            val start = Workout.startOf(head) ?: return null
            val out = mutableListOf<Point>()
            var base: Point? = null
            var at = 0
            while (at < data.size) {
                if (data.u8(at) == 1) {
                    if (at + BLOCK > data.size) break
                    val lon = degrees(data.u16(at + 1), data.u16(at + 3))
                    val lat = degrees(data.u16(at + 5), data.u16(at + 7))
                    // Zero means the watch had no position yet.
                    base = Point(lat, lon).takeIf { (lat != 0.0 || lon != 0.0) && Math.abs(lat) <= 90 && Math.abs(lon) <= 180 }
                    at += BLOCK
                } else {
                    if (at + FIX > data.size) break
                    val flags = data.u8(at)
                    fun offset(value: Int, up: Boolean) = value / 600_000.0 * if (up) 1 else -1
                    base?.let { out += Point(it.lat + offset(data.u16(at + 3), flags and 0x80 != 0), it.lon + offset(data.u16(at + 1), flags and 0x40 != 0)) }
                    at += FIX
                }
            }
            return Route(start.atZone(zone).toEpochSecond(), out)
        }

        /** Degrees and whole minutes as DDMM, with ten-thousandths of a minute beside them. */
        private fun degrees(whole: Int, fraction: Int): Double {
            val v = whole and POSITIVE.inv()
            val size = v / 100 + (v % 100 + fraction / 10_000.0) / 60
            return if (whole and POSITIVE != 0) size else -size
        }
    }
}

/** Which movements start a workout by themselves. Switches this app does not know keep their value. */
class Detection private constructor(private val switches: ByteArray) {
    fun isOn(which: Int) = switches[which] == ON
    fun with(which: Int, on: Boolean) = Detection(switches.copyOf().also { it[which] = if (on) ON else OFF })
    fun packet() = Wire.short(0x03, 0x49, switches + 0)
    override fun equals(other: Any?) = other is Detection && switches.contentEquals(other.switches)
    override fun hashCode() = switches.contentHashCode()

    companion object {
        const val WALKING = 0
        const val RUNNING = 1
        const val CYCLING = 2
        const val PAUSE = 3
        const val END = 4
        const val ELLIPTICAL = 5
        const val ROWING = 6
        private const val COUNT = 9
        private const val ON = 0xAA.toByte()
        private const val OFF = 0x55.toByte()

        /** The watch's answer: a status byte, then the switches. */
        fun parse(p: ByteArray) = if (p.size <= COUNT) null else Detection(p.copyOfRange(1, 1 + COUNT))
    }
}

internal fun ByteArray.i32(at: Int) = u16(at) or (u16(at + 2) shl 16)
