package com.madhesh.watchlink.health

import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.health.connect.*
import android.health.connect.datatypes.*
import android.health.connect.datatypes.units.*
import android.os.*
import androidx.annotation.RequiresApi
import com.madhesh.watchlink.Options
import com.madhesh.watchlink.protocol.*
import com.madhesh.watchlink.protocol.Health.Kind
import java.time.*
import java.util.concurrent.*

/** What can be shared, with the permission Android asks for each. */
enum class Shared(val label: String, val permission: String) {
    STEPS("Steps", "android.permission.health.WRITE_STEPS"),
    DISTANCE("Distance", "android.permission.health.WRITE_DISTANCE"),
    SLEEP("Sleep", "android.permission.health.WRITE_SLEEP"),
    HEART("Heart rate", "android.permission.health.WRITE_HEART_RATE"),
    OXYGEN("Blood oxygen", "android.permission.health.WRITE_OXYGEN_SATURATION"),
    WORKOUTS("Workouts", "android.permission.health.WRITE_EXERCISE")
}

/**
 * Copies saved readings to Health Connect, Android's own store for health data. It only writes.
 * Every record has a fixed name, so sending a day again replaces it instead of doubling it.
 */
class HealthConnect(private val context: Context, private val options: Options, private val store: () -> HealthStore, private val disk: Executor, private val changed: () -> Unit) {
    val available = Build.VERSION.SDK_INT >= 34
    var problem: String? = null; private set
    var busy = false; private set
    val given get() = Shared.entries.filter { context.checkSelfPermission(it.permission) == PERMISSION_GRANTED }.toSet()

    private val main = Handler(Looper.getMainLooper())
    private val worker by lazy { Executors.newSingleThreadExecutor() }
    private val soon = Runnable { if (Build.VERSION.SDK_INT >= 34) share() }

    /** Once things have been quiet for a moment, so a sync is copied once. */
    fun later() { if (available && options.shareHealth) { main.removeCallbacks(soon); main.postDelayed(soon, 3_000) } }

    fun startOver() { options.sharedUntil = 0; later() }

    @RequiresApi(34)
    private fun share() {
        val allowed = given
        if (allowed.isEmpty()) { problem = "Health Connect does not let Watch Link write anything. Allow it there, or turn this off."; return changed() }
        if (busy) return later()
        busy = true; changed()
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        // The last days again, since the watch adds to them until the next sync.
        val from = maxOf(today.minusDays(DAYS - 1), minOf(LocalDate.ofEpochDay(options.sharedUntil), today).minusDays(1))
        disk.execute {
            val read = runCatching { records(from, today, zone, allowed) }
            worker.execute {
                val failed = read.mapCatching { all -> all.chunked(BATCH).forEach(::insert) }.exceptionOrNull()
                if (failed != null) android.util.Log.w("WatchLink", "Health Connect: ${failed.javaClass.simpleName} ${(failed as? HealthConnectException)?.errorCode ?: ""}")
                main.post {
                    busy = false
                    problem = if (failed == null) null else "Health Connect did not take the readings. Watch Link tries again after the next sync."
                    if (failed == null) { options.sharedUntil = today.toEpochDay(); options.sharedAt = System.currentTimeMillis() }
                    changed()
                }
            }
        }
    }

    @RequiresApi(34)
    private fun insert(records: List<Record>) {
        val result = CompletableFuture<Unit>()
        context.getSystemService(HealthConnectManager::class.java).insertRecords(records, Runnable::run, object : OutcomeReceiver<InsertRecordsResponse, HealthConnectException> {
            override fun onResult(r: InsertRecordsResponse) { result.complete(Unit) }
            override fun onError(e: HealthConnectException) { result.completeExceptionally(e) }
        })
        try { result.get(60, TimeUnit.SECONDS) } catch (e: ExecutionException) { throw e.cause ?: e }
    }

    @RequiresApi(34)
    private fun records(from: LocalDate, until: LocalDate, zone: ZoneId, allowed: Set<Shared>): List<Record> {
        val now = Instant.now().epochSecond
        val out = mutableListOf<Record>()
        fun t(seconds: Long) = Instant.ofEpochSecond(seconds)
        fun name(id: String, byWatch: Boolean = true) = Metadata.Builder().setClientRecordId(id).setClientRecordVersion(now)
            .setRecordingMethod(if (byWatch) Metadata.RECORDING_METHOD_AUTOMATICALLY_RECORDED else Metadata.RECORDING_METHOD_ACTIVELY_RECORDED)
            .setDevice(if (byWatch) Device.Builder().setManufacturer("realme").setModel("Watch 5").setType(Device.DEVICE_TYPE_WATCH).build()
                else Device.Builder().setManufacturer(Build.MANUFACTURER).setModel(Build.MODEL).setType(Device.DEVICE_TYPE_PHONE).build()).build()
        var date = from
        while (date <= until) {
            val d = DayShare.of(date, zone, store().readings(date, zone), now)
            for (h in d.steps) if (h.end > h.start) {
                if (Shared.STEPS in allowed && h.steps > 0) out += StepsRecord.Builder(name("steps ${h.start}"), t(h.start), t(h.end), h.steps.toLong()).build()
                if (Shared.DISTANCE in allowed && h.metres > 0) out += DistanceRecord.Builder(name("distance ${h.start}"), t(h.start), t(h.end), Length.fromMeters(h.metres.toDouble())).build()
            }
            if (Shared.SLEEP in allowed) for ((i, s) in d.sleeps.withIndex()) out += SleepSessionRecord.Builder(name("sleep $date $i"), t(s.first().time), t(s.last().let { it.time + it.b * 60 }))
                .setStages(s.map { SleepSessionRecord.Stage(t(it.time), t(it.time + it.b * 60), stage(it.a)) }).build()
            if (Shared.HEART in allowed) for ((hour, h) in d.heart) out += HeartRateRecord.Builder(name("heart $hour"), t(h.first().time), t(h.last().time + 1),
                h.map { HeartRateRecord.HeartRateSample(it.a.toLong(), t(it.time)) }).build()
            if (Shared.OXYGEN in allowed) for (r in d.oxygen) out += OxygenSaturationRecord.Builder(name("oxygen ${r.time}"), t(r.time), Percentage.fromValue(r.a.toDouble())).build()
            date = date.plusDays(1)
        }
        if (Shared.WORKOUTS in allowed) for (w in store().workouts()) if (w.start >= from.atStartOfDay(zone).toEpochSecond() && w.seconds > 0 && w.start + w.seconds <= now)
            out += ExerciseSessionRecord.Builder(name(workoutId(w), w.sport >= 0), t(w.start), t(w.start + w.seconds), sport(w.sport)).apply { options.sports[w.sport]?.let(::setTitle) }.build()
        return out
    }

    private fun workoutId(w: Workout) = "workout ${w.start}"

    @RequiresApi(34)
    private fun stage(s: Int) = when (s) {
        Health.AWAKE -> SleepSessionRecord.StageType.STAGE_TYPE_AWAKE
        Health.DEEP -> SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_DEEP
        Health.REM -> SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_REM
        else -> SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_LIGHT
    }

    /** Only the sports whose number is known; the owner's own name goes along as the title. */
    @RequiresApi(34)
    private fun sport(s: Int) = when (s) {
        Workout.OUTDOOR_WALK, -1 -> ExerciseSessionType.EXERCISE_SESSION_TYPE_WALKING
        -2 -> ExerciseSessionType.EXERCISE_SESSION_TYPE_RUNNING
        -3 -> ExerciseSessionType.EXERCISE_SESSION_TYPE_BIKING
        else -> ExerciseSessionType.EXERCISE_SESSION_TYPE_OTHER_WORKOUT
    }

    /** A workout deleted here should not live on there. */
    fun forget(w: Workout) {
        if (Build.VERSION.SDK_INT < 34 || !options.shareHealth || Shared.WORKOUTS !in given) return
        context.getSystemService(HealthConnectManager::class.java).deleteRecords(listOf(RecordIdFilter.fromClientRecordId(ExerciseSessionRecord::class.java, workoutId(w))), Runnable::run,
            object : OutcomeReceiver<Void, HealthConnectException> {
                override fun onResult(r: Void?) {}
                override fun onError(e: HealthConnectException) { android.util.Log.w("WatchLink", "Health Connect: delete ${e.errorCode}") }
            })
    }

    private companion object { const val DAYS = 30L; const val BATCH = 200 }
}
