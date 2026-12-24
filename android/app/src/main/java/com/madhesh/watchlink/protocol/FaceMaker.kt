package com.madhesh.watchlink.protocol

import java.io.ByteArrayOutputStream

/** A picture for a face, as ARGB. Without [alpha] it covers everything behind it. */
class Picture(val width: Int, val height: Int, val pixels: IntArray, val alpha: Boolean)

/** What the owner chose for a photo face, and where that puts things on the 390 by 450 screen. */
data class PhotoStyle(val place: Place = Place.BOTTOM, val date: Boolean = true, val steps: Boolean = false, val battery: Boolean = false, val ink: Ink = Ink.WHITE) {
    enum class Place { TOP, MIDDLE, BOTTOM }
    enum class Ink(val argb: Int) { WHITE(-1), TEAL(0xFF4FDBE0.toInt()), YELLOW(0xFFFFD54F.toInt()), BLACK(0xFF000000.toInt()) }

    val clockY get() = when (place) { Place.TOP -> EDGE; Place.MIDDLE -> (HEIGHT - blockHeight) / 2; Place.BOTTOM -> HEIGHT - EDGE - blockHeight }
    val blockHeight get() = CLOCK_H + if (date) DATE_H else 0
    val dateY get() = clockY + CLOCK_H
    val factsY get() = if (place == Place.BOTTOM) EDGE else HEIGHT - EDGE - FACT_H
    val stepsX get() = if (battery) 62 else 130
    val batteryX get() = if (steps) 238 else 150

    companion object {
        const val WIDTH = 390; const val HEIGHT = 450
        /** Clear of the rounded corners. */
        private const val EDGE = 40
        const val DIGIT = 76; const val COLON = 28; const val CLOCK_H = 104
        const val CLOCK_X = (WIDTH - 4 * DIGIT - COLON) / 2
        const val WEEK = 84; const val DAY = 21; const val MONTH = 84; const val GAP = 8; const val DATE_H = 40
        const val WEEK_X = (WIDTH - WEEK - MONTH - 2 * DAY - 2 * GAP) / 2
        const val DAY_X = WEEK_X + WEEK + GAP
        const val MONTH_X = DAY_X + 2 * DAY + GAP
        const val FACT = 20; const val FACT_H = 32; const val ICON = 38
        /** The names the watch looks for, taken from the faces it came with. */
        val WEEK_NAMES = listOf("mon", "tue", "wed", "thur", "fri", "sat", "sun")
        val MONTH_NAMES = listOf("jan", "feb", "mar", "apr", "may", "june", "july", "aug", "sept", "oct", "nov", "dec")
    }
}

/** Writes face files. The layout only uses items and fields seen in the faces made for this watch. */
object FaceMaker {
    /** [clock]: 0 to 9 and the colon. [week] from Monday, [month] from January. [facts]: the digits for steps and battery. */
    fun photo(style: PhotoStyle, back: Picture, preview: Picture, clock: List<Picture>, week: List<Picture>, day: List<Picture>, month: List<Picture>, facts: List<Picture>): ByteArray {
        val fonts = linkedMapOf("clock" to clock.mapIndexed { i, p -> "clock_$i" to p })
        val items = mutableListOf(item("time", PhotoStyle.CLOCK_X, style.clockY, 4 * PhotoStyle.DIGIT + PhotoStyle.COLON, PhotoStyle.CLOCK_H, "clock", 11, true))
        if (style.date) {
            fonts["week"] = week.mapIndexed { i, p -> "week_en_${PhotoStyle.WEEK_NAMES[i]}" to p }
            fonts["day"] = day.mapIndexed { i, p -> "day_$i" to p }
            fonts["month"] = month.mapIndexed { i, p -> "month_en_${PhotoStyle.MONTH_NAMES[i]}" to p }
            items += item("week", PhotoStyle.WEEK_X, style.dateY, PhotoStyle.WEEK, PhotoStyle.DATE_H, "week", 7, false, ", \"style\": 0")
            items += item("day", PhotoStyle.DAY_X, style.dateY, 2 * PhotoStyle.DAY, PhotoStyle.DATE_H, "day", 10, false)
            items += item("month", PhotoStyle.MONTH_X, style.dateY, PhotoStyle.MONTH, PhotoStyle.DATE_H, "month", 12, false, ", \"style\": 0, \"dmonth\": 0")
        }
        if (style.steps || style.battery) fonts["facts"] = facts.mapIndexed { i, p -> "facts_$i" to p }
        if (style.steps) items += item("step", style.stepsX + PhotoStyle.ICON, style.factsY, 5 * PhotoStyle.FACT, PhotoStyle.FACT_H, "facts", 10, true)
        if (style.battery) items += item("battery", style.batteryX + PhotoStyle.ICON, style.factsY, 3 * PhotoStyle.FACT, PhotoStyle.FACT_H, "facts", 10, true, ", \"style\": 0")
        val layout = """{"version": 1, "clouddialversion": 3, "preview": "preview_24bit.png", "name": "Photo", "author": "Watch Link", "description": "GTX10", "deviceId": "GTX10", """ +
            """"bluetooth": false, "disturb": false, "battery": false, "compress": "LZ4", "bkground": "back_24bit.png", "item": [${items.joinToString(", ")}]}"""
        val list = """{"item": [${fonts.keys.joinToString(", ") { """{"name": "$it", "bpp": 16, "format": "png"}""" }}]}"""
        return archive(listOf("iwf.json" to layout.toByteArray(), "font.json" to list.toByteArray(), "back_24bit.png" to picture(back), "preview_24bit.png" to picture(preview)) +
            fonts.values.flatten().map { (name, p) -> name + "_24bit" to picture(p) })
    }

    private fun item(type: String, x: Int, y: Int, w: Int, h: Int, font: String, count: Int, add: Boolean, more: String = "") =
        """{"widget": "custom", "type": "$type", ${if (add) "\"isShowAddwh\": true, " else ""}"x": $x, "y": $y, "w": $w, "h": $h, "fgcolor": "0xFFFFFFFF", "fgrender": "0xFFFFFFFF", "align": "left"$more, "font": "$font", "fontnum": $count}"""

    private fun archive(members: List<Pair<String, ByteArray>>): ByteArray {
        val head = ByteArrayOutputStream(); val body = ByteArrayOutputStream()
        head.write("iwf\u0000".toByteArray() + le16(1) + le16(members.size))
        val start = 8 + 40 * members.size
        for ((name, data) in members) {
            head.write(name.toByteArray().copyOf(32) + le32(start + body.size()) + le32(data.size))
            body.write(data)
        }
        return head.toByteArray() + body.toByteArray()
    }

    /** Sixteen threshold steps, so that skies do not turn into stripes at the watch's 65,536 colours. */
    private val BAYER = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)

    internal fun picture(p: Picture): ByteArray {
        val each = if (p.alpha) 3 else 2
        val raw = ByteArray(p.pixels.size * each)
        for ((i, c) in p.pixels.withIndex()) {
            val nudge = if (p.alpha) 0 else BAYER[i / p.width % 4 * 4 + i % p.width % 4]
            val r = minOf(255, (c shr 16 and 255) + nudge / 2) shr 3; val g = minOf(255, (c shr 8 and 255) + nudge / 4) shr 2; val b = minOf(255, (c and 255) + nudge / 2) shr 3
            val v = r shl 11 or (g shl 5) or b
            raw[i * each] = v.toByte(); raw[i * each + 1] = (v shr 8).toByte()
            if (p.alpha) raw[i * each + 2] = (c ushr 24).toByte()
        }
        return "RAW\u0000".toByteArray() + le16(p.width) + le16(p.height) + byteArrayOf(0x85.toByte(), if (p.alpha) 0x66 else 0) + ByteArray(6) + lz4(raw)
    }

    /** One LZ4 block. The format wants the last 5 bytes plain and no match starting in the last 12. */
    internal fun lz4(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(data.size / 2)
        val seen = IntArray(1 shl 16) { -1 }
        var at = 0; var anchor = 0
        fun more(length: Int) { var v = length - 15; while (v >= 255) { out.write(255); v -= 255 }; out.write(v) }
        fun plain(until: Int, match: Int) {
            val n = until - anchor
            out.write(minOf(n, 15) shl 4 or minOf(match, 15))
            if (n >= 15) more(n)
            out.write(data, anchor, n)
        }
        while (at <= data.size - 12) {
            val key = (data.i32(at) * -1640531535) ushr 16
            val old = seen[key]
            seen[key] = at
            if (old < 0 || at - old > 0xFFFF || data.i32(old) != data.i32(at)) { at++; continue }
            var length = 4
            while (length < data.size - 5 - at && data[old + length] == data[at + length]) length++
            plain(at, length - 4)
            out.write(at - old); out.write(at - old shr 8)
            if (length - 4 >= 15) more(length - 4)
            at += length; anchor = at
        }
        plain(data.size, 0)
        return out.toByteArray()
    }
}
