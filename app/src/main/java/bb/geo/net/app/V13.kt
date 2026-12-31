package bb.geo.net.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.*

/** Full screen under the notch, system bars hidden. */
@Suppress("DEPRECATION")
fun Activity.immersive(on: Boolean) {
  window.attributes = window.attributes.apply {
    layoutInDisplayCutoutMode = if (on) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
      else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
  }
  window.decorView.systemUiVisibility = if (!on) View.SYSTEM_UI_FLAG_VISIBLE else
    View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
}

fun MainActivity.scriptStore() {
  val addons = listOf("uBlock Origin" to "ublock-origin", "Dark Reader" to "darkreader", "SponsorBlock" to "sponsorblock",
    "Privacy Badger" to "privacy-badger17", "ClearURLs" to "clearurls", "Violentmonkey" to "violentmonkey",
    "Return YouTube Dislikes" to "return-youtube-dislikes", "Decentraleyes" to "decentraleyes",
    "I don't care about cookies" to "i-dont-care-about-cookies", "Background video play" to "video-background-play-fix")
  val scripts = listOf(
    "Dark page" to "document.documentElement.style.filter='invert(1) hue-rotate(180deg)'",
    "Enable zoom" to "document.querySelector('meta[name=viewport]')?.setAttribute('content','width=device-width,initial-scale=1,user-scalable=yes')",
    "Enable text copy" to "document.querySelectorAll('*').forEach(e=>e.style.userSelect='text')",
    "Video speed 2x" to "document.querySelectorAll('video').forEach(v=>v.playbackRate=2)",
    "Hide images" to "document.querySelectorAll('img').forEach(e=>e.style.display='none')",
    "Scroll to bottom" to "window.scrollTo(0,document.body.scrollHeight)")
  list("Scripts and extensions", addons.map { "Extension: ${it.first}" } + scripts.map { "Script: ${it.first}" }) { i ->
    if (i < addons.size) install("https://addons.mozilla.org/firefox/downloads/latest/${addons[i].second}/latest.xpi")
    else {
      val s = scripts[i - addons.size]
      val all = loadScripts()
      all.removeAll { it.first == s.first }; all.add(s); saveScripts(all)
      toast("Added to Scripts: ${s.first}")
    }
  }
}

class DownloadsActivity : Activity() {
  private val cats = listOf("All", "Video", "Audio", "Images", "Documents", "Apps", "Other")
  private var cat = "All"
  private lateinit var box: LinearLayout
  private val handler = Handler(Looper.getMainLooper())
  private var shown = ""
  private val tick = object : Runnable {
    override fun run() { draw(); handler.postDelayed(this, 1000) }
  }

  private fun category(j: Job): String {
    val ext = j.name.substringAfterLast('.', "").lowercase()
    return when {
      j.mime.startsWith("video/") || ext in setOf("mp4", "mkv", "webm") -> "Video"
      j.mime.startsWith("audio/") || ext in setOf("mp3", "m4a", "ogg") -> "Audio"
      j.mime.startsWith("image/") || ext in setOf("jpg", "png", "webp", "gif") -> "Images"
      ext == "apk" -> "Apps"
      ext in setOf("pdf", "doc", "docx", "txt", "xlsx", "zip") -> "Documents"
      else -> "Other"
    }
  }

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; setBackgroundColor(Color.BLACK) }
    val chips = LinearLayout(this)
    cats.forEach { c -> chips.addView(Button(this).apply { text = c; setOnClickListener { cat = c; shown = ""; draw() } }) }
    root.addView(HorizontalScrollView(this).apply { addView(chips) })
    box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 8, 24, 24) }
    root.addView(ScrollView(this).apply { addView(box) })
    setContentView(root)
  }

  override fun onResume() { super.onResume(); handler.post(tick) }
  override fun onPause() { handler.removeCallbacks(tick); super.onPause() }

  private fun size(b: Long) = if (b >= 1048576) "%.1f MB".format(b / 1048576.0) else "${b / 1024} KB"

  private fun line(j: Job): String {
    val total = if (j.size > 0) size(j.size) else "unknown"
    val head = "${j.name}\n${category(j)} · ${j.state}"
    return if (j.state == "done") "$head · ${size(j.done)}"
    else if (j.state == "running" && j.info.isNotEmpty()) "$head\n${j.info}"
    else "$head\n${size(j.done)} / $total"
  }

  private fun draw() {
    val items = jobs.filter { cat == "All" || category(it) == cat }
    val labels = items.map { line(it) }
    val key = cat + items.indices.joinToString { labels[it] + items[it].percent }
    if (key == shown) return
    shown = key
    box.removeAllViews()
    if (items.isEmpty()) box.addView(TextView(this).apply { text = "No downloads"; setTextColor(Color.WHITE) })
    items.forEachIndexed { i, j ->
      val card = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(32, 28, 32, 28)
        background = glassDrawable(32f); setOnClickListener { details(j) }
      }
      card.addView(TextView(this).apply { text = labels[i]; setTextColor(Color.WHITE); textSize = 14f })
      if (j.state != "done") card.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100; progress = j.percent.toInt(); isIndeterminate = j.size <= 0 && j.state == "running"
      }, LinearLayout.LayoutParams(-1, -2))
      box.addView(card, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 8, 0, 8) })
    }
  }

  private fun details(j: Job) {
    val main = MainActivity.instance
    val saved = j.uri
    val d = AlertDialog.Builder(this).setTitle(j.name).setMessage(
      "State: ${j.state}\nCategory: ${category(j)}\nType: ${j.mime}\nDownloaded: ${j.done / 1024} KB\n" +
      "Total: ${if (j.size > 0) "${j.size / 1024} KB" else "unknown"}\nStarted: ${stamp(j.started)}\nFinished: ${stamp(j.finished)}\nURL: ${j.url}")
      .setPositiveButton(if (saved != null) "Open" else if (j.state == "running") "Pause" else "Resume") { _, _ ->
        if (saved != null) send(Intent(Intent.ACTION_VIEW).setDataAndType(saved, j.mime))
        else if (main != null) {
          if (j.state == "running") j.state = "paused" else j.start(main)
          Downloads.save(main)
        }
      }
      .setNeutralButton("Remove") { _, _ ->
        if (j.state != "done") { j.state = "cancelled"; if (!j.busy) j.temp(this).delete() }
        jobs.remove(j); main?.let { Downloads.save(it) }; shown = ""; draw()
      }
      .setNegativeButton(if (saved != null) "Share" else "Close") { _, _ ->
        if (saved != null) send(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(j.mime)
          .putExtra(Intent.EXTRA_STREAM, saved).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share"))
      }.create()
    d.show()
  }

  private fun send(i: Intent) {
    try { startActivity(i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }
    catch (_: Exception) { Toast.makeText(this, "No app can open this", Toast.LENGTH_SHORT).show() }
  }
}
