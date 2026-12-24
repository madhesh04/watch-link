package com.madhesh.watchlink.osmand

import android.content.Context
import android.os.*
import com.madhesh.watchlink.*
import com.madhesh.watchlink.ble.WatchConnection
import com.madhesh.watchlink.protocol.*

/** Carries the turns of OsmAnd and Google Maps to the watch. */
class Navigator(private val context: Context, private val watch: WatchConnection, private val options: Options) : OsmAndLink.Listener {
    private var osmand = false
    private var maps = false
    val state get() = link.state
    val turn get() = guide.current
    /** What Google Maps says about the turn, while it leads. */
    val mapsText get() = lastMaps?.text?.takeIf { turn != null }
    var onChange: (() -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private val link = OsmAndLink(context, this)
    private var guide = Guide()
    private var alert = TurnAlert()
    private var ticks = 0
    private var lastMaps: MapsNotice.Turn? = null

    fun follow(osmandToo: Boolean, mapsToo: Boolean) {
        val was = osmand || maps
        if (osmandToo != osmand) { osmand = osmandToo; if (osmand) link.start() else { link.stop(); if (lastMaps == null) end() } }
        if (mapsToo != maps) { maps = mapsToo; if (!maps && lastMaps != null) end() }
        val on = osmand || maps
        if (on == was) return
        main.removeCallbacks(tick)
        if (on) main.postDelayed(tick, TICK) else end()
        changed()
    }

    /** Forgets the route at once. */
    private fun end() {
        guide = Guide(); alert = TurnAlert(); lastMaps = null
        watch.endDirections()
        changed()
    }

    fun retry() { if (osmand) link.retry() }

    private val tick = object : Runnable {
        override fun run() {
            main.postDelayed(this, TICK)
            if (++ticks % 3 == 0) retry()
            val now = SystemClock.elapsedRealtime()
            // Google Maps says nothing while the car stands still, but its notification stays.
            val m = lastMaps
            apply(if (m != null) guide.onMaps(m.arrow, m.metres ?: 0, now) else guide.onTime(now))
        }
    }

    override fun onTurn(type: Int, metres: Int) {
        if (lastMaps != null) return // One route at a time.
        val now = SystemClock.elapsedRealtime()
        apply(guide.onTurn(type, metres, now))
        val turn = guide.current ?: return
        if (Directions.Arrow.ofOsmAnd(type) == turn.arrow && metres >= 0 && alert.onTurn(turn.arrow, metres, now) && options.buzz) buzz(turn, null)
    }

    /**
     * [picture] is the one beside the words: its name, see [MapsIcon], and which way it points. What the owner chose
     * for a picture comes first. The words come last, because road names can hold words like "Head" or "Left".
     */
    fun onMaps(said: MapsNotice.Turn, picture: Pair<String, Directions.Arrow?>?) {
        if (!maps) return
        val known = options.mapsIcons
        val arrow = picture?.let { (name, shape) ->
            if (name !in known || known[name] == null && shape != null) options.mapsIcons = known + (name to shape)
            known[name] ?: shape
        } ?: said.arrow
        // Right at a turn the distance is left out. Without a picture it is only a notice, such as "Rerouting...".
        val metres = said.metres ?: if (lastMaps != null && picture != null && arrow != null) 0 else return
        val turn = said.copy(arrow = arrow, metres = metres)
        lastMaps = turn
        val now = SystemClock.elapsedRealtime()
        apply(guide.onMaps(arrow, metres, now))
        val shown = guide.current ?: return
        if (alert.onTurn(shown.arrow, shown.metres, now) && options.buzz) buzz(shown, turn.text)
    }

    fun mapsClosed() { if (lastMaps != null) end() }

    /** A short message, because that is what makes this watch vibrate. */
    private fun buzz(turn: Guide.Step.Show, words: String?) {
        val name = context.resources.getStringArray(R.array.turns)[turn.arrow.code]
        val far = context.getString(R.string.metres, turn.metres)
        watch.sendMessage(context.getString(R.string.app_name), name, if (words.isNullOrEmpty()) far else "$far. $words")
    }

    override fun onClosed() { if (lastMaps == null) guide.onClosed(SystemClock.elapsedRealtime()) }
    override fun onState() = changed()

    private fun apply(step: Guide.Step?) {
        when (step) {
            is Guide.Step.Show -> watch.showDirections(step)
            Guide.Step.End -> watch.endDirections()
            null -> Unit
        }
        changed()
    }

    private fun changed() { onChange?.invoke() }

    private companion object { const val TICK = 5_000L }
}
