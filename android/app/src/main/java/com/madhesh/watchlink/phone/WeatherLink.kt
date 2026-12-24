package com.madhesh.watchlink.phone

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.location.*
import android.os.*
import com.madhesh.watchlink.WatchLinkApp
import com.madhesh.watchlink.ble.WatchConnection.Status
import com.madhesh.watchlink.protocol.Forecast
import java.net.URL
import java.time.*
import java.util.Locale
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

/**
 * The only part of the app that uses the internet. It sends Open-Meteo a position rounded to a
 * tenth of a degree, about 10 km, and nothing else. The name of the place comes from Android's own lookup,
 * which on most phones asks Google.
 */
class WeatherLink(private val app: WatchLinkApp) {
    private val main = Handler(Looper.getMainLooper())
    private val network = Executors.newSingleThreadExecutor()
    private var loading = false
    var problem: String? = null; private set
    var forecast: Forecast? = null; private set
    /** The connection and forecast the watch was told about last. */
    private var told: Any? = null

    fun allowed() = app.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Android gives a position only while the app is open, so this runs then; the last place is used in between. */
    @SuppressLint("MissingPermission")
    fun locate() {
        if (!app.options.weather || !allowed()) return
        val service = app.getSystemService(LocationManager::class.java)
        val sources = service.getProviders(true).filter { it != LocationManager.PASSIVE_PROVIDER && it != LocationManager.GPS_PROVIDER }
        service.getProviders(false).mapNotNull { try { service.getLastKnownLocation(it) } catch (_: SecurityException) { null } }.maxByOrNull { it.time }?.let(::found)
        val source = sources.firstOrNull { it == "fused" } ?: sources.firstOrNull()
        if (source == null) { if (app.options.place == null) fail("Turn on Location on this phone, then open Watch Link again."); return }
        try {
            if (Build.VERSION.SDK_INT >= 30) service.getCurrentLocation(source, null, app.mainExecutor) { if (it != null) found(it) else if (app.options.place == null) fail("This phone could not find its location.") }
            else @Suppress("DEPRECATION") service.requestSingleUpdate(source, { found(it) }, Looper.getMainLooper())
        } catch (_: SecurityException) { }
    }

    private fun found(l: Location) {
        if (!app.options.weather) return
        val place = String.format(Locale.ROOT, "%.1f,%.1f", l.latitude, l.longitude)
        val moved = place != app.options.place
        if (moved) app.options.place = place
        name(l.latitude, l.longitude)
        update(moved)
    }

    private var named = ""
    /** Looks the name up once per few hundred metres. The old one stays when that fails. */
    private fun name(lat: Double, lon: Double) {
        val here = String.format(Locale.ROOT, "%.2f,%.2f", lat, lon)
        if (here == named || !Geocoder.isPresent()) return
        named = here
        network.execute {
            @Suppress("DEPRECATION") // The newer call needs Android 13.
            val a = try { Geocoder(app).getFromLocation(lat, lon, 1)?.firstOrNull() } catch (_: Exception) { null }
            val name = listOf(a?.locality, a?.subAdminArea, a?.adminArea).firstOrNull { !it.isNullOrBlank() }
            main.post {
                if (!app.options.weather) return@post
                if (name == null) named = "" else if (name != app.options.placeName) { app.options.placeName = name; tick() }
            }
        }
    }

    /** Loads new weather when the last is about an hour old. */
    fun update(now: Boolean = false) {
        val place = app.options.place
        if (!app.options.weather || place == null || loading) return
        if (forecast == null) forecast = app.options.weatherText?.let(::read)
        val age = Math.abs(System.currentTimeMillis() - app.options.weatherTime)
        if (!now && age < 55 * 60_000L && forecast != null) return tick()
        loading = true
        val (lat, lon) = place.split(',')
        network.execute {
            val text = try { load(lat, lon) } catch (_: Exception) { null }
            val fresh = text?.let(::read)
            main.post {
                loading = false
                if (!app.options.weather) return@post
                if (fresh == null) return@post fail("The weather could not be loaded. It is tried again later.")
                forecast = fresh; problem = null
                app.options.weatherText = text
                app.options.weatherTime = System.currentTimeMillis()
                if (app.options.place != place) update(true)
            }
        }
    }

    /** Sends the weather once per forecast and connection, and again after directions used its place. */
    fun tick() {
        val watch = app.watch
        if (!app.options.weather || watch.status != Status.READY || watch.showingDirections) { told = null; return }
        val f = forecast ?: return
        val time = app.options.weatherTime
        val name = app.options.placeName ?: "My location"
        if (told == time to name || System.currentTimeMillis() - time > OLD) return
        if (watch.showWeather(f.record(name, LocalDateTime.now()))) told = time to name
    }

    /** Forgets the place and the weather. */
    fun clear() { forecast = null; problem = null; told = null; named = ""; app.options.place = null; app.options.placeName = null; app.options.weatherText = null; app.options.weatherTime = 0 }

    private fun fail(why: String) { problem = why; app.refreshScreens() }

    private fun load(lat: String, lon: String): String {
        val c = URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,relative_humidity_2m,weather_code,is_day" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max&timezone=auto&forecast_days=6").openConnection() as HttpsURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 10_000
        c.setRequestProperty("User-Agent", "weather") // Android's own would name the phone's model.
        try {
            check(c.responseCode == 200)
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    private fun read(text: String): Forecast? = try {
        val all = JSONObject(text)
        val now = all.getJSONObject("current"); val days = all.getJSONObject("daily")
        fun day(name: String, i: Int) = days.getJSONArray(name).getDouble(i)
        fun sun(name: String) = LocalDateTime.parse(days.getJSONArray(name).getString(0)).toLocalTime()
        Forecast(Forecast.codeFor(now.getInt("weather_code")), now.getDouble("temperature_2m"), day("temperature_2m_max", 0), day("temperature_2m_min", 0),
            now.getInt("relative_humidity_2m"), days.getJSONArray("uv_index_max").optDouble(0, 0.0), now.getInt("is_day") == 1, sun("sunrise"), sun("sunset"),
            (1 until days.getJSONArray("weather_code").length()).map { Forecast.Day(Forecast.codeFor(day("weather_code", it).toInt()), day("temperature_2m_max", it), day("temperature_2m_min", it)) })
    } catch (_: org.json.JSONException) { null } catch (_: DateTimeException) { null }

    private companion object { const val OLD = 6 * 3600_000L }
}
