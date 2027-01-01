package bb.geo.net.app

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.*
import android.widget.*

class PlayerActivity : Activity() {
  lateinit var video: VideoView
  lateinit var sub: TextView
  var pos = 0
  var source = ""
  var player: android.media.MediaPlayer? = null
  var cues = listOf<Triple<Int, Int, String>>()
  lateinit var caption: TextView
  val tick = object : Runnable {
    override fun run() {
      if (::video.isInitialized && video.isPlaying) {
        val c = video.currentPosition
        val d = video.duration
        caption.text = cues.firstOrNull { c in it.first..it.second }?.third ?: ""
        sub.text = "%d:%02d / %d:%02d".format(c / 60000, (c / 1000) % 60, d / 60000, (d / 1000) % 60)
      }
      sub.postDelayed(this, 500)
    }
  }

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    val box = FrameLayout(this).apply { setBackgroundColor(0xFF000000.toInt()) }
    video = VideoView(this)
    box.addView(video, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
    setContentView(box)
    mediaControls(box, video, 220)

    sub = TextView(this).apply {
      textSize = 18f; setTextColor(-1); gravity = Gravity.CENTER
      setShadowLayer(6f, 0f, 0f, -16777216)
    }
    box.addView(sub, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = 160 })

    caption = TextView(this).apply {
      textSize = 18f; setTextColor(-1); gravity = Gravity.CENTER; setShadowLayer(6f, 0f, 0f, -16777216)
    }
    box.addView(caption, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = 260 })

    val topBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    fun tbtn(t: String, a: () -> Unit) = Button(this).apply {
      text = t; withIcon(t); setOnClickListener { a() }
    }
    topBar.addView(tbtn("CC") {
      pos = video.currentPosition
      video.pause()
      startActivityForResult(
        Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 1
      )
    })
    topBar.addView(tbtn("<<") { video.seekTo((video.currentPosition - 10000).coerceAtLeast(0)) })
    topBar.addView(tbtn(">>") { video.seekTo(video.currentPosition + 10000) })
    topBar.addView(tbtn("PiP") {
      try { enterPictureInPictureMode(PictureInPictureParams.Builder().build()) } catch (_: Exception) {}
    })
    topBar.addView(tbtn("More") {
      val names = arrayOf("Loop on", "Loop off", "Mute", "Unmute", "Rotate", "Sleep in 30 min")
      android.app.AlertDialog.Builder(this).setItems(names) { _, w ->
        try {
          when (w) {
            0 -> player?.isLooping = true
            1 -> player?.isLooping = false
            2 -> player?.setVolume(0f, 0f)
            3 -> player?.setVolume(1f, 1f)
            4 -> requestedOrientation = if (resources.configuration.orientation == 1) 0 else 1
            5 -> video.postDelayed({ video.pause() }, 30 * 60000L)
          }
        } catch (_: IllegalStateException) {}
      }.showBottom()
    })
    topBar.addView(tbtn("Lock") {
      val shield = FrameLayout(this).apply { isClickable = true }
      shield.addView(tbtn("Unlock") { box.removeView(shield) }, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL))
      box.addView(shield, FrameLayout.LayoutParams(-1, -1))
    })
    val speed = tbtn("Speed") {}
    speed.setOnClickListener {
      val v = floatArrayOf(0.5f, 1f, 1.25f, 1.5f, 2f)
      android.widget.PopupMenu(this, speed).apply {
        v.forEachIndexed { i, x -> menu.add(0, i, i, "${x}x") }
        setOnMenuItemClickListener { m ->
          player?.let { try { it.playbackParams = it.playbackParams.setSpeed(v[m.itemId]) } catch (_: Exception) {} }
          true
        }
      }.showIcons(this)
    }
    topBar.addView(speed)
    topBar.addView(tbtn("Download") { downloadPlaying() })
    topBar.addView(tbtn("Loop") {
      player?.let { it.isLooping = !it.isLooping; toast(if (it.isLooping) "Loop on" else "Loop off") }
    })
    var muted = false
    topBar.addView(tbtn("Mute") { muted = !muted; val v = if (muted) 0f else 1f; player?.setVolume(v, v) })
    val rotate = tbtn("Rotation") {}
    rotate.setOnClickListener {
      val modes = listOf("Auto" to -1, "Sensor" to 10, "Portrait" to 7, "Landscape" to 6)
      android.widget.PopupMenu(this, rotate).apply {
        modes.forEachIndexed { i, m -> menu.add(0, i, i, m.first) }
        setOnMenuItemClickListener { requestedOrientation = modes[it.itemId].second; true }
      }.showIcons(this)
    }
    topBar.addView(rotate)
    val extra = tbtn("More") {}
    extra.setOnClickListener {
      android.widget.PopupMenu(this, extra).apply {
        listOf("Restart video", "Zoom on/off", "Sleep in 15 min", "Sleep in 30 min", "Sleep in 60 min")
          .forEachIndexed { i, n -> menu.add(0, i, i, n) }
        setOnMenuItemClickListener {
          when (it.itemId) {
            0 -> video.seekTo(0)
            1 -> { val z = if (video.scaleX > 1f) 1f else 1.33f; video.scaleX = z; video.scaleY = z }
            else -> {
              val min = intArrayOf(15, 30, 60)[it.itemId - 2]
              video.postDelayed({ video.pause() }, min * 60_000L); toast("Pauses in $min min")
            }
          }
          true
        }
      }.showIcons(this)
    }
    topBar.addView(extra)
    box.addView(HorizontalScrollView(this).apply { addView(topBar) }, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END))

    sub.post(tick)
    val controls = MediaController(this).apply { setAnchorView(box) }
    video.setMediaController(controls)

    val audio = getSystemService(android.media.AudioManager::class.java)
    var moved = 0f
    val g = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
      override fun onDown(e: MotionEvent) = true
      override fun onSingleTapConfirmed(e: MotionEvent): Boolean { controls.show(); return true }
      override fun onDoubleTap(e: MotionEvent): Boolean {
        video.seekTo(video.currentPosition + if (e.x > box.width / 2) 10000 else -10000)
        return true
      }
      override fun onScroll(a: MotionEvent?, b: MotionEvent, x: Float, y: Float): Boolean {
        moved += y
        if (kotlin.math.abs(moved) < 40) return true
        val up = moved > 0; moved = 0f
        if (b.x > box.width / 2)
          audio.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, if (up) 1 else -1, 1)
        else window.attributes = window.attributes.apply {
          screenBrightness = ((if (screenBrightness < 0) 0.5f else screenBrightness) + if (up) 0.05f else -0.05f)
            .coerceIn(0.05f, 1f)
        }
        return true
      }
    })
    box.setOnTouchListener { _, e -> g.onTouchEvent(e) }
    video.setOnTouchListener { _, e -> g.onTouchEvent(e) }

    val url = intent.getStringExtra("url") ?: return finish()
    source = url
    video.setVideoURI(Uri.parse(url))
    video.setOnPreparedListener {
      player = it; video.seekTo(pos); video.start()
      if (requestedOrientation == -1 && it.videoWidth > 0) requestedOrientation = if (it.videoWidth > it.videoHeight) 6 else 7
    }
    video.setOnErrorListener { _, _, _ -> toast("Playback error"); true }
  }

  override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has) immersive(true) }

  override fun onActivityResult(q: Int, res: Int, d: Intent?) {
    super.onActivityResult(q, res, d)
    if (q == 1 && res == RESULT_OK && d?.data != null) {
      try {
        val text = contentResolver.openInputStream(d.data!!)!!.bufferedReader().readText().replace("\r", "")
        val re = Regex("(\\d+):(\\d+):(\\d+)[,.](\\d+) --> (\\d+):(\\d+):(\\d+)[,.](\\d+)[^\n]*\n([\\s\\S]*?)(?=\n\n|$)")
        cues = re.findAll(text).map { m ->
          fun at(o: Int) = m.groupValues.subList(o, o + 4).map { it.toInt() }.let { (h, mi, s, ms) -> ((h * 60 + mi) * 60 + s) * 1000 + ms }
          Triple(at(1), at(5), m.groupValues[9])
        }.toList()
        toast("${cues.size} subtitle lines")
      } catch (e: Exception) { toast("Could not read subtitles") }
      video.seekTo(pos)
      video.start()
    }
  }

  fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

  override fun onUserLeaveHint() {
    if (::video.isInitialized && video.isPlaying) {
      try { enterPictureInPictureMode(PictureInPictureParams.Builder().build()) } catch (_: Exception) {}
    }
  }

  override fun onStart() {
    super.onStart()
    val audio = Media.audio ?: return
    try { pos = audio.currentPosition; video.seekTo(pos); if (Media.playing) video.start() } catch (_: Exception) {}
    Media.release()
    Media.end(applicationContext)
  }

  override fun onStop() {
    super.onStop()
    if (!::video.isInitialized) return
    val on = video.isPlaying
    pos = video.currentPosition
    video.pause()
    val background = getSharedPreferences("geo", 0).getBoolean("bg_play", true)
    if (on && !isFinishing && background && source.isNotEmpty()) Media.startAudio(applicationContext, source, pos)
  }

  override fun onDestroy() {
    sub.removeCallbacks(tick)
    super.onDestroy()
  }
}
