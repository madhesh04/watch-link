package com.madhesh.watchlink

import android.content.Context
import com.madhesh.watchlink.protocol.*
import java.util.Locale
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** What the user chose. Everything is off until they turn it on. */
class Options(context: Context, private val changed: () -> Unit) {
    private val prefs = context.getSharedPreferences("options", Context.MODE_PRIVATE)

    var stayConnected by flag(false)
    var directions by flag(false)
    /** Follows Google Maps' own notification. */
    var maps by flag(false)
    var buzz by flag(true)
    /** Google Maps' turn pictures by their [com.madhesh.watchlink.protocol.MapsIcon], with the arrow they stand for; null until that is known. */
    var mapsIcons: Map<String, Directions.Arrow?>
        get() = prefs.getString("mapsIcons", null).orEmpty().split('\n').filter { ' ' in it }.associate { line -> line.substringBefore(' ') to Directions.Arrow.entries.firstOrNull { "${it.code}" == line.substringAfter(' ') } }
        set(v) { prefs.edit().putString("mapsIcons", v.entries.toList().takeLast(60).joinToString("\n") { "${it.key} ${it.value?.code ?: "?"}" }).apply(); changed() }
    /** Tells the watch about every kilometre of a workout recorded on this phone. */
    var kmBuzz by flag(true)
    var notifications by flag(false)
    var calls by flag(false)
    var onlyWhenScreenOff by flag(false)
    var keepTime by flag(false)
    var metric by flag(true)
    var clock24 by flag(true)
    /** These two cannot be read from the watch, so null means "not set from here yet". */
    var raiseToWake by maybe()
    var findPhone by maybe()

    var health by flag(false)
    var shareHealth by flag(false)
    /** The last day copied to Health Connect, and when, in milliseconds. */
    var sharedUntil: Long
        get() = prefs.getLong("sharedUntil", 0)
        set(v) { prefs.edit().putLong("sharedUntil", v).apply() }
    var sharedAt: Long
        get() = prefs.getLong("sharedAt", 0)
        set(v) { prefs.edit().putLong("sharedAt", v).apply() }
    /** The rest cannot be read from the watch either; null means "not set from here yet". */
    var measureHeart by maybe()
    var goal by number()
    var age by number()
    var move by reminder()
    var drink by reminder()
    /** Names the user gave to the watch's sport numbers. */
    val sports: Map<Int, String> get() = prefs.all.filterKeys { it.startsWith("sport ") }.map { it.key.drop(6).toInt() to it.value.toString() }.toMap()
    fun nameSport(sport: Int, name: String) {
        prefs.edit().apply { if (name.isEmpty()) remove("sport $sport") else putString("sport $sport", name) }.apply(); changed()
    }
    var music by flag(false)
    var ringLoud by flag(true)
    var ringVibrate by flag(true)
    var ringLight by flag(false)
    var weather by flag(false)
    /** Rounded to about 10 km. */
    var place by text()
    /** What that place is called. */
    var placeName by text()
    var weatherText by text()
    var weatherTime: Long
        get() = prefs.getLong("weatherTime", 0)
        set(v) { prefs.edit().putLong("weatherTime", v).apply(); changed() }
    var replying by flag(false)
    var replies: List<String>
        get() = prefs.getString("replies", null)?.split('\n') ?: listOf("OK", "Yes", "No", "On my way", "I'll call you later")
        set(v) { prefs.edit().putString("replies", v.joinToString("\n")).apply(); changed() }
    var contacts: List<Contact>
        get() = prefs.getString("contacts", null).orEmpty().split('\n').filter { '\t' in it }.map { Contact(it.substringBefore('\t'), it.substringAfter('\t')) }
        set(v) { prefs.edit().putString("contacts", v.joinToString("\n") { "${it.name}\t${it.number}" }).apply(); changed() }
    var exporting: Long
        get() = prefs.getLong("exporting", 0)
        set(v) { prefs.edit().putLong("exporting", v).apply() }
    var lastSync: Long
        get() = prefs.getLong("lastSync", 0)
        set(v) { prefs.edit().putLong("lastSync", v).apply(); changed() }

    var apps: Set<String>
        get() = prefs.getStringSet("apps", null)?.toSet().orEmpty()
        set(v) { prefs.edit().putStringSet("apps", v).apply(); changed() }
    var language: String
        get() = prefs.getString("language", null) ?: Locale.getDefault().language
        set(v) { prefs.edit().putString("language", v).apply(); changed() }

    val alertRules get() = PhoneAlerts.Rules(notifications, apps, calls, onlyWhenScreenOff)

    private fun flag(default: Boolean) = object : ReadWriteProperty<Options, Boolean> {
        override fun getValue(thisRef: Options, property: KProperty<*>) = prefs.getBoolean(property.name, default)
        override fun setValue(thisRef: Options, property: KProperty<*>, value: Boolean) {
            prefs.edit().putBoolean(property.name, value).apply(); changed()
        }
    }

    private fun text() = object : ReadWriteProperty<Options, String?> {
        override fun getValue(thisRef: Options, property: KProperty<*>) = prefs.getString(property.name, null)
        override fun setValue(thisRef: Options, property: KProperty<*>, value: String?) { prefs.edit().putString(property.name, value).apply(); changed() }
    }

    private fun number() = object : ReadWriteProperty<Options, Int?> {
        override fun getValue(thisRef: Options, property: KProperty<*>) = prefs.getInt(property.name, 0).takeIf { it > 0 }
        override fun setValue(thisRef: Options, property: KProperty<*>, value: Int?) {
            prefs.edit().putInt(property.name, value ?: 0).apply(); changed()
        }
    }

    private fun reminder() = object : ReadWriteProperty<Options, Settings.Reminder?> {
        override fun getValue(thisRef: Options, property: KProperty<*>) =
            prefs.getString(property.name, null)?.split(',')?.map { it.toInt() }?.let { (on, every, from, until) -> Settings.Reminder(on == 1, every, from, until) }
        override fun setValue(thisRef: Options, property: KProperty<*>, value: Settings.Reminder?) {
            prefs.edit().putString(property.name, value?.run { "${if (on) 1 else 0},$every,$from,$until" }).apply(); changed()
        }
    }

    private fun maybe() = object : ReadWriteProperty<Options, Boolean?> {
        override fun getValue(thisRef: Options, property: KProperty<*>) =
            if (prefs.contains(property.name)) prefs.getBoolean(property.name, false) else null
        override fun setValue(thisRef: Options, property: KProperty<*>, value: Boolean?) {
            prefs.edit().apply { if (value == null) remove(property.name) else putBoolean(property.name, value) }.apply(); changed()
        }
    }
}
