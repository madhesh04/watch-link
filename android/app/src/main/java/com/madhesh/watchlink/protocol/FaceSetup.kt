package com.madhesh.watchlink.protocol

/**
 * Makes sure the directions face is on the watch: look at the face list, upload if needed, look
 * again to confirm. [saved] is the file name of an earlier upload of this same face, if any.
 * It never deletes a face. Also adds a face from a file, under the [label] "face".
 */
class FaceSetup(private val saved: String?, private val face: ByteArray, private val chunk: Int, private val label: String = "directions face", private val frame: (Int, ByteArray) -> ByteArray) {
    sealed interface State {
        data object Working : State
        /** [previous] is the face to go back to, or null when ours was already showing. */
        data class Ready(val name: String, val previous: String?) : State
        data class Failed(val reason: String) : State
    }

    var state: State = State.Working; private set
    /** True once the file is sent; the watch needs about a second before the list shows it. */
    var settling = false; private set
    val percent get() = upload?.percent
    private var upload: FaceUpload? = null
    private var uploading: String? = null
    private var before: String? = null

    fun askList() = listOf(frame(LIST, ByteArray(0)))

    fun onPacket(data: ByteArray): List<ByteArray> {
        if (state != State.Working) return emptyList()
        return when (val p = Wire.parse(data)) {
            is Packet.Framed -> if (p.cmd == LIST) onList(FaceList.parse(p.payload)) else emptyList()
            is Packet.Short -> if (p.group == FaceUpload.MARKER) onFile(data) else emptyList()
            null -> emptyList()
        }
    }

    private fun onFile(data: ByteArray): List<ByteArray> {
        val up = upload ?: return emptyList()
        val next = up.onPacket(data)
        if (up.state == FaceUpload.State.FAILED) state = State.Failed("The watch refused the $label.")
        if (up.state == FaceUpload.State.DONE) settling = true
        return next
    }

    private fun onList(list: FaceList?): List<ByteArray> {
        if (upload != null && !settling) return emptyList()
        if (list == null) return fail("The watch sent a face list this app cannot read.")
        val sent = uploading
        if (sent != null) {
            state = if (sent in list.names) State.Ready(sent, before) else State.Failed("The watch did not keep the $label.")
            return emptyList()
        }
        if (saved != null && saved in list.names) {
            state = State.Ready(saved, list.current.takeIf { it != saved && it.isNotEmpty() })
            return emptyList()
        }
        if (!list.hasRoom(face.size)) return fail("No room for another face. Delete one under Watch faces, then try again.")
        before = list.current.ifEmpty { null }
        val name = list.nextName()
        uploading = name
        return FaceUpload(name, FaceUpload.pack(face), face.size, chunk).also { upload = it }.start()
    }

    private fun fail(reason: String): List<ByteArray> { state = State.Failed(reason); return emptyList() }

    private companion object { const val LIST = 0x31 }
}
