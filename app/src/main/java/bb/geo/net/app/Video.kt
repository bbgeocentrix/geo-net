package bb.geo.net.app

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.*
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import org.json.JSONObject
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.WebExtension

class Found(val url: String, val type: String, val page: String)
val foundVideos = mutableListOf<Found>()

fun MainActivity.videoDetector() {
  runtime.webExtensionController.ensureBuiltIn("resource://android/assets/vid/", "vid@geo.net").accept({ ext ->
    ext?.setMessageDelegate(object : WebExtension.MessageDelegate {
      override fun onMessage(nativeApp: String, message: Any, sender: WebExtension.MessageSender): GeckoResult<Any>? {
        val o = message as? JSONObject ?: return null
        val url = o.optString("url")
        if (foundVideos.none { it.url == url }) {
          if (foundVideos.isEmpty()) toast("Video found: Page menu > Play page video")
          foundVideos.add(0, Found(url, o.optString("type"), o.optString("page")))
          while (foundVideos.size > 30) foundVideos.removeAt(foundVideos.lastIndex)
        }
        return null
      }
    }, "geovideo")
  }, { toast("Video detector failed to start") })
}

fun MainActivity.playPageVideo() {
  if (foundVideos.isEmpty()) { toast("No video found yet. Start the video on the page first."); return }
  val l = foundVideos.toList()
  list("Play page video", l.map { "${it.type.substringAfter('/')} · ${Uri.parse(it.url).lastPathSegment ?: "video"}\n${Uri.parse(it.url).host}" }) {
    startActivity(Intent(this, StreamActivity::class.java)
      .putExtra("url", l[it].url).putExtra("type", l[it].type).putExtra("page", l[it].page))
  }
}

class StreamActivity : Activity() {
  private var player: ExoPlayer? = null

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_FULLSCREEN)
    val url = intent.getStringExtra("url") ?: return finish()
    val type = intent.getStringExtra("type") ?: ""
    val page = intent.getStringExtra("page") ?: ""
    val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
    if (page.startsWith("http")) http.setDefaultRequestProperties(mapOf("Referer" to page))
    // Start after 1 s of buffer instead of the default, keep up to 60 s ahead.
    val load = DefaultLoadControl.Builder().setBufferDurationsMs(15000, 60000, 1000, 2000).build()
    val p = ExoPlayer.Builder(this).setLoadControl(load)
      .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(http)).build()
    player = p
    val screen = PlayerView(this).apply { this.player = p; setShowSubtitleButton(true) }
    val box = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()); addView(screen) }
    val bar = LinearLayout(this)
    fun button(t: String, f: (Button) -> Unit) = Button(this).apply { text = t; withIcon(t); setOnClickListener { f(this) }; bar.addView(this) }
    button("Rotation ▾") { v ->
      val modes = listOf("Auto" to -1, "Sensor" to 10, "Portrait" to 7, "Landscape" to 6)
      PopupMenu(this, v).apply {
        modes.forEachIndexed { i, m -> menu.add(0, i, i, m.first) }
        setOnMenuItemClickListener { requestedOrientation = modes[it.itemId].second; true }
      }.showIcons(this)
    }
    button("Fit / Zoom") {
      screen.resizeMode = if (screen.resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT)
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
    }
    button("Download") { downloadPlaying() }
    button("PiP") { try { enterPictureInPictureMode(PictureInPictureParams.Builder().build()) } catch (_: Exception) {} }
    box.addView(bar, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END))
    setContentView(box)
    p.addListener(object : Player.Listener {
      override fun onVideoSizeChanged(size: VideoSize) {
        if (requestedOrientation == -1 && size.width > 0) requestedOrientation = if (size.width > size.height) 6 else 7
      }
      override fun onPlayerError(error: PlaybackException) {
        Toast.makeText(this@StreamActivity, "This stream can't be played here", Toast.LENGTH_LONG).show()
      }
    })
    val item = MediaItem.Builder().setUri(url)
    if (type.startsWith("application/")) item.setMimeType(type)
    p.setMediaItem(item.build()); p.prepare(); p.play()
  }

  override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has) immersive(true) }

  override fun onStop() { super.onStop(); player?.pause() }
  override fun onDestroy() { player?.release(); player = null; super.onDestroy() }
}

/** Ask before a site uses the phone's DRM to play protected video. */
fun MainActivity.drmPermission() = object : org.mozilla.geckoview.GeckoSession.PermissionDelegate {
  override fun onContentPermissionRequest(
    session: org.mozilla.geckoview.GeckoSession,
    perm: org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission
  ): GeckoResult<Int>? {
    val P = org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission.VALUE_PROMPT
    if (perm.permission != org.mozilla.geckoview.GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS)
      return GeckoResult.fromValue(P)
    val answer = GeckoResult<Int>()
    android.app.AlertDialog.Builder(this@drmPermission).setTitle("Protected video")
      .setMessage("Allow ${Uri.parse(perm.uri).host} to play DRM video?")
      .setPositiveButton("Allow") { _, _ -> answer.complete(org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW) }
      .setNegativeButton("Block") { _, _ -> answer.complete(org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY) }
      .setOnCancelListener { answer.complete(org.mozilla.geckoview.GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY) }
      .showIcons()
    return answer
  }
}
