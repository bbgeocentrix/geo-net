package bb.geo.net.app

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaPlayer
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.IBinder

/** State shared by web media, the built-in player and the notification. */
object Media {
  var title = "GEO-NET"
  var artist = "GEO-NET"
  var playing = false
  var artwork: Bitmap? = null
  var play: () -> Unit = {}
  var pause: () -> Unit = {}
  var stop: () -> Unit = {}
  var next: () -> Unit = {}
  var prev: () -> Unit = {}
  var seekForward: () -> Unit = {}
  var seekBack: () -> Unit = {}
  var audio: MediaPlayer? = null

  fun update(c: Context) {
    try { c.startForegroundService(Intent(c, MediaService::class.java)) } catch (_: Exception) {}
  }

  fun end(c: Context) {
    playing = false
    artwork = null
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
    artist = "GEO-NET"
    playing = true
    play = { p.start() }
    pause = { p.pause() }
    stop = { release() }
    seekForward = { try { p.seekTo((p.currentPosition + 15000).coerceAtMost(p.duration)) } catch (_: Exception) {} }
    seekBack = { try { p.seekTo((p.currentPosition - 10000).coerceAtLeast(0)) } catch (_: Exception) {} }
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
      override fun onSkipToNext() = act("next")
      override fun onSkipToPrevious() = act("prev")
      override fun onFastForward() = act("ff")
      override fun onRewind() = act("rw")
      override fun onCustomAction(action: String, extras: android.os.Bundle?) = act(action)
    })
    session.isActive = true
  }

  private fun act(a: String) {
    when (a) {
      "play" -> { Media.playing = true; Media.play() }
      "pause" -> { Media.playing = false; Media.pause() }
      "stop" -> { Media.stop(); Media.playing = false; stopSelf(); return }
      "next" -> Media.next()
      "prev" -> Media.prev()
      "ff" -> Media.seekForward()
      "rw" -> Media.seekBack()
    }
    show()
  }

  private fun button(a: String, icon: Int, label: String = a): Notification.Action {
    val pi = PendingIntent.getService(this, a.hashCode(),
      Intent(this, MediaService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)
    return Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, icon), label, pi).build()
  }

  private fun show() {
    session.setPlaybackState(PlaybackState.Builder()
      .setActions(
        PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_STOP or
        PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
        PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND)
      .setState(if (Media.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
        PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f)
      // Android 13+ draws its buttons from these, not from the notification actions.
      .addCustomAction("rw", "Back 10s", android.R.drawable.ic_media_rew)
      .addCustomAction("ff", "Fwd 15s", android.R.drawable.ic_media_ff)
      .addCustomAction("stop", "Stop", android.R.drawable.ic_menu_close_clear_cancel)
      .build())
    session.setMetadata(android.media.MediaMetadata.Builder()
      .putString(android.media.MediaMetadata.METADATA_KEY_TITLE, Media.title)
      .putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, Media.artist)
      .putBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART, Media.artwork)
      .build())
    val open = PendingIntent.getActivity(this, 0,
      packageManager.getLaunchIntentForPackage(packageName), PendingIntent.FLAG_IMMUTABLE)
    val builder = Notification.Builder(this, "media")
      .setSmallIcon(android.R.drawable.ic_media_play)
      .setContentTitle(Media.title)
      .setContentText(Media.artist)
      .setContentIntent(open)
      .setVisibility(Notification.VISIBILITY_PUBLIC)
      .setOngoing(Media.playing)
      .addAction(button("rw", android.R.drawable.ic_media_rew, "Back 10s"))
      .addAction(if (Media.playing) button("pause", android.R.drawable.ic_media_pause, "Pause")
        else button("play", android.R.drawable.ic_media_play, "Play"))
      .addAction(button("ff", android.R.drawable.ic_media_ff, "Fwd 15s"))
      .addAction(button("stop", android.R.drawable.ic_menu_close_clear_cancel, "Stop"))
      .setStyle(Notification.MediaStyle()
        .setMediaSession(session.sessionToken)
        .setShowActionsInCompactView(0, 1, 2))
    Media.artwork?.let { builder.setLargeIcon(it) }
    startForeground(77, builder.build())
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
