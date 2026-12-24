package com.madhesh.watchlink.protocol

/** Decides which phone notifications go to the watch. Remembers only what it needs to avoid repeats. */
class PhoneAlerts {
    data class Rules(val on: Boolean, val apps: Set<String>, val calls: Boolean, val onlyWhenScreenOff: Boolean)
    data class Item(val app: String, val key: String, val title: String, val text: String,
                    val ongoing: Boolean, val summary: Boolean, val incomingCall: Boolean)

    private class Seen(var content: Int, val times: ArrayDeque<Long> = ArrayDeque())
    private val seen = object : LinkedHashMap<String, Seen>() {
        override fun removeEldestEntry(eldest: Map.Entry<String, Seen>) = size > 200
    }

    fun shouldSend(item: Item, rules: Rules, screenOn: Boolean, now: Long): Boolean {
        if (item.incomingCall) return rules.calls && seen.put(item.key, Seen(0)) == null
        if (!rules.on || item.app !in rules.apps || item.ongoing || item.summary) return false
        if (item.title.isBlank() && item.text.isBlank()) return false
        if (rules.onlyWhenScreenOff && screenOn) return false
        val content = item.title.hashCode() * 31 + item.text.hashCode()
        val last = seen[item.key]
        if (last == null) { seen[item.key] = Seen(content).also { it.times += now }; return true }
        if (last.content == content) return false
        while (last.times.isNotEmpty() && now - last.times.first() >= MINUTE) last.times.removeFirst()
        if (last.times.size >= PER_MINUTE) return false
        last.content = content
        last.times += now
        return true
    }

    fun removed(key: String) { seen.remove(key) }

    companion object {
        private const val MINUTE = 60_000L
        private const val PER_MINUTE = 6

        /** The watch keeps a switch per app under a number of our choosing. */
        fun appId(name: String) = Math.floorMod(name.hashCode(), 0x7ffe) + 1
    }
}
