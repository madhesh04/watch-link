package com.madhesh.watchlink.protocol

import org.junit.Assert.*
import org.junit.Test

fun hex(s: String) = s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

class WireTest {
    @Test fun crcMatchesPublishedCheckValue() =
        assertEquals(0x29B1, Wire.crc16("123456789".toByteArray()))

    @Test fun registrationFrameMatchesIndependentlyComputedBytes() =
        assertArrayEquals(hex("33daaddaad0115003c000100000000010001571d0101cfff"), Wire.framed(0x003C, 1, Messages.registerApp(0x1D57)))

    @Test fun longFrameSplitsAndReassembles() {
        val frame = Wire.framed(0x0060, 7, ByteArray(500) { it.toByte() })
        for (max in listOf(20, 23, 244)) {
            val parts = Wire.split(frame, max)
            assertTrue(parts.size > 1)
            assertTrue(parts.all { it.size <= max && it[0] == 0x33.toByte() })
            val r = Reassembler()
            val done = parts.mapNotNull { r.accept(it) }
            assertEquals(1, done.size)
            assertArrayEquals(frame, done[0])
        }
    }

    @Test fun shortPacketArrivingMidFrameIsNotSwallowed() {
        val frame = Wire.framed(0x0060, 7, ByteArray(60))
        val parts = Wire.split(frame, 40)
        val r = Reassembler()
        assertNull(r.accept(parts[0]))
        assertArrayEquals(hex("0205"), r.accept(hex("0205")))
        assertArrayEquals(frame, r.accept(parts[1]))
    }

    @Test fun resetDropsHalfAFrame() {
        val parts = Wire.split(Wire.framed(0x0060, 7, ByteArray(60)), 40)
        val r = Reassembler()
        r.accept(parts[0])
        r.reset()
        assertNull(Wire.parse(r.accept(parts[1]) ?: ByteArray(0)))
    }

    @Test fun damagedPacketsAreRejectedWithoutCrashing() {
        val good = Wire.framed(0x003C, 1, byteArrayOf(1, 2, 3))
        assertNotNull(Wire.parse(good))
        for (i in good.indices) {
            val bad = good.copyOf().also { it[i] = (it[i].toInt() xor 1).toByte() }
            assertFalse("byte $i", Wire.parse(bad) is Packet.Framed)
        }
        for (n in good.indices) assertFalse(Wire.parse(good.copyOf(n)) is Packet.Framed)
        assertNull(Wire.parse(ByteArray(0)))
        assertNull(Wire.parse(ByteArray(1)))
    }

    @Test fun notificationCountsBytesNotCharacters() {
        val b = Messages.notification(0x01020304, 0x1D57, "Nav", "↱", "தமிழ்")
        assertArrayEquals(hex("01010001 571d 04030201 03000000 0f00 01 03 01"), b.copyOf(19))
        assertEquals("Nav↱தமிழ்", String(b, 19, b.size - 19))
    }

    @Test fun truncationNeverCutsACharacter() {
        assertEquals("😀😀", Messages.fit("😀😀😀", 11))
        assertEquals("ab", Messages.fit("abc", 2))
        assertEquals("", Messages.fit("😀", 3))
        val b = Messages.notification(1, 1, "s", "t", "😀".repeat(500))
        assertTrue(b.size <= 19 + 2 + Messages.MAX_TEXT)
    }

    @Test fun onlyKnownCommandsMayLeaveTheApp() {
        for (ok in listOf("0401 02020103", "0405 0c00", "0205", "02eb", "0740 00"))
            assertTrue(ok, Outgoing.isAllowed(hex(ok)))
        for (no in listOf("f001", "0101", "0301", "0402", "0600", "d102", "02", "", "33", "0201"))
            assertFalse(no, Outgoing.isAllowed(hex(no)))
        assertTrue(Outgoing.isAllowed(Wire.framed(0x0060, 1, ByteArray(3))))
        assertTrue(Outgoing.isAllowed(Wire.framed(0x003C, 1, ByteArray(3))))
        for (cmd in listOf(0x0008, 0x000E, 0x0039, 0x0160)) assertFalse(Outgoing.isAllowed(Wire.framed(cmd, 1, ByteArray(3))))
    }
}
