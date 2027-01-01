package bb.geo.net.app

import android.app.Activity
import android.content.pm.ActivityInfo
import android.media.MediaPlayer
import android.view.Gravity
import android.widget.*

/** Skip, play/pause, speed, loop, mute and rotate buttons for any VideoView. */
fun Activity.mediaControls(root: FrameLayout, v: VideoView, top: Int = 40) {
  var player: MediaPlayer? = null
  var speed = 1f
  var loop = false
  var mute = false
  v.setOnInfoListener { p, _, _ -> player = p; false }
  v.setOnCompletionListener { if (loop) v.start() }
  val row = LinearLayout(this)
  fun button(label: String, tap: (Button) -> Unit) = row.addView(Button(this).apply {
    text = label; isAllCaps = false; setOnClickListener { tap(this) }
  })
  fun ready(b: (MediaPlayer) -> Unit) = player?.let { runCatching { b(it) } }
    ?: Toast.makeText(this, "Not ready yet", Toast.LENGTH_SHORT).show()
  button("-10s") { v.seekTo((v.currentPosition - 10000).coerceAtLeast(0)) }
  button("Play/Pause") { if (v.isPlaying) v.pause() else v.start() }
  button("+10s") { v.seekTo(v.currentPosition + 10000) }
  button("1x") { b ->
    ready { p ->
      speed = if (speed >= 2f) 0.5f else speed + 0.25f
      p.playbackParams = p.playbackParams.setSpeed(speed); b.text = "${speed}x"
    }
  }
  button("Loop off") { b -> loop = !loop; b.text = if (loop) "Loop on" else "Loop off" }
  button("Mute") { b -> ready { p -> mute = !mute; val x = if (mute) 0f else 1f; p.setVolume(x, x); b.text = if (mute) "Unmute" else "Mute" } }
  button("Rotate") {
    requestedOrientation = if (resources.configuration.orientation == 1) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
      else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
  }
  val scroll = HorizontalScrollView(this).apply { addView(row) }
  root.addView(scroll, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = top })
}
