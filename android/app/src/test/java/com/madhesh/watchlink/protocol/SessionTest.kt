package com.madhesh.watchlink.protocol

import org.junit.Assert.*
import org.junit.Test

class SessionTest {
    private val challenge = hex("0401 00 0c00 112233445566 a1a2a3a4a5a6")
    private val answer = hex("a1a2a3a4a5a6 b08090e0f0c0")
    private val accepted = hex("0405 00")
    private val rejected = hex("0405 01")

    private fun ready() = Session(answer).also { it.start(); it.onPacket(accepted) }
    private fun assertPackets(expected: List<String>, actual: List<ByteArray>) =
        assertEquals(expected.map { it.replace(" ", "") }, actual.map { p -> p.joinToString("") { "%02x".format(it) } })

    @Test fun firstConnectionAnswersTheChallenge() {
        val s = Session(null)
        assertPackets(listOf("0401 02020103"), s.start())
        assertPackets(listOf("0405 0c00 a1a2a3a4a5a6 b08090e0f0c0"), s.onPacket(challenge))
        assertNull(s.auth)
        assertPackets(listOf("0205", "02eb", "0207", "02b0", "02ea"), s.onPacket(accepted))
        assertEquals(Session.State.READY, s.state)
        assertArrayEquals(answer, s.auth)
    }

    @Test fun laterConnectionReusesTheCredential() {
        val s = Session(answer)
        assertPackets(listOf("0405 0c00 a1a2a3a4a5a6 b08090e0f0c0"), s.start())
        s.onPacket(accepted)
        assertEquals(Session.State.READY, s.state)
    }

    @Test fun rejectionRetriesOnceThenStops() {
        val s = Session(answer)
        s.start()
        assertPackets(listOf("0401 02020103"), s.onPacket(rejected))
        assertNull(s.auth)
        s.onPacket(challenge)
        assertPackets(emptyList(), s.onPacket(rejected))
        assertEquals(Session.State.REFUSED, s.state)
        assertPackets(emptyList(), s.onPacket(challenge))
    }

    @Test fun refusedChallengeStops() {
        val s = Session(null)
        s.start()
        assertPackets(emptyList(), s.onPacket(hex("0401 01")))
        assertEquals(Session.State.REFUSED, s.state)
    }

    @Test fun readsBatteryAndFirmware() {
        val s = ready()
        s.onPacket(hex("0205 00 a00f 00 57"))
        s.onPacket(hex("02eb 010300"))
        assertEquals(87, s.battery)
        assertEquals("1.3.0", s.firmware)
    }

    @Test fun ignoresTruncatedOrImpossibleAnswers() {
        val s = ready()
        for (p in listOf("0205", "0205 00a00f", "0205 00a00f00 ff", "02eb 01", "0401 00", "0401 00 0c00 1122", "0405", "ffff", ""))
            assertPackets(emptyList(), s.onPacket(hex(p)))
        assertNull(s.battery)
        assertNull(s.firmware)
        assertEquals(Session.State.READY, s.state)
    }

    @Test fun echoesLinkEventsWithoutTheAddress() =
        assertPackets(listOf("0740 000102030405060708090a0b"), ready().onPacket(hex("0740 000102030405060708090a0b0c0d0e")))

    @Test fun registersOnceThenSends() {
        val s = ready()
        val first = s.sendMessage("Watch Link", "Hi", "there")
        val second = s.sendMessage("Watch Link", "Hi", "again")
        assertEquals(listOf(0x3C, 0x60), first.map { (Wire.parse(it) as Packet.Framed).cmd })
        assertEquals(listOf(0x60), second.map { (Wire.parse(it) as Packet.Framed).cmd })
        assertEquals(listOf(1, 2, 3), (first + second).map { (Wire.parse(it) as Packet.Framed).seq })
        assertTrue((first + second).all(Outgoing::isAllowed))
    }

    @Test fun eachPhoneAppIsRegisteredOnce() {
        val s = ready()
        val cmds = listOf(5, 5, 6, 5).flatMap { s.sendMessage("a", "b", "c", it) }.map { (Wire.parse(it) as Packet.Framed).cmd }
        assertEquals(listOf(0x3C, 0x60, 0x60, 0x3C, 0x60, 0x60), cmds)
    }

    @Test fun reportsBrightnessFeaturesAndFindPhone() {
        val s = ready()
        val rings = mutableListOf<Boolean>()
        s.onFindPhone = { rings += it }
        s.onPacket(hex("02b0 5001 0001 0000 0000 1406")); s.onPacket(hex("02b0 50"))
        s.onPacket(hex("0207 0004")); s.onPacket(hex("0702 000f")); s.onPacket(hex("0702 010f"))
        assertEquals(80, s.display?.brightness)
        assertEquals(4, s.features!!.u8(1))
        assertEquals(listOf(true, false), rings)
    }

    @Test fun sendsNothingBeforeTheWatchAccepts() {
        val s = Session(null)
        s.start()
        assertPackets(emptyList(), s.sendMessage("a", "b", "c"))
    }

    @Test fun everythingSentInAFullConversationIsAllowed() {
        val s = Session(null)
        val sent = s.start() + s.onPacket(challenge) + s.onPacket(accepted) + s.onPacket(hex("0740 0001")) + s.sendMessage("a", "b", "c")
        assertEquals(10, sent.size)
        assertTrue(sent.all(Outgoing::isAllowed))
    }
}
