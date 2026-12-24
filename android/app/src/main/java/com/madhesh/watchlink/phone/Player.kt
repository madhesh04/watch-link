package com.madhesh.watchlink.phone

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.media.*
import android.media.session.*
import android.os.*
import com.madhesh.watchlink.*
import com.madhesh.watchlink.R
import com.madhesh.watchlink.protocol.PlayQueue

/** Plays songs from this phone. It is an ordinary Android player, so the watch, headphones and lock screen control it too. */
class Player(private val context: Context, private val changed: () -> Unit) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var media: MediaPlayer? = null
    private var ready = false
    private var songs: List<Song> = emptyList()
    private var queue: PlayQueue? = null
    /** Files in a row that would not play, so that a broken folder does not go round for ever. */
    private var failures = 0
    private var resumeAfterCall = false
    private var hearing = false
    var session: MediaSession? = null; private set
    var problem: String? = null; private set
    var playing = false; private set
    var shuffle = false; private set
    var repeat = PlayQueue.Repeat.OFF; private set
    val song get() = queue?.let { songs[it.now] }
    /** In seconds. */
    val position get() = if (ready) (media?.currentPosition ?: 0) / 1000 else 0

    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(SOUND).setOnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> { resumeAfterCall = false; pause() }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> { val was = playing; pause(); resumeAfterCall = was }
            AudioManager.AUDIOFOCUS_GAIN -> if (resumeAfterCall) resume()
        }
    }.build()
    private val unplugged = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = pause() }

    fun play(all: List<Song>, start: Int) {
        songs = all; failures = 0; problem = null
        queue = PlayQueue(all.size, start, shuffle).also { it.repeat = repeat }
        load()
    }

    private fun load() {
        val song = song ?: return
        media?.release(); ready = false
        val next = MediaPlayer()
        media = next
        playing = true
        next.setAudioAttributes(SOUND)
        next.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
        next.setOnPreparedListener { if (it === media) { ready = true; failures = 0; if (playing) resume() else tell() } }
        next.setOnCompletionListener { if (it === media) go(true) }
        next.setOnErrorListener { it, _, _ -> if (it === media) failed(); true }
        try { next.setDataSource(context, song.uri); next.prepareAsync(); tell() } catch (_: Exception) { failed() }
    }

    private fun failed() {
        ready = false
        problem = "Some songs could not be played."
        if (++failures < minOf(songs.size, 5)) go(true, skipBroken = true) else { playing = false; tell() }
    }

    private fun go(ended: Boolean, skipBroken: Boolean = false) {
        val q = queue ?: return
        if (q.next(ended && !(skipBroken && repeat == PlayQueue.Repeat.ONE)) == null) { playing = false; if (ready) media?.seekTo(0); tell() } else load()
    }

    fun next() = go(false)
    fun previous() { if (position > 5) seek(0) else { queue?.previous(); load() } }

    fun resume() {
        if (song == null) return
        if (!ready) { playing = true; if (failures > 0) { failures = 0; load() }; return }
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { playing = false; return tell() }
        resumeAfterCall = false
        if (!hearing) { context.registerReceiver(unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)); hearing = true }
        media?.start(); playing = true
        tell()
    }

    fun pause() {
        resumeAfterCall = false
        if (ready && playing) media?.pause()
        playing = false
        if (hearing) { context.unregisterReceiver(unplugged); hearing = false }
        tell()
    }

    fun seek(seconds: Int) { if (ready) { media?.seekTo(seconds * 1000); tell(seconds) } }
    fun shuffle(on: Boolean) { shuffle = on; queue?.shuffle(on); changed() }
    fun repeat(how: PlayQueue.Repeat) { repeat = how; queue?.repeat = how; changed() }

    fun close() {
        if (hearing) { context.unregisterReceiver(unplugged); hearing = false }
        audio.abandonAudioFocusRequest(focus)
        media?.release(); media = null; ready = false; playing = false; queue = null; songs = emptyList()
        session?.release(); session = null
        context.stopService(Intent(context, PlayerService::class.java))
        changed()
    }

    /** Tells Android, and through it the watch, what is playing. */
    private fun tell(at: Int = position) {
        val song = song ?: return
        val s = session ?: MediaSession(context, "Watch Link").also {
            session = it
            it.setCallback(object : MediaSession.Callback() {
                override fun onPlay() = resume()
                override fun onPause() = pause()
                override fun onSkipToNext() = next()
                override fun onSkipToPrevious() = previous()
                override fun onSeekTo(pos: Long) = seek((pos / 1000).toInt())
                override fun onStop() = close()
            }, Handler(Looper.getMainLooper()))
            it.setSessionActivity(PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            it.isActive = true
        }
        s.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, song.title).putString(MediaMetadata.METADATA_KEY_ARTIST, song.artist)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, song.seconds * 1000L).build())
        s.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_STOP)
            .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, at * 1000L, if (playing) 1f else 0f).build())
        // Android may refuse this in the background; the music goes on, only its notification is late.
        try { context.startForegroundService(Intent(context, PlayerService::class.java)) } catch (_: IllegalStateException) { }
        changed()
    }

    private companion object {
        val SOUND: AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    }
}

/** Keeps the music going while the app is closed, with Android's usual music controls. */
class PlayerService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        val player = (application as WatchLinkApp).player
        when (intent?.action) {
            "previous" -> player.previous()
            "toggle" -> if (player.playing) player.pause() else player.resume()
            "next" -> player.next()
            "close" -> player.close()
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("music", getString(R.string.music_channel), NotificationManager.IMPORTANCE_LOW))
        fun act(name: String, label: Int, icon: Int) = Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, icon), getString(label),
            PendingIntent.getService(this, name.hashCode(), Intent(this, PlayerService::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE)).build()
        val song = player.song
        val n = Notification.Builder(this, "music").setSmallIcon(android.R.drawable.ic_media_play).setContentTitle(song?.title ?: getString(R.string.app_name)).setContentText(song?.artist)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .setDeleteIntent(PendingIntent.getService(this, 7, Intent(this, PlayerService::class.java).setAction("close"), PendingIntent.FLAG_IMMUTABLE))
            .addAction(act("previous", R.string.previous_song, android.R.drawable.ic_media_previous))
            .addAction(act("toggle", if (player.playing) R.string.pause else R.string.play, if (player.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play))
            .addAction(act("next", R.string.next_song, android.R.drawable.ic_media_next))
            .setStyle(Notification.MediaStyle().setMediaSession(player.session?.sessionToken).setShowActionsInCompactView(0, 1, 2)).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(2, n)
        if (song == null) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf() }
        else if (!player.playing) stopForeground(STOP_FOREGROUND_DETACH)
        return START_NOT_STICKY
    }

    override fun onDestroy() { if ((application as WatchLinkApp).player.song == null) stopForeground(STOP_FOREGROUND_REMOVE); super.onDestroy() }
}
