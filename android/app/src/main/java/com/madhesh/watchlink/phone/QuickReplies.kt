package com.madhesh.watchlink.phone

import android.app.*
import android.content.*
import android.os.*

/** Remembers how the last messages can be answered. Kept in memory only, and never what they said. */
class QuickReplies(private val context: Context, private val texts: () -> List<String>) {
    private val answers = object : LinkedHashMap<Int, Notification.Action>() {
        override fun removeEldestEntry(eldest: Map.Entry<Int, Notification.Action>) = size > 20
    }

    fun remember(message: Int, n: Notification) {
        val all = n.actions.orEmpty().toList() + Notification.WearableExtender(n).actions
        all.firstOrNull { a -> a.actionIntent != null && a.remoteInputs.orEmpty().any { it.allowFreeFormInput } }?.let { answers[message] = it }
    }

    /** Answers through the app the message came from. False when that is not possible. */
    fun send(message: Int, which: Int): Boolean {
        val text = texts().getOrNull(which) ?: return false
        val action = answers[message] ?: return false
        if (Build.VERSION.SDK_INT >= 31 && action.isAuthenticationRequired && context.getSystemService(KeyguardManager::class.java).isDeviceLocked) return false
        val inputs = action.remoteInputs
        val intent = Intent()
        RemoteInput.addResultsToIntent(inputs, intent, Bundle().apply { for (i in inputs) if (i.allowFreeFormInput) putCharSequence(i.resultKey, text) })
        return try { action.actionIntent.send(context, 0, intent); true } catch (_: PendingIntent.CanceledException) { false }
    }
}
