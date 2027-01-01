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

class DownloadsActivity : Activity() {
  private val cats = listOf("All", "Video", "Audio", "Images", "HTML", "PDF", "Text", "Documents", "Apps", "Other")
  private var cat = "All"
  private lateinit var box: LinearLayout
  private val handler = Handler(Looper.getMainLooper())
  private var shown = ""
  private val tick = object : Runnable {
    override fun run() { draw(); handler.postDelayed(this, 1000) }
  }

  private fun category(j: Job): String {
    return when (fileKind(j.name, j.mime)) {
      "video" -> "Video"; "audio" -> "Audio"; "image" -> "Images"; "html" -> "HTML"; "pdf" -> "PDF"
      "txt" -> "Text"; "apk" -> "Apps"; "doc", "zip" -> "Documents"; else -> "Other"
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
        background = glassDrawable(32f); setOnClickListener { openMenu(j) }
      }
      val side = (56 * resources.displayMetrics.density).toInt()
      val row = LinearLayout(this).apply { gravity = android.view.Gravity.CENTER_VERTICAL }
      row.addView(ImageView(this).apply { thumb(context, j.uri, fileKind(j.name, j.mime)) }, LinearLayout.LayoutParams(side, side))
      row.addView(TextView(this).apply { text = labels[i]; setTextColor(Color.WHITE); textSize = 14f; setPadding(24, 0, 0, 0)
        if (j.boost) setCompoundDrawablesWithIntrinsicBounds(0, 0, R.drawable.ic_x_rocket, 0) },
        LinearLayout.LayoutParams(0, -2, 1f))
      card.addView(row)
      if (j.state != "done") card.addView(ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100; progress = j.percent.toInt(); isIndeterminate = j.size <= 0 && j.state == "running"
        if (j.boost) {
          // Colours rotate with time while boosting.
          val all = intArrayOf(0xFF2F8CFF.toInt(), 0xFF00E5A0.toInt(), 0xFFFFC400.toInt(), 0xFFFF4D8D.toInt())
          val turn = (System.currentTimeMillis() / 1000 % all.size).toInt()
          val colors = IntArray(all.size) { all[(it + turn) % all.size] }
          progressDrawable = android.graphics.drawable.LayerDrawable(arrayOf(
            android.graphics.drawable.ColorDrawable(0x33FFFFFF),
            android.graphics.drawable.ClipDrawable(android.graphics.drawable.GradientDrawable(
              android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, colors), android.view.Gravity.START, 1)))
            .apply { setId(0, android.R.id.background); setId(1, android.R.id.progress) }
        }
      }, LinearLayout.LayoutParams(-1, -2))
      box.addView(card, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 8, 0, 8) })
    }
  }

  private fun openMenu(j: Job) {
    val uri = j.uri
    if (uri == null) {
      AlertDialog.Builder(this).setTitle(j.name).setItems(arrayOf("Details", "Remove")) { _, i ->
        if (i == 0) details(j) else remove(j)
      }.show()
      return
    }
    val kind = fileKind(j.name, j.mime)
    val names = mutableListOf("Open with device app", "Share", "Details", "Remove")
    if (kind in setOf("video", "audio", "image", "html", "txt", "pdf")) names.add(0, "Open in built-in viewer")
    val type = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(j.name.substringAfterLast('.').lowercase()) ?: j.mime
    AlertDialog.Builder(this).setTitle(j.name).setItems(names.toTypedArray()) { _, i ->
      when (names[i]) {
        "Open in built-in viewer" -> startActivity(Intent(this, ViewerActivity::class.java).setData(uri)
          .putExtra("kind", kind).putExtra("name", j.name))
        "Open with device app" -> send(Intent.createChooser(Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)
          .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Open with"))
        "Share" -> send(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
          .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share"))
        "Details" -> details(j)
        else -> remove(j)
      }
    }.show()
  }

  private fun remove(j: Job) {
    if (j.state != "done") { j.state = "cancelled"; if (!j.busy) j.temp(this).delete() }
    jobs.remove(j); MainActivity.instance?.let { Downloads.save(it) }; shown = ""; draw()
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
