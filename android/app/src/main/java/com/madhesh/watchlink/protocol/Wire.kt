package com.madhesh.watchlink.protocol

import java.io.ByteArrayOutputStream

/** A packet from the watch, decoded. */
sealed interface Packet {
    class Short(val group: Int, val key: Int, val payload: ByteArray) : Packet
    class Framed(val cmd: Int, val seq: Int, val payload: ByteArray) : Packet
}

/**
 * The VeryFit/IDO wire format used by the realme Watch 5.
 *
 * Short packet:  group, key, payload
 * Framed packet: 33 | DA AD DA AD | 01 | length | command | sequence | payload | CRC
 * Numbers are little-endian; length counts everything after the 33 except the CRC.
 *
 * Protocol facts were learned from the Gadgetbridge project's documentation and source.
 */
object Wire {
    const val MARKER = 0x33.toByte()
    private val MAGIC = byteArrayOf(0xDA.toByte(), 0xAD.toByte(), 0xDA.toByte(), 0xAD.toByte())
    private const val VERSION = 1
    private const val HEADER = 11
    private const val CRC_LEN = 2

    /** CRC-16/CCITT-FALSE. */
    fun crc16(data: ByteArray, from: Int = 0, until: Int = data.size): Int {
        var crc = 0xFFFF
        for (i in from until until) {
            crc = crc xor (data.u8(i) shl 8)
            repeat(8) { crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1 }
            crc = crc and 0xFFFF
        }
        return crc
    }

    fun short(group: Int, key: Int, payload: ByteArray = ByteArray(0)) =
        byteArrayOf(group.toByte(), key.toByte()) + payload

    fun framed(cmd: Int, seq: Int, payload: ByteArray): ByteArray {
        val body = byteArrayOf(MARKER) + MAGIC + VERSION.toByte() +
            le16(HEADER + payload.size) + le16(cmd) + le16(seq) + payload
        return body + le16(crc16(body, 1))
    }

    /** Cuts a framed packet into Bluetooth-sized pieces; every piece starts with the marker. */
    fun split(packet: ByteArray, maxLen: Int): List<ByteArray> {
        if (packet.size <= maxLen) return listOf(packet)
        return (1 until packet.size step maxLen - 1).map { from ->
            byteArrayOf(MARKER) + packet.copyOfRange(from, minOf(from + maxLen - 1, packet.size))
        }
    }

    fun startsFrame(data: ByteArray) =
        data.size > HEADER && data[0] == MARKER && MAGIC.indices.all { data[it + 1] == MAGIC[it] }

    /** Full packet size announced by the first piece of a frame. */
    fun frameSize(first: ByteArray) = first.u16(6) + 1 + CRC_LEN

    /** Null when the data is damaged or too short to mean anything. */
    fun parse(data: ByteArray): Packet? {
        if (data.size < 2) return null
        if (data[0] != MARKER) return Packet.Short(data.u8(0), data.u8(1), data.copyOfRange(2, data.size))
        if (!startsFrame(data) || data.size < 1 + HEADER + CRC_LEN || frameSize(data) != data.size) return null
        val crcAt = data.size - CRC_LEN
        if (crc16(data, 1, crcAt) != data.u16(crcAt)) return null
        return Packet.Framed(data.u16(8), data.u16(10), data.copyOfRange(1 + HEADER, crcAt))
    }
}

/** Joins the pieces of a long frame. Short packets may arrive in between and pass straight through. */
class Reassembler {
    private val buffer = ByteArrayOutputStream()
    private var expected = 0

    fun accept(piece: ByteArray): ByteArray? {
        if (piece.isEmpty() || piece[0] != Wire.MARKER) return piece
        if (Wire.startsFrame(piece)) {
            buffer.reset()
            expected = Wire.frameSize(piece)
            buffer.write(piece, 0, piece.size)
        } else {
            if (expected == 0) return piece
            buffer.write(piece, 1, piece.size - 1)
        }
        if (buffer.size() < expected) return null
        return buffer.toByteArray().also { reset() }
    }

    fun reset() {
        buffer.reset()
        expected = 0
    }
}

internal fun ByteArray.u8(at: Int) = this[at].toInt() and 0xFF
internal fun ByteArray.u16(at: Int) = u8(at) or (u8(at + 1) shl 8)
internal fun le16(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte())
internal fun le32(v: Int) = le16(v) + le16(v shr 16)
