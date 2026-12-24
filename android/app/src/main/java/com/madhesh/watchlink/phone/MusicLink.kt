package com.madhesh.watchlink.phone

import android.content.*
import android.media.*
import android.media.session.*
import android.os.*
import com.madhesh.watchlink.WatchLinkApp
import com.madhesh.watchlink.ble.WatchConnection.Status
import com.madhesh.watchlink.protocol.*

/** Shows what is playing on the watch, and passes its buttons back. Android allows this with notification access. */
class MusicLink(private val app: WatchLinkApp) {
    private val sessions = app.getSystemService(MediaSessionManager::class.java)
    private val audio = app.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val component = ComponentName(app, NotificationRelay::class.java)
    private var listening = false
    private var player: MediaController? = null
    /** What the watch was told last; null when it must be told again. */
    private var told: Any? = null
    private var toldAt = 0L
    private var toldPosition = 0
    private var screenOpen = false

    private val changed = MediaSessionManager.OnActiveSessionsChangedListener { choose(it.orEmpty()) }
    private val watcher = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = choose(active())
        override fun onMetadataChanged(metadata: MediaMetadata?) = tick()
        override fun onAudioInfoChanged(info: MediaController.PlaybackInfo) = tick()
        override fun onSessionDestroyed() = choose(active())
    }

    private fun active() = try { sessions.getActiveSessions(component) } catch (_: SecurityException) { emptyList() }

    private fun choose(all: List<MediaController>) {
        val next = all.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: all.firstOrNull { it.sessionToken == player?.sessionToken } ?: all.firstOrNull { it.metadata != null }
        if (next?.sessionToken != player?.sessionToken) {
            player?.unregisterCallback(watcher)
            player = next
            next?.registerCallback(watcher, main)
        }
        tick()
    }

    private fun listen(on: Boolean) {
        if (on == listening) return
        if (on) try { sessions.addOnActiveSessionsChangedListener(changed, component, main); listening = true; choose(active()) } catch (_: SecurityException) { }
        else { sessions.removeOnActiveSessionsChangedListener(changed); player?.unregisterCallback(watcher); player = null; listening = false }
    }

    /** Called after anything changes. Sends only news, and nothing while directions have the watch's screen. */
    fun tick() {
        val watch = app.watch
        if (watch.status != Status.READY) { told = null; screenOpen = false }
        val on = app.options.music && NotificationRelay.allowed(app)
        listen(on)
        if (watch.status != Status.READY) return
        if (watch.showingDirections) return leave()
        if (!on) { if (screenOpen && watch.change { listOf(it.frame(0x0A, Extras.music(null, 0)), Extras.musicScreen(false)) }) { screenOpen = false; told = null }; return }
        val track = track()
        if (track == null && !screenOpen) return
        val news = listOf(track?.copy(position = 0), volume())
        val now = SystemClock.elapsedRealtime()
        val expected = toldPosition + if (track?.playing == true) ((now - toldAt) / 1000).toInt() else 0
        if (news == told && (track == null || Math.abs(track.position - expected) <= 3)) return
        val first = told == null
        val sent = watch.change { s ->
            listOfNotNull(if (first) Extras.musicOn else null, if ((track != null) != screenOpen) Extras.musicScreen(track != null) else null, s.frame(0x0A, Extras.music(track, volume())))
        }
        if (sent) { told = news; toldAt = now; toldPosition = track?.position ?: 0; screenOpen = track != null }
    }

    /** Closes the music screen, so that it cannot cover directions. */
    fun leave() {
        told = null
        if (screenOpen && app.watch.change { listOf(Extras.musicScreen(false)) }) screenOpen = false
    }

    /** What another app is playing. */
    fun elsewhere() = if (player?.packageName == app.packageName) null else track()

    private fun track(): Extras.Track? {
        val p = player ?: return null
        val about = p.metadata ?: return null
        val state = p.playbackState
        val playing = state?.state == PlaybackState.STATE_PLAYING
        val moved = if (playing) ((SystemClock.elapsedRealtime() - state!!.lastPositionUpdateTime) * state.playbackSpeed).toLong() else 0
        return Extras.Track(about.getString(MediaMetadata.METADATA_KEY_TITLE) ?: about.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: return null,
            about.getString(MediaMetadata.METADATA_KEY_ARTIST).orEmpty(), playing,
            (((state?.position ?: 0) + moved).coerceAtLeast(0) / 1000).toInt(), (about.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0) / 1000).toInt())
    }

    private val loudest get() = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
    private fun volume() = Math.round(audio.getStreamVolume(AudioManager.STREAM_MUSIC) * Extras.VOLUME_STEPS / loudest.toFloat())

    fun button(which: Int, value: Int) {
        if (!app.options.music) return
        val controls = player?.transportControls
        when (which) {
            1 -> controls?.play()
            2 -> controls?.pause()
            4 -> controls?.skipToPrevious()
            5 -> controls?.skipToNext()
            // The watch sends a percentage.
            15 -> try { audio.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(value.coerceIn(0, 100) * loudest / 100f), 0) } catch (_: SecurityException) { }
        }
        main.postDelayed(::tick, 300)
    }
}
