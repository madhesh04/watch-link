package com.madhesh.watchlink.protocol

import kotlin.random.Random

/** Someone in the phone's contacts. The number is written as they have it. */
data class Person(val name: String, val number: String)

/** One line of the phone's call history. An empty number is a hidden one. */
data class Call(val name: String?, val number: String, val kind: Kind, val time: Long, val seconds: Int) {
    enum class Kind { IN, OUT, MISSED, DECLINED }
}

data class CallRow(val call: Call, val count: Int)

object PhoneBook {
    /** The last nine digits, so that a number matches with and without its country code. */
    private fun key(number: String) = number.filter { it in '0'..'9' }.let { if (it.length > 9) it.takeLast(9) else it }
    fun same(a: String, b: String) = key(a).let { it.isNotEmpty() && it == key(b) }

    /** Calls in a row with the same person and outcome become one line. Newest first. */
    fun grouped(calls: List<Call>): List<CallRow> {
        val out = mutableListOf<CallRow>()
        for (c in calls) {
            val last = out.lastOrNull()
            if (last != null && last.call.kind == c.kind && same(last.call.number, c.number)) out[out.size - 1] = last.copy(count = last.count + 1)
            else out += CallRow(c, 1)
        }
        return out
    }

    /** As many whole lines as fit in one message. */
    fun fitting(lines: List<String>, maxBytes: Int): String {
        var out = ""
        for (l in lines) { val next = if (out.isEmpty()) l else "$out\n$l"; if (next.toByteArray().size > maxBytes) break; out = next }
        return out.ifEmpty { Messages.fit(lines.firstOrNull().orEmpty(), maxBytes) }
    }

    /** [kept] first, then the people called or calling most, as far as the watch has [room]. */
    fun mostCalled(calls: List<Call>, people: List<Person>, kept: List<Contact>, room: Int): List<Contact> {
        val byNumber = people.reversed().associateBy { key(it.number) }
        val more = calls.map { key(it.number) }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
            .filter { (k, _) -> kept.none { key(it.number) == k } }
            .mapNotNull { (k, _) -> byNumber[k]?.let { p -> Contact.number(p.number)?.let { Contact(p.name, it) } } }
        return kept + more.take((room - kept.size).coerceAtLeast(0))
    }

    fun search(people: List<Person>, text: String): List<Person> {
        val words = text.trim(); val digits = words.filter { it in '0'..'9' }
        return people.filter { p -> p.name.contains(words, true) || digits.isNotEmpty() && p.number.filter { it in '0'..'9' }.contains(digits) }
    }
}

/** Which song comes next. Works on positions in a list of [size] songs. */
class PlayQueue(private val size: Int, start: Int, shuffled: Boolean = false, private val random: Random = Random) {
    enum class Repeat { OFF, ALL, ONE }

    var repeat = Repeat.OFF
    private var order = listOf(0)
    private var at = 0
    val now get() = order[at]

    init { arrange(start, shuffled) }

    private fun arrange(first: Int, shuffled: Boolean) {
        val all = (0 until size).toList()
        if (shuffled) { order = listOf(first) + (all - first).shuffled(random); at = 0 } else { order = all; at = first }
    }

    fun shuffle(on: Boolean) = arrange(now, on)

    /** Null at the end of the list. [ended] is whether the song ran out, rather than being skipped; a skip goes round. */
    fun next(ended: Boolean): Int? {
        if (ended && repeat == Repeat.ONE) return now
        if (ended && repeat == Repeat.OFF && at == order.size - 1) return null
        at = (at + 1) % order.size
        return now
    }

    fun previous(): Int { at = (at + order.size - 1) % order.size; return now }
}
