package com.madhesh.watchlink

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.*
import android.os.*
import com.madhesh.watchlink.ble.WatchConnection.Status
import java.time.*

/** Keeps the watch connected while the app is closed or the phone is locked. */
class LinkService : Service() {
    private val app get() = application as WatchLinkApp
    private val refresh: () -> Unit = {
        if (state() != shown) getSystemService(NotificationManager::class.java).notify(ID, notification())
    }
    private var shown: Pair<Int, Boolean>? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        when (intent?.action) {
            STOP_RINGING -> app.ringer.stop()
            WAKE -> { app.watch.nudge(); app.watch.refresh(); app.syncIfOlderThan(if (LocalTime.now() >= LocalTime.of(23, 40)) 5 else 25); app.weather.update() }
            STOP -> { app.options.directions = false; app.options.maps = false; app.options.stayConnected = false }
        }
        if (!wanted(app)) { stopSelf(); return START_NOT_STICKY }
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.link_channel), NotificationManager.IMPORTANCE_LOW))
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        else startForeground(ID, notification())
        app.listen(refresh)
        app.navigator.follow(app.options.directions, app.options.maps)
        app.watch.hold()
        planWake()
        return START_STICKY
    }

    private val wake get() = PendingIntent.getService(this, 3, Intent(this, LinkService::class.java).setAction(WAKE), PendingIntent.FLAG_IMMUTABLE)

    /**
     * Every half hour, also while the phone sleeps. The watch only hands over the current day,
     * so there is always one shortly before midnight.
     */
    private fun planWake() {
        val now = LocalDateTime.now()
        val late = now.toLocalDate().atTime(23, 48)
        val soon = now.plusMinutes(30)
        val next = if (now < late.minusMinutes(1) && soon > late) late else soon
        getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), wake)
    }

    override fun onDestroy() {
        getSystemService(AlarmManager::class.java).cancel(wake)
        app.unlisten(refresh)
        app.navigator.follow(false, false)
        app.watch.keepConnected = false
        super.onDestroy()
    }

    private fun state() = when {
        app.ringer.ringing -> R.string.link_ringing
        app.navigator.turn != null -> R.string.osmand_following
        app.watch.status == Status.READY -> R.string.link_connected
        else -> R.string.link_waiting
    } to app.ringer.ringing

    private fun notification(): Notification {
        val (text, ringing) = state().also { shown = it }
        fun act(code: Int, action: String) = PendingIntent.getService(this, code, Intent(this, LinkService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_directions)
            .setContentTitle(getString(text))
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(true)
            .addAction(if (ringing) Notification.Action.Builder(null, getString(R.string.stop_ringing), act(2, STOP_RINGING)).build()
                else Notification.Action.Builder(null, getString(R.string.stop), act(1, STOP)).build())
            .build()
    }

    companion object {
        private const val CHANNEL = "link"
        private const val ID = 1
        private const val STOP = "stop"
        private const val WAKE = "wake"
        private const val STOP_RINGING = "stop ringing"

        private fun wanted(app: WatchLinkApp) = app.options.stayConnected || app.options.directions || app.options.maps

        /** Starts, updates or stops the service to match what the user chose. */
        fun update(context: Context) {
            val intent = Intent(context, LinkService::class.java)
            val allowed = Build.VERSION.SDK_INT < 31 ||
                context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
            if (!allowed || !wanted(context.applicationContext as WatchLinkApp)) { context.stopService(intent); return }
            // Android refuses this at some moments in the background; opening the app starts it then.
            try { context.startForegroundService(intent) } catch (_: IllegalStateException) { }
        }
    }
}

/** Connects again after the phone restarts or the app is updated. */
class StartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) LinkService.update(context)
    }
}
