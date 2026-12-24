package com.madhesh.watchlink.protocol

import com.madhesh.watchlink.protocol.Health.Kind
import com.madhesh.watchlink.protocol.Health.Reading
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class DayShareTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val date = LocalDate.of(2026, 12, 23)
    private fun at(h: Int, m: Int, d: LocalDate = date) = d.atTime(h, m).atZone(zone).toEpochSecond()
    private val late = at(12, 0, date.plusDays(2))

    @Test fun stepsAreAddedUpByTheHourAndEndNow() {
        val r = listOf(Reading(Kind.STEPS, at(9, 0), 100, 70), Reading(Kind.STEPS, at(9, 45), 50, 30), Reading(Kind.STEPS, at(10, 0), 7, 5), Reading(Kind.STEPS, at(11, 0), 9, 9))
        val s = DayShare.of(date, zone, r, at(10, 20)).steps
        assertEquals(listOf(at(9, 0) to 150, at(10, 0) to 7), s.map { it.start to it.steps })
        assertEquals(100, s[0].metres); assertEquals(at(10, 0), s[0].end); assertEquals(at(10, 20), s[1].end)
    }

    @Test fun aNightBelongsToTheMorningAndANapIsItsOwn() {
        val before = date.minusDays(1)
        val r = listOf(Reading(Kind.SLEEP, at(23, 0, before), Health.LIGHT, 90), Reading(Kind.SLEEP, at(0, 20), Health.DEEP, 60), Reading(Kind.SLEEP, at(14, 0), Health.LIGHT, 30), Reading(Kind.SLEEP, at(16, 0), Health.AWAKE, 5))
        val s = DayShare.of(date, zone, r, late).sleeps
        assertEquals(2, s.size)
        assertEquals("cut where the next begins", 80, s[0][0].b); assertEquals(60, s[0][1].b); assertEquals(at(14, 0), s[1][0].time)
        assertTrue(DayShare.of(before, zone, r, late).sleeps.isEmpty())
    }

    @Test fun sleepStillGoingOnEndsNow() {
        assertEquals(10, DayShare.of(date, zone, listOf(Reading(Kind.SLEEP, at(5, 0), Health.DEEP, 60)), at(5, 10)).sleeps[0][0].b)
    }

    /** In India an hour starts at half past in world time; an hour that begins late must not take the next one's name. */
    @Test fun everyHourOfHeartRateHasItsOwnName() {
        val s = DayShare.of(date, zone, listOf(Reading(Kind.HEART, at(11, 41), 60), Reading(Kind.HEART, at(12, 0), 61)), late)
        assertEquals(listOf(at(11, 0), at(12, 0)), s.heart.keys.toList())
    }

    @Test fun heartRateIsSplitByHourAndOtherDaysAreLeftOut() {
        val r = listOf(Reading(Kind.HEART, at(8, 1), 60), Reading(Kind.HEART, at(8, 59), 62), Reading(Kind.HEART, at(9, 0), 64), Reading(Kind.HEART, at(23, 0, date.minusDays(1)), 50), Reading(Kind.OXYGEN, at(9, 5), 97))
        val s = DayShare.of(date, zone, r, late)
        assertEquals(listOf(2, 1), s.heart.values.map { it.size }); assertEquals(97, s.oxygen.single().a)
    }
}
