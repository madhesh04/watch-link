package com.madhesh.watchlink

import android.app.*
import android.content.Intent
import android.os.*
import com.madhesh.watchlink.ble.WatchConnection
import com.madhesh.watchlink.health.*
import com.madhesh.watchlink.osmand.Navigator
import com.madhesh.watchlink.phone.*
import com.madhesh.watchlink.protocol.BatteryReading
import com.madhesh.watchlink.protocol.Settings
import java.time.*
import java.util.concurrent.Executors

/** Holds everything that must outlive a screen. Used from the main thread. */
class WatchLinkApp : Application() {
    private val listeners = LinkedHashSet<() -> Unit>()
    private val main = Handler(Looper.getMainLooper())
    /** One thread, so saving, reading and deleting never overlap. */
    val disk = Executors.newSingleThreadExecutor()

    val options by lazy { Options(this, ::changed) }
    val watch by lazy { WatchConnection(this) }
    val navigator by lazy { Navigator(this, watch, options) }
    val ringer by lazy { Ringer(this, { options }, ::changed) }
    val player by lazy { Player(this, ::changed) }
    val phoneData by lazy { PhoneData(contentResolver) }
    val music by lazy { MusicLink(this) }
    val weather by lazy { WeatherLink(this) }
    val notes by lazy { NoteBook(this, ::changed) }
    val recorder by lazy { Recorder(this) }
    /** Takes a photo while the camera page is open. */
    var onShutter: (() -> Unit)? = null
    /** Opens or closes the camera page while the app is on screen. */
    var onCamera: ((Boolean) -> Unit)? = null
    val quickReplies by lazy { QuickReplies(this) { options.replies } }
    val health by lazy { HealthStore(this) }
    /** Goes up when the stored readings change, so screens load them again. */
    var healthVersion = 0; private set
    var batteryVersion = 0; private set
    val connect by lazy { HealthConnect(this, options, { health }, disk, ::changed) }

    override fun onCreate() {
        super.onCreate()
        watch.onChange = ::changed
        watch.onFeatures = {
            if (options.keepTime) setTime()
            watch.change { it.askExtras() }
            weather.update()
            main.postDelayed({ syncIfOlderThan(10) }, 3_000)
        }
        watch.onReply = { message, which -> options.replying && quickReplies.send(message, which) }
        watch.beforeDirections = { music.leave() }
        watch.onMedia = { button, value ->
            when (button) {
                PHOTO, PHOTOS -> onShutter?.invoke() ?: camera()
                CAMERA -> if (onShutter == null) camera()
                CAMERA_CLOSED -> onCamera?.invoke(false)
                else -> music.button(button, value)
            }
        }
        watch.onFindPhone = { ring -> if (ring) ringer.start() else ringer.stop() }
        watch.onBattery = { level ->
            val now = BatteryReading(System.currentTimeMillis() / 1000, level)
            disk.execute { if (health.saveBattery(now)) main.post { batteryVersion++; changed() } }
        }
        watch.onHealth = { round ->
            if (round.done) options.lastSync = System.currentTimeMillis()
            disk.execute { health.save(round.readings, round.workouts, round.routes); healthChanged() }
        }
        navigator.onChange = ::changed
    }

    /** Android does not let an app open itself from the background, so then it is a notification to tap. */
    private fun camera() {
        onCamera?.let { return it(true) }
        val service = getSystemService(NotificationManager::class.java)
        service.createNotificationChannel(NotificationChannel("camera", getString(R.string.camera_channel), NotificationManager.IMPORTANCE_HIGH))
        service.notify(4, Notification.Builder(this, "camera").setSmallIcon(R.drawable.ic_directions).setContentTitle(getString(R.string.camera_asked)).setContentText(getString(R.string.camera_tap))
            .setAutoCancel(true).setTimeoutAfter(60_000).setContentIntent(PendingIntent.getActivity(this, 5, Intent(this, MainActivity::class.java).setAction(MainActivity.CAMERA), PendingIntent.FLAG_IMMUTABLE)).build())
    }

    private companion object {
        /** The watch's camera buttons, on the same channel as its music buttons. */
        const val PHOTO = 6; const val PHOTOS = 7; const val CAMERA = 10; const val CAMERA_CLOSED = 11
    }

    fun setTime() = watch.change { listOf(Settings.time(ZonedDateTime.now(), it.features)) }

    fun syncIfOlderThan(minutes: Int) {
        // A clock set back must not stop the syncs.
        val age = Math.abs(System.currentTimeMillis() - options.lastSync)
        if (options.health && age >= minutes * 60_000L) watch.syncHealth()
    }

    /** May be called from any thread. */
    fun healthChanged() { main.post { healthVersion++; changed(); connect.later() } }

    fun listen(listener: () -> Unit) { listeners += listener }
    fun unlisten(listener: () -> Unit) { listeners -= listener }
    fun refreshScreens() = changed()
    /** Music and weather look for themselves whether the watch needs news. Later, so that they never run inside another change. */
    private val news = Runnable { music.tick(); weather.tick() }
    private fun changed() {
        listeners.toList().forEach { it() }
        main.removeCallbacks(news); main.postDelayed(news, 300)
    }
}
