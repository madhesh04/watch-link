package com.madhesh.watchlink.phone

import android.content.*
import android.net.Uri
import android.provider.*
import android.provider.ContactsContract.CommonDataKinds.Phone
import com.madhesh.watchlink.protocol.*
import java.text.Collator

data class Song(val id: Long, val title: String, val artist: String, val seconds: Int) {
    val uri: Uri get() = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
}

/** Reads the phone's contacts, call history and songs when a page shows them. Nothing is copied or kept. */
class PhoneData(private val resolver: ContentResolver) {
    fun people(): List<Person> = rows(Phone.CONTENT_URI, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null) {
        val number = it.getString(1)
        if (number.isNullOrBlank()) null else Person(it.getString(0)?.replace(Regex("\\s+"), " ")?.trim()?.ifEmpty { null } ?: number, number)
    }.distinctBy { it.name to it.number.filter { c -> c in '0'..'9' }.takeLast(9) }.sortedWith(compareBy(Collator.getInstance()) { it.name })

    fun calls(): List<Call> = rows(CallLog.Calls.CONTENT_URI.buildUpon().appendQueryParameter(CallLog.Calls.LIMIT_PARAM_KEY, "500").build(),
        arrayOf(CallLog.Calls.CACHED_NAME, CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.DURATION), null, "${CallLog.Calls.DATE} DESC") {
        val kind = when (it.getInt(2)) {
            CallLog.Calls.INCOMING_TYPE, CallLog.Calls.ANSWERED_EXTERNALLY_TYPE -> Call.Kind.IN
            CallLog.Calls.OUTGOING_TYPE -> Call.Kind.OUT
            CallLog.Calls.MISSED_TYPE -> Call.Kind.MISSED
            CallLog.Calls.REJECTED_TYPE, CallLog.Calls.BLOCKED_TYPE -> Call.Kind.DECLINED
            else -> null
        }
        if (kind == null) null else Call(it.getString(0)?.ifBlank { null }, it.getString(1).orEmpty().takeIf { n -> n.any { c -> c in '0'..'9' } && !n.startsWith("-") }.orEmpty(), kind, it.getLong(3), it.getInt(4))
    }

    fun songs(): List<Song> = rows(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DURATION),
        "${MediaStore.Audio.Media.IS_MUSIC} != 0", null) {
        Song(it.getLong(0), it.getString(1) ?: "Unknown song", it.getString(2)?.takeIf { a -> a != MediaStore.UNKNOWN_STRING }.orEmpty(), (it.getLong(3) / 1000).toInt())
    }.sortedWith(compareBy(Collator.getInstance()) { it.title })

    private fun <T : Any> rows(uri: Uri, columns: Array<String>, where: String?, order: String?, row: (android.database.Cursor) -> T?): List<T> = try {
        resolver.query(uri, columns, where, null, order)?.use { c -> buildList { while (c.moveToNext()) row(c)?.let(::add) } }.orEmpty()
    } catch (_: SecurityException) { emptyList() }
}
