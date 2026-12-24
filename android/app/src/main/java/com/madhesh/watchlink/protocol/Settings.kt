package com.madhesh.watchlink.protocol

import java.time.ZonedDateTime

/** The watch settings this app can change. Each one is sent only when the user asks for it. */
object Settings {
    private const val SETTING = 0x03
    private const val ON = 0xAA
    private const val OFF = 0x55

    /**
     * [features] is the watch's second feature table. It says whether half-hour time zones work;
     * without it, the older form without a time zone is sent.
     */
    fun time(now: ZonedDateTime, features: ByteArray?): ByteArray {
        val base = le16(now.year) + bytes(now.monthValue, now.dayOfMonth, now.hour, now.minute, now.second, now.dayOfWeek.value - 1)
        if (features == null) return Wire.short(SETTING, 0x01, base)
        val fine = features.size > 1 && features.u8(1) and 4 != 0
        val seconds = now.offset.totalSeconds
        val size = Math.abs(seconds) / if (fine) 36 else 3600
        // West of Greenwich is sent as half a day plus the distance.
        val zone = if (seconds >= 0) size else (if (fine) 1200 else 12) + size
        return Wire.short(SETTING, 0x01, base + ByteArray(4) + le16(zone))
    }

    /** Units, language and clock style share one command, so all of them are always sent. */
    fun units(metric: Boolean, clock24: Boolean, language: String): ByteArray {
        val unit = if (metric) 1 else 2
        return Wire.short(SETTING, 0x11, bytes(unit, unit, unit, 0x4B, LANGUAGES[language] ?: 2, if (clock24) 1 else 2, 0, 0, 1, 1, 0, 0, unit))
    }

    fun raiseToWake(on: Boolean) = Wire.short(SETTING, 0x28, bytes(flag(on), 5, 1, 0, 0, 23, 59))

    /** Whether the watch may ring the phone. */
    fun findPhone(on: Boolean) = Wire.short(SETTING, 0x26, bytes(flag(on), 0, 0, 0))

    fun stepGoal(steps: Int) = Wire.short(SETTING, 0x03, byteArrayOf(0) + le32(steps) + bytes(0, 0, 0, 0, 1, 0, 0, 0, 0, 0))

    /** Measuring through the day. The watch wants its heart-rate zones along with it, which come from the age. */
    fun heartRate(on: Boolean, age: Int): ByteArray {
        val max = 220 - age
        fun part(percent: Int) = max * percent / 100
        return Wire.short(SETTING, 0x24, bytes(part(60), part(70), part(90), max, part(50), part(60), part(70), part(80), part(90),
            0x14, if (on) 1 else 0, 1, 0, 0, 23, 59))
    }

    /** A reminder every so many minutes between two times of day, every day, with a pause from 12:00 to 14:00. */
    data class Reminder(val on: Boolean, val every: Int, val from: Int, val until: Int)

    fun move(r: Reminder) = Wire.short(SETTING, 0x47, bytes(if (r.on) 1 else 0, r.every, r.every shr 8, r.from / 60, r.from % 60,
        r.until / 60, r.until % 60, 0x7F, 0, 1, 1, 12, 0, 14, 0))

    fun drink(r: Reminder) = Wire.short(SETTING, 0x60, bytes(if (r.on) 1 else 0, r.from / 60, r.from % 60, r.until / 60, r.until % 60,
        0x7F, r.every, 0, 1, 12, 0, 14, 0))

    /** Starts or stops the alert on the watch itself. */
    fun findWatch(start: Boolean) = Wire.short(0x06, 0x04, bytes(if (start) 0 else 1, 0, 0, 0))

    /** Brightness in percent, and the hours in which the watch dims itself, in minutes from midnight. */
    data class Display(val brightness: Int, val dimAtNight: Boolean, val from: Int, val until: Int) {
        fun packet() = Wire.short(SETTING, 0x32, bytes(((brightness + 10) / 20).coerceIn(1, 5) * 20, 1, 0, if (dimAtNight) 3 else 1,
            from / 60, from % 60, until / 60, until % 60, 0x14, 6))

        companion object {
            fun parse(p: ByteArray): Display? {
                if (p.size < 10) return null
                return Display(p.u8(0), p.u8(3) == 3, p.u8(4) * 60 + p.u8(5), p.u8(6) * 60 + p.u8(7))
            }
        }
    }

    /** The watch's own numbers for its languages. */
    val LANGUAGES = listOf("zh", "en", "fr", "de", "it", "es", "ja", "pl", "cs", "ro", "lt", "nl", "sl", "hu", "ru", "uk", "sk", "da",
        "hr", "id", "ko", "hi", "pt", "tr", "th", "vi", "my", "fil", "zh-TW", "el", "ar", "ms", "sr", "bg").withIndex().associate { it.value to it.index + 1 }

    private fun flag(on: Boolean) = if (on) ON else OFF
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
}
