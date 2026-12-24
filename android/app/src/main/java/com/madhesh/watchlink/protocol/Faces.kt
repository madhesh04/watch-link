package com.madhesh.watchlink.protocol

import java.io.ByteArrayOutputStream
import java.security.MessageDigest

/** The watch's answer to "which faces do you have". */
class FaceList(val current: String, val names: List<String>, private val slots: Int, private val free: Long) {
    fun hasRoom(size: Int) = names.size < slots && size <= free

    /** Uploaded faces continue the watch's own numbering. */
    fun nextName() = generateSequence(names.size + 1) { it + 1 }.map { "static_$it.iwf" }.first { it !in names }

    companion object {
        private const val HEADER = 63
        private const val RECORD = 40
        private const val NAME = 30
        private val OURS = Regex("static_\\d{1,4}\\.iwf")

        /** Null when the answer is too short for what it announces. */
        fun parse(p: ByteArray): FaceList? {
            if (p.size < HEADER) return null
            val count = p.u8(62)
            if (p.size < HEADER + count * RECORD) return null
            val names = (0 until count).map { text(p, HEADER + it * RECORD + 10) }.filter { it.isNotEmpty() }
            return FaceList(text(p, 5), names, p.u16(1), p.u16(46).toLong() or (p.u16(48).toLong() shl 16))
        }

        fun select(name: String): ByteArray {
            val b = ByteArray(1 + NAME)
            b[0] = 1
            name.toByteArray().let { it.copyInto(b, 1, 0, minOf(NAME, it.size)) }
            return b
        }

        fun isUploadName(name: String) = OURS.matches(name)

        fun delete(name: String) = select(name).also { it[0] = 2 }

        /** Any face may be shown. Only added ones may be deleted, never those the watch came with. */
        fun isAllowed(p: ByteArray) = p.size == 1 + NAME && (p[0] == 1.toByte() || p[0] == 2.toByte() && isUploadName(text(p, 1)))

        private fun text(p: ByteArray, at: Int) = String(p, at, minOf(NAME, p.size - at)).substringBefore('\u0000')
    }
}

/** A face file the user picked. */
object FaceFile {
    const val MAX = 4 * 1024 * 1024
    private val DEVICE = Regex("\"deviceId\"\\s*:\\s*\"([^\"]*)\"")

    /** Why this file must not go to the watch, or null when it is a face made for it. */
    fun problem(file: ByteArray): String? {
        val layout = layout(file) ?: return "This is not a watch face file."
        val device = DEVICE.find(layout)?.groupValues?.get(1)
        return if (device == "GTX10") null else "This face was not made for the realme Watch 5."
    }

    /** The archive starts with a list of its members: 32 bytes of name, then where it is and how long. All must fit. */
    private fun layout(b: ByteArray): String? {
        if (b.size < 8 || b.size > MAX || String(b, 0, 4) != "iwf\u0000") return null
        val count = b.u16(6)
        if (count == 0 || 8 + count * 40 > b.size) return null
        var found: String? = null
        for (i in 0 until count) {
            val at = 8 + i * 40
            val from = b.i32(at + 32).toLong(); val size = b.i32(at + 36).toLong()
            if (from < 0 || size < 0 || from + size > b.size) return null
            if (String(b, at, 32).substringBefore('\u0000') == "iwf.json") found = String(b, from.toInt(), size.toInt())
        }
        return found
    }
}

/** Sends one face file. The watch answers each step, and a refusal ends it. */
class FaceUpload(name: String, private val data: ByteArray, private val unpackedSize: Int, private val chunk: Int) {
    enum class State { RUNNING, DONE, FAILED }

    var state = State.RUNNING; private set
    val percent get() = if (data.isEmpty()) 0 else sent * 100 / data.size
    private val file = "$name.lz"
    private var sent = 0

    fun start() = listOf(open(DECLARE, unpackedSize))

    fun onPacket(p: ByteArray): List<ByteArray> {
        if (state != State.RUNNING || p.isEmpty() || p.u8(0) != MARKER) return emptyList()
        if (p.size < 3 || p[2] != 0.toByte()) { state = State.FAILED; return emptyList() }
        return when (p.u8(1)) {
            DECLARE -> listOf(open(BEGIN, data.size))
            BEGIN -> listOf(byteArrayOf(MARKER.toByte(), ACK_EVERY.toByte(), BATCH.toByte()))
            ACK_EVERY -> batch()
            DATA -> if (sent < data.size) batch() else emptyList()
            END -> { state = State.DONE; emptyList() }
            else -> emptyList()
        }
    }

    private fun batch(): List<ByteArray> {
        val out = mutableListOf<ByteArray>()
        while (out.size < BATCH && sent < data.size) {
            val n = minOf(chunk, data.size - sent)
            out += byteArrayOf(MARKER.toByte(), DATA.toByte(), 0) + data.copyOfRange(sent, sent + n)
            sent += n
        }
        if (sent >= data.size) out += close()
        return out
    }

    private fun open(step: Int, size: Int) =
        byteArrayOf(MARKER.toByte(), step.toByte(), 0xFF.toByte()) + le32(size) + 2 + file.toByteArray()

    private fun close(): ByteArray {
        val digest = MessageDigest.getInstance("MD5").digest(data).joinToString("") { "%02x".format(it) }
        return byteArrayOf(MARKER.toByte(), END.toByte()) + le32(data.sumOf { it.toInt() and 0xFF }) +
            digest.toByteArray().copyOf(128)
    }

    companion object {
        const val MARKER = 0xD1
        private const val BEGIN = 1
        private const val DATA = 2
        private const val END = 3
        private const val ACK_EVERY = 5
        private const val DECLARE = 8
        private const val BATCH = 30
        private const val BLOCK = 4096

        /** Only the known steps, and a file may only be opened under an uploaded face's name. */
        fun isAllowed(step: Int, payload: ByteArray) = when (step) {
            BEGIN, DECLARE -> payload.size > 6 &&
                String(payload, 6, payload.size - 6).let { it.endsWith(".iwf.lz") && FaceList.isUploadName(it.removeSuffix(".lz")) }
            DATA, END, ACK_EVERY -> payload.isNotEmpty()
            else -> false
        }

        /**
         * The transfer format: blocks of up to 4096 bytes, each a FastLZ stream behind its length.
         * Written without matches, since the pictures inside are already compressed.
         */
        fun pack(data: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            for (from in data.indices step BLOCK) {
                val end = minOf(from + BLOCK, data.size)
                val block = ByteArrayOutputStream()
                for (at in from until end step 32) {
                    val n = minOf(32, end - at)
                    block.write((n - 1) or (if (at == from) 0x20 else 0))
                    block.write(data, at, n)
                }
                val size = block.size()
                out.write(byteArrayOf((size shr 24).toByte(), (size shr 16).toByte(), (size shr 8).toByte(), size.toByte()))
                block.writeTo(out)
            }
            return out.toByteArray()
        }
    }
}
