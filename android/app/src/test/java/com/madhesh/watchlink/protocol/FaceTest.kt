package com.madhesh.watchlink.protocol

import org.junit.Assert.*
import org.junit.Test

class FaceTest {
    private fun list(slots: Int, free: Int, current: String, vararg names: String): ByteArray {
        val b = ByteArray(63 + names.size * 40)
        le16(slots).copyInto(b, 1); current.toByteArray().copyInto(b, 5)
        le32(free).copyInto(b, 46); b[62] = names.size.toByte()
        names.forEachIndexed { i, n -> n.toByteArray().copyInto(b, 63 + i * 40 + 10) }
        return b
    }

    @Test fun readsTheFaceList() {
        val l = FaceList.parse(list(20, 900_000, "static_2.iwf", "a.iwf", "static_2.iwf"))!!
        assertEquals("static_2.iwf", l.current)
        assertEquals(listOf("a.iwf", "static_2.iwf"), l.names)
        assertEquals("static_3.iwf", l.nextName())
        assertTrue(l.hasRoom(900_000)); assertFalse(l.hasRoom(900_001))
        assertFalse(FaceList.parse(list(2, 900_000, "a", "a", "b"))!!.hasRoom(1))
    }

    @Test fun nextNameSkipsOnesInUseAndDamagedListsAreRefused() {
        assertEquals("static_4.iwf", FaceList.parse(list(9, 1, "x", "x", "static_3.iwf"))!!.nextName())
        assertNull(FaceList.parse(ByteArray(62)))
        assertNull(FaceList.parse(list(9, 1, "x", "x", "y").copyOf(100)))
    }

    /** Reads back the literal-only stream the way the watch's unpacker does. */
    private fun unpack(p: ByteArray): ByteArray {
        var out = ByteArray(0); var at = 0
        while (at < p.size) {
            val len = (p.u8(at) shl 24) or (p.u8(at + 1) shl 16) or (p.u8(at + 2) shl 8) or p.u8(at + 3); at += 4
            val end = at + len; val before = out.size
            assertEquals("revision mark", 0x20, p.u8(at) and 0xE0)
            var c = p.u8(at++) and 0x1F
            while (true) {
                out += p.copyOfRange(at, at + c + 1); at += c + 1
                if (at >= end) break
                c = p.u8(at++); assertTrue(c < 32)
            }
            assertTrue(out.size - before <= 4096)
        }
        return out
    }

    @Test fun packingRoundTrips() {
        for (n in listOf(1, 32, 33, 4095, 4096, 4097, 20_000)) {
            val d = ByteArray(n) { (it * 31 % 251).toByte() }
            assertArrayEquals("$n", d, unpack(FaceUpload.pack(d)))
        }
    }

    private fun run(size: Int): Pair<FaceUpload, List<ByteArray>> {
        val up = FaceUpload("static_3.iwf", ByteArray(size) { it.toByte() }, 99_999, 241)
        val sent = up.start().toMutableList()
        sent += up.onPacket(hex("d108 00")); sent += up.onPacket(hex("d101 00")); sent += up.onPacket(hex("d105 00"))
        while (sent.last().u8(1) != 3) sent += up.onPacket(hex("d102 00"))
        return up to sent
    }

    @Test fun uploadFollowsTheTransferSteps() {
        val (up, sent) = run(241 * 30 + 5)
        assertEquals("d108ff9f86010002" + "static_3.iwf.lz".toByteArray().joinToString("") { "%02x".format(it) },
            sent[0].joinToString("") { "%02x".format(it) })
        assertEquals(1, sent[1].u8(1)); assertEquals(241 * 30 + 5, sent[1].u16(3))
        assertEquals("d1051e", sent[2].joinToString("") { "%02x".format(it) })
        val data = sent.filter { it.u8(1) == 2 }
        assertEquals(31, data.size); assertTrue(data.all { it.size <= 244 })
        assertEquals(241 * 30 + 5, data.sumOf { it.size - 3 })
        val end = sent.last()
        assertEquals(134, end.size)
        assertEquals(data.sumOf { d -> d.drop(3).sumOf { it.toInt() and 255 } }, end.u16(2) or (end.u16(4) shl 16))
        assertTrue(String(end, 6, 32).matches(Regex("[0-9a-f]{32}")))
        assertEquals(FaceUpload.State.RUNNING, up.state)
        up.onPacket(hex("d103 00")); assertEquals(FaceUpload.State.DONE, up.state)
        assertTrue(sent.all(Outgoing::isAllowed))
    }

    @Test fun refusalStopsTheUpload() {
        for (bad in listOf("d108 01", "d108")) {
            val up = FaceUpload("static_3.iwf", ByteArray(9), 9, 241); up.start()
            assertTrue(up.onPacket(hex(bad)).isEmpty())
            assertEquals(FaceUpload.State.FAILED, up.state)
            assertTrue(up.onPacket(hex("d108 00")).isEmpty())
        }
    }

    @Test fun onlyWholeFacesForThisWatchAreAccepted() {
        val face = java.io.File("src/main/assets/directions.iwf").readBytes()
        assertNull(FaceFile.problem(face))
        for (bad in listOf(ByteArray(0), ByteArray(500), "iwf\u0000".toByteArray(), face.copyOf(face.size / 2), face.copyOf(9))) assertEquals("This is not a watch face file.", FaceFile.problem(bad))
        val other = String(face, Charsets.ISO_8859_1).replace("\"deviceId\": \"GTX10\"", "\"deviceId\": \"GTX11\"").toByteArray(Charsets.ISO_8859_1)
        assertEquals(face.size, other.size); assertEquals("This face was not made for the realme Watch 5.", FaceFile.problem(other))
    }

    @Test fun onlyFaceFilesMayBeSentAndOnlyAddedOnesDeleted() {
        assertTrue(Outgoing.isAllowed(Wire.framed(0x08, 1, FaceList.select("anything.iwf"))))
        assertTrue(Outgoing.isAllowed(Wire.framed(0x08, 1, FaceList.delete("static_3.iwf"))))
        for (own in listOf("w1.iwf", "", "static_3.bin")) assertFalse(Outgoing.isAllowed(Wire.framed(0x08, 1, FaceList.delete(own))))
        assertFalse(Outgoing.isAllowed(Wire.framed(0x08, 1, FaceList.select("static_3.iwf").also { it[0] = 3 })))
        assertFalse(Outgoing.isAllowed(hex("d101 ff 01000000 02") + "firmware.bin".toByteArray()))
        assertFalse(Outgoing.isAllowed(hex("d107 00")))
    }
}
