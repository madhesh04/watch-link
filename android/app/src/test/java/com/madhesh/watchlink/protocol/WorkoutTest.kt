package com.madhesh.watchlink.protocol

import com.madhesh.watchlink.protocol.Health.Kind
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class WorkoutTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val start = LocalDateTime.of(2026, 12, 23, 17, 4, 5)
    private val startSeconds = start.atZone(zone).toEpochSecond()

    private fun summary(sport: Int = 0x10, ended: Long = start.plusMinutes(40).toEpochSecond(ZoneOffset.UTC)) = ByteArray(118).also { b ->
        fun put(at: Int, v: ByteArray) = v.copyInto(b, at)
        b[0] = sport.toByte()
        put(1, hex("ea07 0c 17 11 04 05"))
        put(17, le32(4200)); put(21, le32(2295)); put(25, le32(180)); put(29, le32(3420))
        b[33] = 105; b[34] = 131.toByte(); b[35] = 82
        put(40, le32(536)); put(44, le16(671))
        put(102, le32(ended.toInt()))
    }

    @Test fun summaryIsRead() {
        val w = Workout.parse(summary(), zone)!!
        assertEquals(Workout(startSeconds, 0x10, 2400, 2295, 3420, 4200, 180, 105, 131, 82), w)
        assertEquals(671, w.secondsPerKm)
        assertNull(w.copy(metres = 0).secondsPerKm)
    }

    @Test fun oddEndTimesFallBackToTheActiveTime() {
        for (end in listOf(0L, start.minusHours(1).toEpochSecond(ZoneOffset.UTC), start.plusDays(3).toEpochSecond(ZoneOffset.UTC)))
            assertEquals(2295, Workout.parse(summary(ended = end), zone)!!.seconds)
    }

    @Test fun shortOrImpossibleSummariesAreRefused() {
        assertNull(Workout.parse(summary().copyOf(117), zone))
        assertNull(Workout.parse(summary().also { it[3] = 13 }, zone))
        assertNull(Workout.parse(ByteArray(118), zone))
    }

    private fun routeHead() = byteArrayOf(0) + hex("ea07 0c 17 11 04 05") + ByteArray(13)
    // 77 deg 35.5000' E, 12 deg 58.2500' N
    private val block = byteArrayOf(1) + le16(7735 or 0x8000) + le16(5000) + le16(1258 or 0x8000) + le16(2500)
    private fun fix(flags: Int, lon: Int, lat: Int) = byteArrayOf(flags.toByte()) + le16(lon) + le16(lat)

    @Test fun routePointsAreOffsetsFromTheirBlock() {
        val r = Route.parse(routeHead(), block + fix(0xC0, 0, 0) + fix(0xC0, 600, 0) + fix(0x00, 600, 1200) + block + fix(0x80, 0, 600), zone)!!
        assertEquals(startSeconds, r.start)
        val lon = 77 + 35.5 / 60; val lat = 12 + 58.25 / 60
        val expected = listOf(lat to lon, lat to lon + .001, lat - .002 to lon - .001, lat + .001 to lon)
        assertEquals(4, r.points.size)
        for ((e, p) in expected.zip(r.points)) { assertEquals(e.first, p.lat, 1e-7); assertEquals(e.second, p.lon, 1e-7) }
    }

    @Test fun southAndWestAreNegative() {
        val b = byteArrayOf(1) + le16(4310) + le16(0) + le16(2254) + le16(0)
        val p = Route.parse(routeHead(), b + fix(0, 0, 0), zone)!!.points.single()
        assertEquals(-(22 + .9), p.lat, 1e-7); assertEquals(-(43 + 10 / 60.0), p.lon, 1e-7)
    }

    @Test fun pointsWithoutAFixAreLeftOut() {
        val none = byteArrayOf(1) + ByteArray(8)
        assertEquals(1, Route.parse(routeHead(), fix(0, 1, 1) + none + fix(0, 1, 1) + block + fix(0, 1, 1) + block.copyOf(4), zone)!!.points.size)
        assertNull(Route.parse(ByteArray(5), block, zone))
    }

    @Test fun routesSurviveStorage() {
        val r = Route.parse(routeHead(), block + fix(0xC0, 600, 7), zone)!!
        val back = Route.unpack(r.start, r.pack())
        assertEquals(r.points.single().lat, back.points.single().lat, 1e-7); assertEquals(r.points.single().lon, back.points.single().lon, 1e-7)
        assertEquals(0, Route.unpack(1, ByteArray(0)).points.size)
    }

    @Test fun gpxIsWellFormed() {
        val w = Workout.parse(summary(), zone)!!
        val gpx = Route(w.start, listOf(Route.Point(12.5, 77.25), Route.Point(-0.00001, 77.5), Route.Point(13.0, 78.0))).gpx("Walk <&> \"run\"", w)
        val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(gpx.byteInputStream())
        val points = doc.getElementsByTagName("trkpt")
        assertEquals(3, points.length)
        assertEquals("12.5000000", points.item(0).attributes.getNamedItem("lat").nodeValue)
        assertEquals("-0.0000100", points.item(1).attributes.getNamedItem("lat").nodeValue)
        assertEquals("Walk <&> \"run\"", doc.getElementsByTagName("name").item(0).textContent)
        val times = doc.getElementsByTagName("time")
        assertEquals("2026-12-23T11:34:05Z", times.item(0).textContent); assertEquals("2026-12-23T12:14:05Z", times.item(2).textContent)
    }

    private fun round(answers: Map<Kind, Pair<ByteArray, ByteArray>>): HealthSync {
        fun answer(k: Kind, head: ByteArray, data: ByteArray) = Packet.Framed(4, 1, byteArrayOf(0, k.code.toByte(), 0, 0, 0, 0, 0) + le16(head.size) + le32(data.size) + byteArrayOf(0) + head + data)
        val round = HealthSync({ c, p -> Wire.framed(c, 1, p) }, zone)
        var next: ByteArray? = round.start()
        while (next != null) {
            val p = Wire.parse(next) as Packet.Framed
            val kind = Kind.entries.firstOrNull { it.code == p.payload.u8(1) } // None in the announcement.
            val (head, data) = answers[kind] ?: (ByteArray(0) to ByteArray(0))
            next = round.onPacket(if (p.cmd == 5 || p.payload[0] == 1.toByte()) p else answer(kind!!, head, data))
        }
        assertTrue(round.done)
        return round
    }

    @Test fun aRoundBringsWorkoutsAndRoutes() {
        val r = round(mapOf(Kind.WORKOUT to (summary() to ByteArray(4)), Kind.ROUTE to (routeHead() to block + fix(0, 1, 1))))
        assertEquals(0, r.unreadable)
        assertEquals(startSeconds, r.workouts.single().start); assertEquals(1, r.routes.single().points.size)
        assertTrue(r.readings.isEmpty())
    }

    @Test fun aWatchWithoutWorkoutsIsNotAProblem() {
        for (size in listOf(0, 4, 21, 118)) {
            val r = round(mapOf(Kind.WORKOUT to (ByteArray(size) to ByteArray(0)), Kind.ROUTE to (ByteArray(size) to ByteArray(0))))
            assertEquals("header of $size", 0, r.unreadable); assertTrue(r.workouts.isEmpty() && r.routes.isEmpty())
        }
    }

    @Test fun damagedWorkoutsAreNamedWithoutTheirContent() {
        val r = round(mapOf(Kind.WORKOUT to (ByteArray(118) to ByteArray(7))))
        assertEquals(1, r.unreadable); assertEquals(listOf("WORKOUT, header 118, data 7"), r.problems)
    }

    @Test fun detectionIsReadThenChangedOneSwitchAtATime() {
        val s = Session(ByteArray(12)).also { it.start(); it.onPacket(hex("0405 00")) }
        assertNull(s.detection)
        s.onPacket(hex("02ea 00 aa 55 55 55 55 55 55 aa 55 00"))
        assertEquals(true, s.detection!!.isOn(Detection.WALKING)); assertEquals(false, s.detection!!.isOn(Detection.RUNNING))
        val sent = s.detection!!.with(Detection.RUNNING, true).packet()
        // The eighth switch is not known, so it goes back as the watch had it.
        assertArrayEquals(hex("0349 aa aa 55 55 55 55 55 aa 55 00"), sent)
        assertTrue(Outgoing.isAllowed(sent)); assertFalse(Outgoing.isAllowed(hex("0349 aa")))
        s.onPacket(hex("02ea 00 aa")); assertNotNull(s.detection)
    }
}
