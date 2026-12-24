package com.madhesh.watchlink.phone

import android.app.Notification
import android.content.*
import android.os.*
import android.provider.Settings
import android.service.notification.*
import com.madhesh.watchlink.*
import com.madhesh.watchlink.ble.WatchConnection.Status
import com.madhesh.watchlink.protocol.*

/** Passes the chosen apps' notifications to the watch. Nothing is stored or written to the log. */
class NotificationRelay : NotificationListenerService() {
    private val alerts = PhoneAlerts()

    override fun onNotificationPosted(posted: StatusBarNotification) {
        val app = application as WatchLinkApp
        if (posted.packageName == MAPS && app.options.maps && posted.isOngoing) return route(app, posted)
        if (posted.packageName == packageName || app.watch.status != Status.READY) return
        val item = read(posted)
        val screenOn = getSystemService(PowerManager::class.java).isInteractive
        if (!alerts.shouldSend(item, app.options.alertRules, screenOn, SystemClock.elapsedRealtime())) return
        if (item.incomingCall) app.watch.sendMessage("Phone", getString(R.string.incoming_call), item.title.ifBlank { item.text }, PhoneAlerts.appId("call"))
        else app.watch.sendMessage(label(item.app), item.title, item.text, PhoneAlerts.appId(item.app)) { if (app.options.replying) app.quickReplies.remember(it, posted.notification) }
    }

    override fun onNotificationRemoved(removed: StatusBarNotification) {
        alerts.removed(removed.key)
        if (removed.key == route) { route = null; (application as WatchLinkApp).navigator.mapsClosed() }
    }

    /** The notification Google Maps shows while it navigates. */
    private var route: String? = null
    private fun route(app: WatchLinkApp, posted: StatusBarNotification) {
        val x = posted.notification.extras
        fun text(key: String) = x.getCharSequence(key)?.toString()
        // Not the sub text: its distance is the whole route's.
        val turn = MapsNotice.parse(text(Notification.EXTRA_TITLE), text(Notification.EXTRA_TEXT), text(Notification.EXTRA_BIG_TEXT), text("android.shortCriticalText")) ?: return
        route = posted.key
        app.navigator.onMaps(turn, posted.notification.getLargeIcon()?.let(::picture))
    }

    /** The picture's name, and which way it points. */
    private fun picture(icon: android.graphics.drawable.Icon): Pair<String, Directions.Arrow?>? = try {
        icon.loadDrawable(this)?.let { d ->
            fun dots(side: Int): IntArray {
                val b = android.graphics.Bitmap.createBitmap(side, side, android.graphics.Bitmap.Config.ARGB_8888)
                d.setBounds(0, 0, side, side); d.draw(android.graphics.Canvas(b))
                return IntArray(side * side).also { b.getPixels(it, 0, side, 0, 0, side, side) }
            }
            MapsIcon.of(dots(MapsIcon.SIDE))?.let { it to MapsShape.arrow(MapsShape.shades(dots(MapsShape.SIDE))) }
        }
    } catch (_: RuntimeException) { null }

    private fun read(posted: StatusBarNotification): PhoneAlerts.Item {
        val n = posted.notification
        val call = n.category == Notification.CATEGORY_CALL
        // Android 12 and later say which kind of call it is; before that only a ringing call may fill the screen.
        val kind = n.extras.getInt("android.callType", 0)
        return PhoneAlerts.Item(posted.packageName, posted.key,
            n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
            n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty(),
            ongoing = call || posted.isOngoing || n.flags and Notification.FLAG_FOREGROUND_SERVICE != 0 || n.category in QUIET,
            summary = n.flags and Notification.FLAG_GROUP_SUMMARY != 0,
            incomingCall = call && (kind == 1 || kind == 0 && n.fullScreenIntent != null))
    }

    private fun label(app: String) = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(app, 0)).toString()
    } catch (_: android.content.pm.PackageManager.NameNotFoundException) { app }

    companion object {
        private const val MAPS = "com.google.android.apps.maps"
        private val QUIET = setOf(Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_PROGRESS, Notification.CATEGORY_SERVICE)

        fun allowed(context: Context) =
            Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty().split(':')
                .any { ComponentName.unflattenFromString(it)?.packageName == context.packageName }

        /** Android's page for this permission; only the user can give it. */
        fun settings(context: Context): Intent = if (Build.VERSION.SDK_INT >= 30)
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(context, NotificationRelay::class.java).flattenToString())
        else Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }
}
