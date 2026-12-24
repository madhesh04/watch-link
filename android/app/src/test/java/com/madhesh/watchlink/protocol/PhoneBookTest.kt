package com.madhesh.watchlink.protocol

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class PhoneBookTest {
    private fun call(number: String, time: Long, kind: Call.Kind = Call.Kind.IN, name: String? = null) = Call(name, number, kind, time, 10)

    @Test fun narrowSpacesBecomePlainOnes() = assertTrue(String(Messages.notification(1, 1, "a", "b", "6:30\u202FPM"), Charsets.UTF_8).endsWith("6:30 PM"))

    @Test fun onlyWholeLinesGoToTheWatch() {
        assertEquals("ab\ncd", PhoneBook.fitting(listOf("ab", "cd", "ef"), 7)); assertEquals("abc", PhoneBook.fitting(listOf("abcdef"), 3)); assertEquals("", PhoneBook.fitting(emptyList(), 3))
    }

    @Test fun oneNumberInDifferentSpellingsIsTheSame() {
        assertTrue(PhoneBook.same("+91 98765 43210", "09876543210")); assertTrue(PhoneBook.same("100", "100"))
        assertFalse(PhoneBook.same("100", "1100")); assertFalse(PhoneBook.same("", "")); assertFalse(PhoneBook.same("+919876543210", "+919876543211"))
    }

    @Test fun repeatedCallsAreShownOnce() {
        val rows = PhoneBook.grouped(listOf(call("+919876543210", 9), call("9876543210", 8), call("9876543210", 7, Call.Kind.MISSED), call("100", 6), call("", 5), call("", 4)))
        assertEquals(listOf(2, 1, 1, 1, 1), rows.map { it.count }); assertEquals(9L, rows[0].call.time)
    }

    @Test fun theMostCalledComeFirstAndKeptOnesStay() {
        val people = listOf(Person("Asha", "+91 98765 43210"), Person("Ravi", "98765 11111"), Person("Long", "1234567890123456"), Person("Never", "98765 22222"))
        val calls = List(3) { call("9876511111", it.toLong()) } + call("+919876543210", 9) + call("1234567890123456", 9) + call("555", 9)
        assertEquals(listOf(Contact("Ravi", "9876511111"), Contact("Asha", "+919876543210")), PhoneBook.mostCalled(calls, people, emptyList(), 40))
        val kept = listOf(Contact("Mum", "777"), Contact("Ravi", "+919876511111"))
        assertEquals(kept + Contact("Asha", "+919876543210"), PhoneBook.mostCalled(calls, people, kept, 40))
        assertEquals(kept, PhoneBook.mostCalled(calls, people, kept, 2))
    }

    @Test fun peopleAreFoundByNameOrNumber() {
        val people = listOf(Person("Asha", "+91 98765 43210"), Person("Ravi", "555"))
        assertEquals("Asha", PhoneBook.search(people, " ash ").single().name); assertEquals("Asha", PhoneBook.search(people, "987 65").single().name)
        assertEquals(2, PhoneBook.search(people, "").size); assertEquals(0, PhoneBook.search(people, "zz").size)
    }

    @Test fun playingInOrder() {
        val q = PlayQueue(3, 1)
        assertEquals(1, q.now); assertEquals(2, q.next(true)); assertNull(q.next(true)); assertEquals(2, q.now)
        assertEquals(0, q.next(false)); assertEquals(2, q.previous())
        q.repeat = PlayQueue.Repeat.ALL; assertEquals(0, q.next(true))
        q.repeat = PlayQueue.Repeat.ONE; assertEquals(0, q.next(true)); assertEquals(1, q.next(false))
    }

    @Test fun shufflePlaysEverySongOnceStartingWithTheChosenOne() {
        val q = PlayQueue(20, 7, true, Random(1))
        val heard = mutableListOf(q.now); while (true) heard += q.next(true) ?: break
        assertEquals(7, heard[0]); assertEquals((0..19).toList(), heard.sorted()); assertNotEquals((0..19).toList(), heard)
        val now = q.now; q.shuffle(false); assertEquals(now, q.now); assertEquals((now + 1) % 20, q.next(false))
    }
}
