package com.madhesh.watchlink.phone

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.content.pm.*
import android.location.*
import android.os.*
import com.madhesh.watchlink.*
import com.madhesh.watchlink.protocol.*
import java.util.Locale

/**
 * Records a walk, run or ride with this phone's GPS. Nothing is recorded unless the user starts it.
 * It is saved every minute, so if Android ends the app, the workout up to then is listed the next time it opens.
 */
class Recorder(private val app: WatchLinkApp) {
    /** What the page shows. [metres] and [seconds] are up to now. */
    data class Now(val sport: Int, val seconds: Int, val metres: Int, val paused: Boolean, val fix: Boolean, val route: Route?)

    private val service = app.getSystemService(LocationManager::class.java)
    private var recording: Recording? = null
    private var fixAt = 0L
    private var keptAt = 0L
    val running get() = recording != null
    val paused get() = recording?.paused == true

    fun allowed() = app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    fun gpsOn() = try { service.isProviderEnabled(LocationManager.GPS_PROVIDER) } catch (_: IllegalArgumentException) { false }

    fun now(): Now? {
        val r = recording ?: return null
        val t = SystemClock.elapsedRealtime()
        return Now(r.sport, r.seconds(t), r.metres.toInt(), r.paused, t - fixAt < 10_000, if (r.points.size > 1) r.route() else null)
    }

    /** False when it may not or cannot start. */
    @SuppressLint("MissingPermission")
    fun start(sport: Int): Boolean {
        if (running || !allowed()) return false
        try {
            app.startForegroundService(Intent(app, RecorderService::class.java))
            service.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2_000, 0f, listener, Looper.getMainLooper())
        } catch (_: Exception) { app.stopService(Intent(app, RecorderService::class.java)); return false } // No GPS, or the app is no longer in front.
        val t = SystemClock.elapsedRealtime()
        recording = Recording(System.currentTimeMillis() / 1000, sport, t).also { app.health.unfinished = it.start }
        fixAt = -60_000; keptAt = t
        app.refreshScreens()
        return true
    }

    fun pause() { val t = SystemClock.elapsedRealtime(); recording?.let { if (it.paused) it.resume(t) else it.pause(t) }; app.refreshScreens() }

    /** Ends it, and keeps it when [save] is true. Returns the start, which names the workout. */
    fun stop(save: Boolean): Long? {
        val r = recording ?: return null
        val t = SystemClock.elapsedRealtime()
        recording = null
        service.removeUpdates(listener)
        app.stopService(Intent(app, RecorderService::class.java))
        val workout = r.workout(t); val route = r.route()
        app.disk.execute {
            if (save) keep(workout, route) else app.health.delete(workout)
            app.health.unfinished = null
            if (save) app.healthChanged()
        }
        app.refreshScreens()
        // Fetches the heart rate the watch measured meanwhile.
        if (save) app.syncIfOlderThan(0)
        return r.start
    }

    private fun keep(workout: Workout, route: Route) = app.health.save(emptyList(), listOf(workout), if (route.points.size > 1) listOf(route) else emptyList())

    private val listener = object : LocationListener {
        override fun onLocationChanged(l: Location) {
            val r = recording ?: return
            val t = SystemClock.elapsedRealtime()
            fixAt = t
            if (t - keptAt >= 60_000 && r.points.size > 1) { keptAt = t; val workout = r.workout(t); val route = r.route(); app.disk.execute { keep(workout, route) } }
            if (r.move(l.latitude, l.longitude, if (l.hasAccuracy()) l.accuracy else 100f, t) > 0 && app.options.kmBuzz) {
                val s = r.seconds(t); val pace = (s * 1000L / r.metres).toInt()
                app.watch.sendMessage(app.getString(R.string.app_name), String.format(Locale.getDefault(), "%d km", (r.metres / 1000).toInt()), "${clock(s)}, ${clock(pace)} per km")
            }
        }
        override fun onProviderDisabled(provider: String) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        @Deprecated("Older Android calls it") override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    private fun clock(s: Int) = if (s >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) else String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
}

/** Keeps the recording going with the phone locked. */
class RecorderService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.record_channel), NotificationManager.IMPORTANCE_LOW))
        val shown = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_directions).setContentTitle(getString(R.string.recording)).setOngoing(true)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, shown, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION) else startForeground(ID, shown)
        return START_NOT_STICKY
    }

    private companion object { const val CHANNEL = "record"; const val ID = 3 }
}
