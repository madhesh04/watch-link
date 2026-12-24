package com.madhesh.watchlink.protocol

import java.time.*

/** Weather for the watch, in degrees Celsius. [code] is the watch's own picture number for daytime. [days] starts tomorrow. */
data class Forecast(val code: Int, val now: Double, val high: Double, val low: Double, val humidity: Int, val uv: Double, val daylight: Boolean,
                    val sunrise: LocalTime, val sunset: LocalTime, val days: List<Day>) {
    data class Day(val code: Int, val high: Double, val low: Double)

    fun record(place: String, at: LocalDateTime): ByteArray {
        val name = Messages.fit(place, 29).toByteArray()
        val b = ByteArray(FIXED + name.size)
        val picture = if (daylight) code else when (code) { 1 -> 11; 2 -> 12; else -> code }
        listOf(3, at.monthValue, at.dayOfMonth, at.hour, at.minute, at.second, at.dayOfWeek.value, picture, temperature(now), temperature(high), temperature(low))
            .forEachIndexed { i, v -> b[i] = v.toByte() }
        b[15] = humidity.toByte(); b[16] = Math.round(uv).toByte()
        // The lengths of what follows: sun times, hours, days and the name.
        b[18] = 1; b[19] = 0x30; b[20] = 7; b[21] = name.size.toByte(); b[22] = 1
        // The hours are not known to work; the working reference repeats the rest inside them.
        b[112] = b[15]; b[113] = b[16]; b[114] = 1
        for ((sun, rest) in listOf(32 to 180, 115 to 119)) {
            listOf(sunrise.hour, sunrise.minute, sunset.hour, sunset.minute).forEachIndexed { i, v -> b[sun + i] = v.toByte() }
            days.take(5).forEachIndexed { i, d -> b[rest + i * 3] = d.code.toByte(); b[rest + i * 3 + 1] = temperature(d.high).toByte(); b[rest + i * 3 + 2] = temperature(d.low).toByte() }
        }
        b[150] = name.size.toByte()
        name.copyInto(b, 151); name.copyInto(b, FIXED)
        return b
    }

    companion object {
        private const val FIXED = 201
        private fun temperature(c: Double) = (Math.round(c).toInt() + 100).coerceIn(0, 255)

        /** From the World Meteorological Organization's codes, which the weather service uses. Zero is unknown. */
        fun codeFor(wmo: Int) = when (wmo) {
            0, 1 -> 1; 2 -> 2; 3 -> 3
            45, 48 -> 17
            51, 53, 55, 80, 81 -> 6
            61, 63 -> 4
            65, 82, 95, 96, 99 -> 5
            56, 57, 66, 67 -> 8
            71, 73, 75, 77, 85, 86 -> 7
            else -> 0
        }
    }
}
