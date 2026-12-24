package com.madhesh.watchlink.phone

import android.content.Context
import com.madhesh.watchlink.protocol.Note
import org.json.*

/** Notes, in the app's private storage only. Newest first. */
class NoteBook(context: Context, private val changed: () -> Unit) {
    private val prefs = context.getSharedPreferences("notes", Context.MODE_PRIVATE)
    var all: List<Note> = read(); private set

    fun save(note: Note) = keep((all.filter { it.id != note.id } + note).sortedByDescending { it.time })
    fun delete(id: Long) = keep(all.filter { it.id != id })

    private fun keep(to: List<Note>) {
        all = to
        val list = JSONArray()
        for (n in to) list.put(JSONObject().put("id", n.id).put("title", n.title).put("text", n.text).put("time", n.time))
        prefs.edit().putString("notes", list.toString()).apply()
        changed()
    }

    private fun read(): List<Note> = try {
        val list = JSONArray(prefs.getString("notes", null) ?: "[]")
        List(list.length()) { list.getJSONObject(it).run { Note(getLong("id"), getString("title"), getString("text"), getLong("time")) } }
    } catch (_: JSONException) { emptyList() }
}
