package com.madhesh.watchlink.protocol

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ScreenTest {
    private val face = File("src/main/assets/directions.iwf").readBytes()
    private var seq = 0
    private fun setup(saved: String?) = FaceSetup(saved, face, 241) { c, p -> Wire.framed(c, ++seq, p) }
    private fun list(current: String, vararg names: String, slots: Int = 20, free: Int = 9_000_000): ByteArray {
        val b = ByteArray(63 + names.size * 40)
        le16(slots).copyInto(b, 1); current.toByteArray().copyInto(b, 5); le32(free).copyInto(b, 46); b[62] = names.size.toByte()
        names.forEachIndexed { i, n -> n.toByteArray().copyInto(b, 63 + i * 40 + 10) }
        return Wire.framed(0x31, 1, b)
    }

    @Test fun firstUseUploadsThenConfirms() {
        val s = setup(null)
        assertEquals(0x31, (Wire.parse(s.askList().single()) as Packet.Framed).cmd)
        var out = s.onPacket(list("w1.iwf", "w1.iwf", "w2.iwf"))
        var steps = 0
        while (!s.settling && steps++ < 100) out = s.onPacket(byteArrayOf(0xD1.toByte(), out.last()[1], 0))
        assertTrue(s.settling)
        assertEquals(100, s.percent)
        assertEquals(FaceSetup.State.Working, s.state)
        s.onPacket(list("static_3.iwf", "w1.iwf", "w2.iwf", "static_3.iwf"))
        assertEquals(FaceSetup.State.Ready("static_3.iwf", "w1.iwf"), s.state)
    }

    @Test fun laterUseSkipsTheUpload() {
        val s = setup("static_3.iwf")
        assertTrue(s.onPacket(list("w1.iwf", "w1.iwf", "static_3.iwf")).isEmpty())
        assertEquals(FaceSetup.State.Ready("static_3.iwf", "w1.iwf"), s.state)
        val showing = setup("static_3.iwf")
        showing.onPacket(list("static_3.iwf", "w1.iwf", "static_3.iwf"))
        assertEquals(FaceSetup.State.Ready("static_3.iwf", null), showing.state)
    }

    @Test fun removedFaceIsInstalledAgain() =
        assertEquals(1, setup("static_9.iwf").onPacket(list("w1.iwf", "w1.iwf")).size)

    @Test fun problemsStopItWithoutSendingMore() {
        val full = setup(null); assertTrue(full.onPacket(list("a", "a", "b", slots = 2)).isEmpty())
        assertTrue(full.state is FaceSetup.State.Failed)
        val refused = setup(null); refused.onPacket(list("a", "a")); assertTrue(refused.onPacket(hex("d108 05")).isEmpty())
        assertTrue(refused.state is FaceSetup.State.Failed)
        val unreadable = setup(null); unreadable.onPacket(Wire.framed(0x31, 1, ByteArray(5)))
        assertTrue(unreadable.state is FaceSetup.State.Failed)
    }

    @Test fun faceHasAPictureForEveryArrowAndDigit() {
        val names = (0 until face.u16(6)).map { String(face, 8 + it * 40, 32).substringBefore('\u0000') }
        assertEquals("iwf", String(face, 0, 3))
        for (a in Directions.Arrow.entries) assertTrue(a.name, "turn_${a.code}_24bit" in names)
        for (i in 0..12) assertTrue("dist_${i}_24bit" in names)
    }

    @Test fun demoIsShortAndEveryStepChanges() {
        val steps = ScreenDemo.steps
        assertEquals(Directions.Arrow.RIGHT to 200, steps.first())
        assertEquals(steps.size, steps.distinct().size)
        assertTrue(steps.size * ScreenDemo.STEP_MS in 20_000..40_000)
    }
}
