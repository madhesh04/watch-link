package com.madhesh.watchlink.protocol

import org.junit.Assert.*
import org.junit.Test

class PhoneAlertsTest {
    private val rules = PhoneAlerts.Rules(on = true, apps = setOf("chat", "phone"), calls = true, onlyWhenScreenOff = false)
    private val alerts = PhoneAlerts()
    private fun item(app: String = "chat", key: String = "k", title: String = "Ann", text: String = "Hi", ongoing: Boolean = false,
                     summary: Boolean = false, incoming: Boolean = false) = PhoneAlerts.Item(app, key, title, text, ongoing, summary, incoming)
    private fun ok(i: PhoneAlerts.Item, r: PhoneAlerts.Rules = rules, screenOn: Boolean = false, now: Long = 0) = alerts.shouldSend(i, r, screenOn, now)

    @Test fun onlyChosenAppsAndRealMessages() {
        assertTrue(ok(item()))
        assertFalse(ok(item(app = "game")))
        assertFalse(ok(item(key = "a", ongoing = true)))
        assertFalse(ok(item(key = "b", summary = true)))
        assertFalse(ok(item(key = "c", title = " ", text = "")))
        assertFalse(ok(item(key = "d"), rules.copy(on = false)))
    }

    @Test fun repeatsAreDroppedButNewTextIsNot() {
        assertTrue(ok(item())); assertFalse(ok(item()))
        assertTrue(ok(item(text = "Hi again"), now = 100))
        alerts.removed("k")
        assertTrue(ok(item(text = "Hi again"), now = 200))
    }

    @Test fun aFastChangingNotificationIsSlowedDown() {
        val sent = (0 until 60).count { ok(item(text = "$it"), now = it * 1_000L) }
        assertTrue("$sent", sent in 5..15)
        assertTrue(ok(item(key = "other"), now = 60_000))
    }

    @Test fun screenRule() {
        val r = rules.copy(onlyWhenScreenOff = true)
        assertFalse(ok(item(), r, screenOn = true)); assertTrue(ok(item(), r, screenOn = false))
        assertTrue(ok(item(key = "call", ongoing = true, incoming = true), r, screenOn = true))
    }

    @Test fun callsAlertOncePerCallWhateverTheAppList() {
        val call = item(app = "dialer", key = "c1", ongoing = true, incoming = true)
        assertTrue(ok(call)); assertFalse(ok(call.copy(text = "changed")))
        assertFalse(ok(call.copy(key = "c2"), rules.copy(calls = false)))
        alerts.removed("c1"); assertTrue(ok(call))
        assertTrue(PhoneAlerts().shouldSend(call, rules.copy(on = false), false, 0))
    }

    @Test fun appNumbersAreStableAndInRange() {
        assertEquals(PhoneAlerts.appId("com.whatsapp"), PhoneAlerts.appId("com.whatsapp"))
        for (n in listOf("a", "com.whatsapp", "polygenelubricants", "")) assertTrue(PhoneAlerts.appId(n) in 1..0x7ffe)
    }
}
