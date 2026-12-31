package bb.geo.net.app

import android.app.*
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.IBinder

/** State shared by web media, the built-in player and the notification. */
object Media {
  var title = "GEO-NET"
  var playing = false
  var play: () -> Unit = {}
  var pause: () -> Unit = {}
  var stop: () -> Unit = {}
  var audio: MediaPlayer? = null

  fun update(c: Context) {
    try { c.startForegroundService(Intent(c, MediaService::class.java)) } catch (_: Exception) {}
  }

  fun end(c: Context) {
    playing = false
    c.stopService(Intent(c, MediaService::class.java))
  }

  /** Continue the built-in player's sound after its screen is hidden. */
  fun startAudio(c: Context, url: String, pos: Int) {
    release()
    val p = MediaPlayer()
    try {
      p.setWakeMode(c.applicationContext, android.os.PowerManager.PARTIAL_WAKE_LOCK)
      p.setDataSource(c.applicationContext, Uri.parse(url))
      p.setOnPreparedListener { it.seekTo(pos); if (playing) it.start() }
      p.setOnCompletionListener { end(c.applicationContext) }
      p.prepareAsync()
    } catch (_: Exception) { p.release(); return }
    audio = p
    title = Uri.parse(url).lastPathSegment ?: "Media"
    playing = true
    play = { p.start() }
    pause = { p.pause() }
    stop = { release() }
    update(c)
  }

  fun release() {
    audio?.release()
    audio = null
  }
}

class MediaService : Service() {
  private lateinit var session: MediaSession

  override fun onBind(i: Intent?): IBinder? = null

  override fun onCreate() {
    super.onCreate()
    getSystemService(NotificationManager::class.java).createNotificationChannel(
      NotificationChannel("media", "Media playback", NotificationManager.IMPORTANCE_LOW))
    session = MediaSession(this, "geo")
    session.setCallback(object : MediaSession.Callback() {
      override fun onPlay() = act("play")
      override fun onPause() = act("pause")
      override fun onStop() = act("stop")
    })
    session.isActive = true
  }

  private fun act(a: String) {
    when (a) {
      "play" -> { Media.playing = true; Media.play() }
      "pause" -> { Media.playing = false; Media.pause() }
      "stop" -> { Media.stop(); Media.playing = false; stopSelf(); return }
    }
    show()
  }

  private fun button(a: String, icon: Int): Notification.Action {
    val pi = PendingIntent.getService(this, a.hashCode(),
      Intent(this, MediaService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)
    return Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, icon), a, pi).build()
  }

  private fun show() {
    session.setPlaybackState(PlaybackState.Builder()
      .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_STOP)
      .setState(if (Media.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
        PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f).build())
    val open = PendingIntent.getActivity(this, 0,
      packageManager.getLaunchIntentForPackage(packageName), PendingIntent.FLAG_IMMUTABLE)
    val n = Notification.Builder(this, "media")
      .setSmallIcon(android.R.drawable.ic_media_play)
      .setContentTitle(Media.title).setContentText("GEO-NET")
      .setContentIntent(open).setOngoing(Media.playing)
      .addAction(if (Media.playing) button("pause", android.R.drawable.ic_media_pause)
        else button("play", android.R.drawable.ic_media_play))
      .addAction(button("stop", android.R.drawable.ic_menu_close_clear_cancel))
      .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0, 1))
      .build()
    startForeground(77, n)
  }

  override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
    show()
    i?.action?.let { act(it) }
    return START_NOT_STICKY
  }

  override fun onDestroy() {
    session.release()
    super.onDestroy()
  }
}
