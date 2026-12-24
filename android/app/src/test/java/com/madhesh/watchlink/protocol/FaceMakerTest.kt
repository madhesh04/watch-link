package com.madhesh.watchlink.protocol

import java.util.Random
import org.junit.Assert.*
import org.junit.Test

class FaceMakerTest {
    /** Reads LZ4 the strict way, as the watch must. */
    private fun unlz4(src: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream(); var i = 0; var all = ByteArray(1 shl 20); var n = 0
        fun ext(v: Int): Int { var t = v; if (v == 15) while (true) { val b = src.u8(i++); t += b; if (b != 255) break }; return t }
        while (true) {
            val token = src.u8(i++); val lit = ext(token shr 4)
            System.arraycopy(src, i, all, n, lit); i += lit; n += lit
            if (i == src.size) return all.copyOf(n)
            val off = src.u16(i); i += 2; assertTrue(off in 1..n)
            repeat(ext(token and 15) + 4) { all[n] = all[n - off]; n++ }
        }
    }

    @Test fun lz4RoundTrips() {
        val r = Random(5)
        for (n in listOf(0, 1, 5, 12, 13, 14, 300, 70_000, 351_000)) {
            for (d in listOf(ByteArray(n), ByteArray(n).also(r::nextBytes), ByteArray(n) { (it / 7 % 23).toByte() }, ByteArray(n) { if (it % 900 < 400) 1 else r.nextInt().toByte() }))
                assertArrayEquals("$n", d, unlz4(FaceMaker.lz4(d)))
        }
    }

    private fun members(b: ByteArray) = (0 until b.u16(6)).associate { val at = 8 + it * 40; String(b, at, 32).trimEnd('\u0000') to b.copyOfRange(b.i32(at + 32), b.i32(at + 32) + b.i32(at + 36)) }
    private fun p(w: Int, h: Int, alpha: Boolean = true) = Picture(w, h, IntArray(w * h) { it * 7919 or (it shl 24) }, alpha)
    private fun face(s: PhotoStyle) = FaceMaker.photo(s, p(390, 450, false), p(214, 246, false), List(11) { p(if (it == 10) PhotoStyle.COLON else PhotoStyle.DIGIT, PhotoStyle.CLOCK_H) },
        List(7) { p(PhotoStyle.WEEK, PhotoStyle.DATE_H) }, List(10) { p(PhotoStyle.DAY, PhotoStyle.DATE_H) }, List(12) { p(PhotoStyle.MONTH, PhotoStyle.DATE_H) }, List(10) { p(PhotoStyle.FACT, PhotoStyle.FACT_H) })

    @Test fun everyStyleIsAFaceForThisWatchThatStaysOnTheScreen() {
        val both = listOf(true, false)
        for (place in PhotoStyle.Place.entries) for (date in both) for (steps in both) for (battery in both) {
            val file = face(PhotoStyle(place, date, steps, battery))
            assertNull(FaceFile.problem(file))
            val m = members(file); val json = String(m["iwf.json"]!!)
            val boxes = Regex("\"x\": (\\d+), \"y\": (\\d+), \"w\": (\\d+), \"h\": (\\d+)").findAll(json).map { g -> g.groupValues.drop(1).map { it.toInt() } }.toList()
            assertEquals(1 + (if (date) 3 else 0) + (if (steps) 1 else 0) + (if (battery) 1 else 0), boxes.size)
            for ((i, a) in boxes.withIndex()) {
                assertTrue("$a", a[0] >= 0 && a[1] >= 30 && a[0] + a[2] <= 390 && a[1] + a[3] <= 420)
                for (b in boxes.drop(i + 1)) assertFalse("$a over $b", a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3])
            }
            // Every font that is named has all its pictures.
            for (g in Regex("\"font\": \"(\\w+)\", \"fontnum\": (\\d+)").findAll(json)) assertEquals(g.groupValues[2].toInt(), m.keys.count { it.startsWith(g.groupValues[1] + "_") })
            assertEquals(json.count { it == '{' }, json.count { it == '}' })
        }
    }

    @Test fun usesTheSameNamesAndFieldsAsAFaceThatWorks() {
        val ours = String(members(face(PhotoStyle(steps = true, battery = true)))["iwf.json"]!!)
        val known = setOf("version", "clouddialversion", "preview", "name", "author", "description", "deviceId", "bluetooth", "disturb", "battery", "compress", "bkground", "item",
            "widget", "type", "isShowAddwh", "x", "y", "w", "h", "fgcolor", "fgrender", "align", "font", "fontnum", "style", "dmonth")
        assertTrue(known.containsAll(Regex("\"(\\w+)\": ").findAll(ours).map { it.groupValues[1] }.toSet()))
    }

    @Test fun picturesKeepTheirColours() {
        val red = FaceMaker.picture(Picture(20, 1, IntArray(20) { 0x80FF0000.toInt() }, true))
        assertEquals(20, red.u16(4)); assertEquals(1, red.u16(6)); assertEquals(0x85, red.u8(8)); assertEquals(0x66, red.u8(9))
        val raw = unlz4(red.copyOfRange(16, red.size)); assertEquals(0xF800, raw.u16(0)); assertEquals(0x80, raw.u8(2))
        for ((c, v) in listOf(-1 to 0xFFFF, 0xFF000000.toInt() to 0)) {
            val flat = FaceMaker.picture(Picture(8, 8, IntArray(64) { c }, false)); assertEquals(0, flat.u8(9))
            val d = unlz4(flat.copyOfRange(16, flat.size)); assertEquals(128, d.size); for (i in 0 until 64) assertEquals(v, d.u16(i * 2))
        }
    }
}
