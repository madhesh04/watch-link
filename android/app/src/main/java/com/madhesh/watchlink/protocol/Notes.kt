package com.madhesh.watchlink.protocol

/** A note kept in this app. [time] is when it last changed, in milliseconds. */
data class Note(val id: Long, val title: String, val text: String, val time: Long) {
    /** What the list and the watch call it. */
    val name get() = title.ifBlank { text.trim().lineSequence().first().take(40) }.ifBlank { "Note" }

    /** Pieces that fit one message on the watch, cut between words, with their titles. */
    fun messages(): List<Pair<String, String>> {
        val body = text.trim()
        // Without a title the first line is already shown as one.
        val rest = if (title.isBlank() && body.lineSequence().first() == name) body.substringAfter('\n', "").trim() else body
        val parts = parts(rest.ifEmpty { body }, Messages.MAX_TEXT).ifEmpty { listOf("") }
        return parts.mapIndexed { i, part -> (if (parts.size == 1) name else "$name (${i + 1}/${parts.size})") to part }
    }

    companion object {
        /** More would flood the watch. */
        const val MAX_TEXT = 4000

        /** From another app's share: the first line stands in when there is no title. */
        fun shared(subject: String?, text: String?, now: Long): Note? {
            val body = text.orEmpty().trim().take(MAX_TEXT)
            val title = subject.orEmpty().replace(Regex("\\s+"), " ").trim().take(60)
            return if (body.isEmpty() && title.isEmpty()) null else Note(now, title, body, now)
        }

        fun parts(text: String, maxBytes: Int): List<String> {
            val out = mutableListOf<String>()
            var rest = text
            while (rest.isNotEmpty()) {
                val whole = Messages.fit(rest, maxBytes)
                val cut = if (whole.length == rest.length) whole.length else whole.indexOfLast { it.isWhitespace() }.takeIf { it > whole.length / 2 } ?: whole.length
                out += rest.substring(0, cut).trimEnd()
                rest = rest.substring(cut).trimStart()
            }
            return out
        }
    }
}
