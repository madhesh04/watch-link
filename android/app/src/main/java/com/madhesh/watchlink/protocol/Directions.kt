package com.madhesh.watchlink.protocol

import java.time.LocalDateTime

/**
 * Directions carried in the watch's weather record: the weather picture is the arrow, the
 * temperature is the distance, and the place is the road. Our own watch face draws them.
 */
object Directions {
    /** [code] is the weather code, and so the number of the picture in the face. Only codes 0 to 17 are known. */
    enum class Arrow(val code: Int) {
        NONE(0), STRAIGHT(1), LEFT(2), SLIGHT_LEFT(3), SHARP_LEFT(4), RIGHT(5), SLIGHT_RIGHT(6), SHARP_RIGHT(7),
        KEEP_LEFT(8), KEEP_RIGHT(9), U_TURN(10), U_TURN_RIGHT(11), OFF_ROUTE(12), ROUNDABOUT(13),
        /** Our own: the next turn is further away than the watch can count. */
        STRAIGHT_FAR(14);

        companion object {
            /** OsmAnd numbers its turns 1 to 14; 13 and 14 are both roundabouts. */
            fun ofOsmAnd(type: Int) = if (type == 14) ROUNDABOUT else entries.firstOrNull { it.code == type } ?: NONE
        }
    }

    /** Turns on the watch's weather display. The working reference sends it before every record. */
    val switchOn = Wire.short(0x03, 0x2D, byteArrayOf(0xAA.toByte(), 0, 0, 0))

    private const val FIXED = 201
    private const val ROAD_MAX = 29
    private const val OFFSET = 100
    private const val MAX_TENS = 155
    const val MAX_METRES = MAX_TENS * 10

    /** What the watch shows, in tens of metres. */
    fun tens(metres: Int) = ((metres.coerceIn(0, MAX_METRES) + 5) / 10).coerceIn(1, MAX_TENS)

    /** The face shows tens of metres followed by a drawn "0 m", because one byte cannot hold more. */
    fun record(arrow: Arrow, metres: Int, road: String, now: LocalDateTime): ByteArray {
        val name = Messages.fit(road.ifBlank { "Route" }, ROAD_MAX).toByteArray()
        val body = ByteArray(FIXED + name.size)
        val tens = tens(metres)
        listOf(3, now.monthValue, now.dayOfMonth, now.hour, now.minute, now.second, now.dayOfWeek.value,
            arrow.code, tens + OFFSET, tens + OFFSET, tens + OFFSET).forEachIndexed { i, v -> body[i] = v.toByte() }
        // Sections that follow: sun times, hours, days, then the length of the name.
        body[18] = 1; body[19] = 0x30; body[20] = 7
        body[21] = name.size.toByte(); body[22] = 1
        sun(body, 32); days(body, 180, arrow, tens)
        body[114] = 1; sun(body, 115); days(body, 119, arrow, tens)
        body[150] = name.size.toByte()
        name.copyInto(body, 151)
        name.copyInto(body, FIXED)
        return body
    }

    /** Sunrise 00:00 to sunset 23:59, so the watch has no reason to pick a night picture. */
    private fun sun(body: ByteArray, at: Int) { body[at + 2] = 23; body[at + 3] = 59 }

    private fun days(body: ByteArray, at: Int, arrow: Arrow, tens: Int) = repeat(5) {
        body[at + it * 3] = arrow.code.toByte()
        body[at + it * 3 + 1] = (tens + OFFSET).toByte()
        body[at + it * 3 + 2] = (tens + OFFSET).toByte()
    }
}
