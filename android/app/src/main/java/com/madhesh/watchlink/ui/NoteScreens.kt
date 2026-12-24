package com.madhesh.watchlink.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import com.madhesh.watchlink.protocol.Note

/** [first] is a note that came from another app and is not saved yet. */
@Composable
fun NotesPage(ui: Ui, act: Actions, first: Note?, back: () -> Unit) {
    var open by rememberSaveable { mutableStateOf<Long?>(null) }
    var shared by remember { mutableStateOf(first) }
    val now = shared ?: open?.let { id -> ui.notes.firstOrNull { it.id == id } ?: Note(id, "", "", id) }
    if (now != null) return key(now.id) { NoteEditor(now, ui.notes.any { it.id == now.id }, ui, act) { open = null; shared = null } }
    Page("Notes", back) {
        Main("New note", Modifier.fillMaxWidth()) { open = System.currentTimeMillis() }
        if (ui.notes.isEmpty()) Hint("No notes yet.")
        else Group {
            for ((i, n) in ui.notes.withIndex()) {
                if (i > 0) Line()
                LinkRow(n.name, DateUtils.getRelativeTimeSpanString(n.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString(), n.text.lineSequence().first().take(60).takeIf { it.isNotBlank() && it != n.name }) { open = n.id }
            }
        }
        Group("From your notes app") {
            Text("Open a note there, tap Share, choose to share it as text, then pick Watch Link. You can also select text in any app and choose Note for the watch.", Modifier.padding(16.dp), lineHeight = 21.sp)
        }
        Hint("Android does not let other apps open your notes app's notes, so they cannot be copied by themselves. Notes are kept only on this phone.")
    }
}

@Composable
private fun NoteEditor(note: Note, saved: Boolean, ui: Ui, act: Actions, back: () -> Unit) {
    var title by rememberSaveable { mutableStateOf(note.title) }
    var text by rememberSaveable { mutableStateOf(note.text) }
    var ask by rememberSaveable { mutableStateOf(false) }
    var sent by remember { mutableStateOf(0) }
    val changed = !saved || title != note.title || text != note.text
    val empty = title.isBlank() && text.isBlank()
    fun keep() = note.copy(title = title.trim(), text = text, time = if (changed) System.currentTimeMillis() else note.time).also { if (changed) act.saveNote(it) }
    // Leaving keeps what was typed.
    val leave = { if (changed && !empty) keep(); back() }
    androidx.activity.compose.BackHandler(onBack = leave)
    Page(if (saved) "Note" else "New note", leave) {
        OutlinedTextField(title, { title = it.take(60); sent = 0 }, Modifier.fillMaxWidth(), label = { Text("Title") }, singleLine = true)
        OutlinedTextField(text, { text = it.take(Note.MAX_TEXT); sent = 0 }, Modifier.fillMaxWidth().heightIn(min = 180.dp), label = { Text("Note") })
        Main("Send to the watch", Modifier.fillMaxWidth(), ui.ready && !empty) { val n = keep(); if (act.sendNote(n)) sent = n.messages().size }
        if (sent > 0) Text(if (sent == 1) "Sent to the watch." else "Sent to the watch in $sent parts.", Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        NotConnected(ui, "send this note")
        if (saved) Quiet("Delete this note", Modifier.fillMaxWidth()) { ask = true }
        Hint("On the watch it appears with your messages. A long note is sent in parts.")
    }
    if (ask) AlertDialog({ ask = false }, { TextButton({ ask = false; act.deleteNote(note.id); back() }) { Text("Delete") } }, dismissButton = { TextButton({ ask = false }) { Text("Keep") } },
        title = { Text("Delete this note?") }, text = { Text("Only from Watch Link. A copy already on the watch stays there until you clear it.") })
}
