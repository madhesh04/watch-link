package com.madhesh.watchlink.protocol

object Messages {
    // Our own cautious limits, in bytes. What the watch really accepts is not documented.
    const val MAX_SOURCE = 32
    const val MAX_TITLE = 64
    const val MAX_TEXT = 240

    /** Tells the watch about an app, so it will show that app's messages. */
    fun registerApp(appId: Int) =
        byteArrayOf(0, 0, 0, 1, 0, 1) + le16(appId) + byteArrayOf(1, 1)

    fun notification(id: Int, appId: Int, source: String, title: String, text: String): ByteArray {
        val s = fit(source, MAX_SOURCE).toByteArray()
        val t = fit(title, MAX_TITLE).toByteArray()
        // Android writes times with a narrow space the watch's font may not have.
        val b = fit(text.replace('\u202F', ' '), MAX_TEXT).toByteArray()
        return byteArrayOf(1, 1, 0, 1) + le16(appId) + le32(id) + le32(t.size) + le16(b.size) +
            byteArrayOf(1, s.size.toByte(), 1) + s + t + b
    }

    /** Shortens text to a byte limit without cutting a character in half. */
    fun fit(text: String, maxBytes: Int): String {
        var used = 0
        var end = 0
        while (end < text.length) {
            val cp = text.codePointAt(end)
            used += when { cp < 0x80 -> 1; cp < 0x800 -> 2; cp < 0x10000 -> 3; else -> 4 }
            if (used > maxBytes) break
            end += Character.charCount(cp)
        }
        return text.substring(0, end)
    }
}
