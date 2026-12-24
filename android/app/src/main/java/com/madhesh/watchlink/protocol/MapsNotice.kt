package com.madhesh.watchlink.protocol

import com.madhesh.watchlink.protocol.Directions.Arrow
import java.util.Locale

/**
 * Reads the next turn from Google Maps' navigation notification. Google publishes no format for it. Seen in
 * version 11.71: the distance, the name of the road, and the direction only as a picture, see [MapsShape].
 * English words such as "turn left" are read too, in case a version has them.
 */
object MapsNotice {
    /** [arrow] is null when the words do not say which way to go, [metres] when there is no distance, as happens right at a turn. */
    data class Turn(val arrow: Arrow?, val metres: Int?, val text: String)

    private val DISTANCE = Regex("""(\d[\d.,]*)\s?(km|mi|m|ft|yd)\b""", RegexOption.IGNORE_CASE)

    /** The fields in the order they are searched. The line with the arrival time must not be among them: its distance is the whole route's. */
    fun parse(vararg fields: String?): Turn? {
        val lines = fields.mapNotNull { it?.replace('\u00A0', ' ')?.replace('\u202F', ' ')?.replace(Regex("\\s+"), " ")?.trim()?.ifEmpty { null } }.distinct()
        val metres = lines.firstNotNullOfOrNull(::metres)
        val words = lines.map { it.replace(DISTANCE, " ").trim(' ', '-', '–', '·', '•', ',') }.filter { it.isNotEmpty() }
        if (metres == null && words.isEmpty()) return null
        return Turn(words.firstNotNullOfOrNull(::arrow), metres, words.joinToString(", "))
    }

    fun metres(text: String): Int? {
        val (number, unit) = DISTANCE.find(text)?.destructured ?: return null
        val kind = unit.lowercase(Locale.ROOT)
        // Large units have decimals, "1.2 km"; small ones only thousands, "1,200 ft".
        val value = (if (kind == "km" || kind == "mi") number.replace(',', '.') else number.replace(Regex("[.,]"), "")).trimEnd('.').toDoubleOrNull() ?: return null
        return Math.round(value * when (kind) { "km" -> 1000.0; "mi" -> 1609.344; "ft" -> 0.3048; "yd" -> 0.9144; else -> 1.0 }).toInt().takeIf { it in 0..1_000_000 }
    }

    /** Street names can contain "Left" too, so only the words before them count. */
    fun arrow(text: String): Arrow? {
        val said = text.lowercase(Locale.ROOT).split(Regex("\\b(onto|towards?)\\b")).first()
        fun has(vararg words: String) = words.any { Regex("\\b$it\\b").containsMatchIn(said) }
        return when {
            has("u-turn", "u turn") -> Arrow.U_TURN
            has("roundabout", "rotary", "traffic circle") -> Arrow.ROUNDABOUT
            has("sharp left") -> Arrow.SHARP_LEFT
            has("sharp right") -> Arrow.SHARP_RIGHT
            has("slight left", "slightly left", "bear left") -> Arrow.SLIGHT_LEFT
            has("slight right", "slightly right", "bear right") -> Arrow.SLIGHT_RIGHT
            has("keep left", "exit on the left", "ramp on the left") -> Arrow.KEEP_LEFT
            has("keep right", "exit on the right", "ramp on the right") -> Arrow.KEEP_RIGHT
            has("turn left", "left turn", "take the .*left") -> Arrow.LEFT
            has("turn right", "right turn", "take the .*right") -> Arrow.RIGHT
            has("continue", "head", "go straight", "straight", "merge") -> Arrow.STRAIGHT
            else -> null
        }
    }
}

/** Google Maps' picture of a turn as black and white dots, so that the same picture is known again. */
object MapsIcon {
    const val SIDE = 32

    /** From colours, row by row. Null when there is nothing to see. */
    fun of(pixels: IntArray): String? {
        fun alpha(c: Int) = c ushr 24
        val clear = pixels.any { alpha(it) < 128 }
        // Without see-through parts, whatever differs from the corner is the drawing.
        fun far(a: Int, b: Int) = listOf(0, 8, 16).sumOf { Math.abs((a shr it and 0xFF) - (b shr it and 0xFF)) } > 150
        val dots = pixels.map { if (clear) alpha(it) >= 128 else far(it, pixels[0]) }
        if (dots.none { it } || dots.all { it }) return null
        return dots.chunked(4) { four -> "0123456789abcdef"[four.fold(0) { n, on -> n * 2 + if (on) 1 else 0 }] }.joinToString("")
    }

    fun dots(icon: String) = icon.flatMap { c -> val n = c.digitToIntOrNull(16) ?: 0; listOf(8, 4, 2, 1).map { n and it != 0 } }
}
