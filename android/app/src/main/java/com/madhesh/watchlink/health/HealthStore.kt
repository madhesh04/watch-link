package com.madhesh.watchlink.health

import android.content.*
import android.database.sqlite.*
import com.madhesh.watchlink.protocol.Health.Kind
import com.madhesh.watchlink.protocol.Health.Reading
import com.madhesh.watchlink.protocol.*
import java.io.Writer
import java.time.*

data class DayTotal(val date: LocalDate, val steps: Int, val sleepMinutes: Int, val ranges: Map<Kind, IntRange>, val averages: Map<Kind, Int>)

class WorkoutDetail(val route: Route?, val heart: List<Reading>)

/** Health readings and workouts, in the app's private storage only. Call it off the main thread. */
class HealthStore(context: Context) : SQLiteOpenHelper(context, "health.db", null, 3) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE reading (kind INTEGER, time INTEGER, a INTEGER, b INTEGER, c INTEGER, PRIMARY KEY (kind, time)) WITHOUT ROWID")
        addWorkouts(db); addBattery(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) { if (from < 2) addWorkouts(db); if (from < 3) addBattery(db) }

    private fun addBattery(db: SQLiteDatabase) = db.execSQL("CREATE TABLE battery (time INTEGER PRIMARY KEY, level INTEGER)")

    /** Keeps one reading every ten minutes at most, unless the level changed. False when it was not worth saving. */
    fun saveBattery(r: BatteryReading): Boolean {
        val last = battery(0).lastOrNull()
        if (last != null && last.level == r.level && r.time - last.time in 0..600) return false
        writableDatabase.execSQL("DELETE FROM battery WHERE time < ?", arrayOf<Any>(r.time - 400 * 86_400L))
        writableDatabase.execSQL("INSERT OR REPLACE INTO battery VALUES (?, ?)", arrayOf<Any>(r.time, r.level))
        return true
    }

    /** From [since] on, oldest first; 0 gives only the latest. */
    fun battery(since: Long): List<BatteryReading> = readableDatabase.rawQuery(if (since == 0L) "SELECT time, level FROM battery ORDER BY time DESC LIMIT 1" else "SELECT time, level FROM battery WHERE time >= $since ORDER BY time", null)
        .use { buildList { while (it.moveToNext()) add(BatteryReading(it.getLong(0), it.getInt(1))) } }

    private fun addWorkouts(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE workout (start INTEGER PRIMARY KEY, sport INTEGER, seconds INTEGER, active INTEGER, metres INTEGER, " +
            "steps INTEGER, calories INTEGER, heart_average INTEGER, heart_max INTEGER, heart_min INTEGER)")
        db.execSQL("CREATE TABLE route (start INTEGER PRIMARY KEY, points BLOB)")
    }

    /** The watch repeats the whole day at every sync, so newer readings replace the stretch they cover. */
    fun save(readings: List<Reading>, workouts: List<Workout> = emptyList(), routes: List<Route> = emptyList()) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val insert = db.compileStatement("INSERT OR REPLACE INTO reading VALUES (?, ?, ?, ?, ?)")
            for ((kind, rows) in readings.groupBy { it.kind }) {
                val length = if (kind == Kind.SLEEP) "b * 60" else "0"
                val last = rows.maxOf { it.time + if (kind == Kind.SLEEP) it.b * 60 - 1 else 0 }
                db.execSQL("DELETE FROM reading WHERE kind = ? AND time <= ? AND (time >= ? OR time + $length > ?)",
                    arrayOf<Any>(kind.code, last, rows.minOf { it.time }, rows.minOf { it.time }))
                for (r in rows) {
                    longArrayOf(kind.code.toLong(), r.time, r.a.toLong(), r.b.toLong(), r.c.toLong()).forEachIndexed { i, v -> insert.bindLong(i + 1, v) }
                    insert.executeInsert()
                }
            }
            // The watch keeps handing out the same workout, so it replaces itself.
            for (w in workouts) db.execSQL("INSERT OR REPLACE INTO workout VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                arrayOf<Any>(w.start, w.sport, w.seconds, w.active, w.metres, w.steps, w.calories, w.heartAverage, w.heartMax, w.heartMin))
            for (r in routes) db.execSQL("INSERT OR REPLACE INTO route VALUES (?, ?)", arrayOf<Any>(r.start, r.pack()))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    private fun load(span: LongRange, kinds: Collection<Kind> = Kind.entries): List<Reading> {
        val out = mutableListOf<Reading>()
        for (kind in kinds) readableDatabase.rawQuery("SELECT time, a, b, c FROM reading WHERE kind = ? AND time BETWEEN ? AND ? ORDER BY time",
            arrayOf("${kind.code}", "${span.first}", "${span.last}")).use { while (it.moveToNext()) out += Reading(kind, it.getLong(0), it.getInt(1), it.getInt(2), it.getInt(3)) }
        return out
    }

    /** Newest first. */
    /** The start of the recording that is still going on; it is kept already, but not listed yet. */
    @Volatile var unfinished: Long? = null

    fun workouts(): List<Workout> = readableDatabase.rawQuery("SELECT * FROM workout WHERE start != ${unfinished ?: -1} ORDER BY start DESC", null).use { c ->
        buildList { while (c.moveToNext()) add(Workout(c.getLong(0), c.getInt(1), c.getInt(2), c.getInt(3), c.getInt(4), c.getInt(5), c.getInt(6), c.getInt(7), c.getInt(8), c.getInt(9))) }
    }

    fun detail(w: Workout) = WorkoutDetail(
        readableDatabase.rawQuery("SELECT points FROM route WHERE start = ?", arrayOf("${w.start}")).use { if (it.moveToFirst()) Route.unpack(w.start, it.getBlob(0)) else null },
        load(w.start..w.start + w.seconds, listOf(Kind.HEART)))

    fun readings(date: LocalDate, zone: ZoneId) = load(HealthDay.span(date, zone))
    fun day(date: LocalDate, zone: ZoneId) = HealthDay.of(date, zone, readings(date, zone))

    /** The days up to and including [until], oldest first. */
    fun totals(until: LocalDate, days: Int, zone: ZoneId): List<DayTotal> = (days - 1 downTo 0).map { back ->
        val date = until.minusDays(back.toLong())
        val day = HealthDay.of(date, zone, load(HealthDay.span(date, zone), listOf(Kind.STEPS, Kind.SLEEP)))
        val ranges = mutableMapOf<Kind, IntRange>(); val averages = mutableMapOf<Kind, Int>()
        for (kind in HealthDay.VALUES) readableDatabase.rawQuery("SELECT MIN(a), MAX(a), AVG(a) FROM reading WHERE kind = ? AND time >= ? AND time < ?", arrayOf("${kind.code}",
            "${date.atStartOfDay(zone).toEpochSecond()}", "${date.plusDays(1).atStartOfDay(zone).toEpochSecond()}"))
            .use { if (it.moveToFirst() && !it.isNull(0)) { ranges[kind] = it.getInt(0)..it.getInt(1); averages[kind] = Math.round(it.getFloat(2)) } }
        DayTotal(date, day.steps, day.sleepMinutes, ranges, averages)
    }

    fun export(to: Writer, zone: ZoneId): Int {
        var rows = 0
        to.write("time,type,value,sleep_stage,minutes,metres,calories\n")
        readableDatabase.rawQuery("SELECT kind, time, a, b, c FROM reading ORDER BY time, kind", null).use {
            while (it.moveToNext()) {
                val kind = Kind.entries.firstOrNull { k -> k.code == it.getInt(0) } ?: continue
                val time = Instant.ofEpochSecond(it.getLong(1)).atZone(zone).toOffsetDateTime()
                val a = it.getInt(2)
                to.write("$time," + when (kind) {
                    Kind.STEPS -> "steps,$a,,,${it.getInt(3)},${it.getInt(4)}"
                    Kind.SLEEP -> "sleep,,${listOf("", "awake", "light", "deep", "rem")[a]},${it.getInt(3)},,"
                    Kind.HEART -> "heart_rate_bpm,$a,,,,"
                    Kind.OXYGEN -> "blood_oxygen_percent,$a,,,,"
                    Kind.STRESS -> "stress,$a,,,,"
                    Kind.HRV -> "hrv_ms,$a,,,,"
                    Kind.NOISE -> "loudness_db,$a,,,,"
                    Kind.WORKOUT, Kind.ROUTE -> continue // Kept in their own tables.
                } + "\n")
                rows++
            }
        }
        return rows
    }

    fun delete(workout: Workout) { for (table in listOf("workout", "route")) writableDatabase.delete(table, "start = ?", arrayOf("${workout.start}")) }

    fun clear() { for (table in listOf("reading", "workout", "route")) writableDatabase.delete(table, null, null) }
}
