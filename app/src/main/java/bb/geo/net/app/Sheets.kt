package bb.geo.net.app

import android.app.Dialog
import android.content.*
import android.content.ClipboardManager
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.text.*
import android.view.*
import android.widget.*

var bottomRow: View? = null

/** A scrolling panel that sits above the bottom bar and leaves the top bar free. */
fun MainActivity.sheet(title: String, fill: (LinearLayout, Dialog) -> Unit) {
  val d = Dialog(this)
  val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 16, 24, 16) }
  col.addView(line(title) {}.apply { setTextColor(neon); textSize = 17f })
  fill(col, d)
  val max = resources.displayMetrics.heightPixels / 2
  val scroll = object : ScrollView(this) {
    override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(max, View.MeasureSpec.AT_MOST))
  }
  scroll.setBackgroundColor(Color.parseColor("#101820")); scroll.addView(col)
  d.requestWindowFeature(Window.FEATURE_NO_TITLE); d.setContentView(scroll); d.show()
  d.window?.apply {
    setLayout(-1, -2); setGravity(Gravity.BOTTOM)
    attributes = attributes.apply { y = bottomRow?.height ?: 0 }
  }
}

fun MainActivity.line(t: String, tap: () -> Unit) = TextView(this).apply {
  text = t; textSize = 14f; setTextColor(Color.WHITE); setPadding(16, 22, 16, 22); setOnClickListener { tap() }
}

fun MainActivity.historySheet(back: Boolean) {
  val h = tab.hist ?: return toast("No history")
  val range = if (back) (h.currentIndex - 1 downTo 0).toList() else (h.currentIndex + 1 until h.size).toList()
  if (range.isEmpty()) return toast("No history")
  sheet(if (back) "Back to" else "Forward to") { col, d ->
    range.forEach { i -> val row = line("${h[i].title.ifEmpty { titleOf(h[i].uri) ?: "Page" }}\n${h[i].uri.take(60)}") { d.dismiss(); tab.s.gotoHistoryIndex(i) }
      siteIcon(row, h[i].uri)
      col.addView(row) }
  }
}

fun MainActivity.mediaSheet() {
  val files = foundFiles.toList()
  sheet("Detected media and files (${files.size})") { col, d ->
    col.addView(line("\u21bb Refresh") { d.dismiss(); mediaSheet() })
    col.addView(line("Add bookmark") { d.dismiss(); saveDialog("marks") })
    if (files.isEmpty()) col.addView(line("Nothing detected. Play the media, then open this again.") {})
    // Rebuild the list when new media is detected.
    col.postDelayed(object : Runnable {
      override fun run() {
        if (!d.isShowing) return
        if (foundFiles.size != files.size) { d.dismiss(); mediaSheet() } else col.postDelayed(this, 1500)
      }
    }, 1500)
    val dp = resources.displayMetrics.density
    val high = ((resources.displayMetrics.widthPixels - 80) * 9 / 16)
    files.asReversed().forEach { f ->
      val name = Uri.parse(f.url).lastPathSegment ?: f.url
      val ext = name.substringAfterLast('.', "").take(5).uppercase().ifEmpty { "-" }
      val info = "${f.kind.replaceFirstChar { it.uppercase() }} | $ext"
      var size = "size unknown"
      val card = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; background = glassDrawable(28f); setPadding(16, 16, 16, 8)
      }
      val picture = ImageView(this).apply {
        setBackgroundColor(Color.BLACK); scaleType = ImageView.ScaleType.CENTER
        setImageResource(if (f.kind == "stream") R.drawable.ic_sniffer else R.drawable.ic_download)
      }
      val text = line(info) {}
      val buttons = LinearLayout(this)
      fun button(label: String, icon: Int, tap: () -> Unit) = buttons.addView(
        line(label, tap).apply { textSize = 12f; gravity = Gravity.CENTER; setIcon(icon) }, LinearLayout.LayoutParams(0, -2, 1f))
      button("Open Online", R.drawable.ic_lock) { d.dismiss(); newTab(f.url, true) }
      if (f.kind == "stream" && ".mpd" !in f.url.lowercase())
        button("Download", R.drawable.ic_download) { d.dismiss(); hlsDownload(f.url) }
      if (f.kind != "stream") {
        button("Download", R.drawable.ic_download) { managed(f.url, boost = false) }
        button("Boost", R.drawable.ic_x_rocket) { managed(f.url, boost = true) }
      }
      button("Copy", R.drawable.ic_copy) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("url", f.url))
        toast("Copied")
      }
      card.addView(picture, LinearLayout.LayoutParams(-1, high))
      card.addView(text); card.addView(buttons)
      col.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = (10 * dp).toInt() })
      // Private tabs make no extra requests for previews or sizes.
      if (!tab.private) iconPool.execute {
        val n = runCatching {
          val c = java.net.URL(f.url).openConnection() as java.net.HttpURLConnection
          c.requestMethod = "HEAD"; c.connectTimeout = 4000; c.readTimeout = 4000
          c.contentLengthLong.also { c.disconnect() }
        }.getOrDefault(-1L)
        if (n >= 0) size = android.text.format.Formatter.formatFileSize(this, n)
        runOnUiThread { text.text = "$info | $size" }
        val kind = f.kind.lowercase()
        val preview = runCatching {
          if ("image" in kind && n in 0..8_000_000L)
            java.net.URL(f.url).openStream().use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 }) }
          else if ("video" in kind) android.media.MediaMetadataRetriever().let { m ->
            try { m.setDataSource(f.url, HashMap<String, String>()); m.getFrameAtTime(1_000_000L) } finally { m.release() }
          } else null
        }.getOrNull()
        if (preview != null) runOnUiThread { picture.scaleType = ImageView.ScaleType.CENTER_CROP; picture.setImageBitmap(preview) }
      }
    }
  }
}

/** Adds to bookmarks ("marks") or shortcuts, prefilled from the current page. */
fun MainActivity.saveDialog(key: String, done: () -> Unit = {}) {
  val web = tab.url.startsWith("http")
  fun field(v: String, h: String) = EditText(this).apply { setText(v); hint = h; setSingleLine() }
  val title = field(if (web) tab.title else "", "Title")
  val url = field(if (web) tab.url else "", "Address")
  val box = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    if (web) addView(siteTile(tab.title, tab.url))
    addView(title); addView(url)
  }
  android.app.AlertDialog.Builder(this).setTitle(if (key == "marks") "Add bookmark" else "Add shortcut").setView(box)
    .setPositiveButton("Save") { _, _ ->
      val raw = url.text.toString().trim()
      if (raw.isNotEmpty()) {
        val u = if ("://" in raw) raw else "https://$raw"
        val t = title.text.toString().trim().ifEmpty { Uri.parse(u).host ?: u }
        if (key == "marks") { prefs.edit().putString("title_$u", t).apply(); add("marks", u) }
        else {
          val old = prefs.getString("shortcuts", null)
          if (old != null) prefs.edit().putString("shortcuts", "$old\n$t\t$u").apply()
        }
        toast("Saved"); done()
      }
    }.setNegativeButton("Cancel", null).showIcons()
}

private fun MainActivity.engine() = ENGINES.find { it.search == prefs.getString("engine", null) } ?: ENGINES[0]

private fun MainActivity.badge(letter: String) = BitmapDrawable(resources, Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).also {
  val c = Canvas(it); val p = Paint(Paint.ANTI_ALIAS_FLAG)
  p.color = neon; c.drawCircle(32f, 32f, 30f, p)
  p.color = Color.BLACK; p.textSize = 38f; p.textAlign = Paint.Align.CENTER; c.drawText(letter, 32f, 45f, p)
})

/** Left badge picks the search engine; right arrow searches. */
fun MainActivity.engineEnds(e: EditText, go: (String) -> Unit) {
  fun draw() {
    val size = (16 * resources.displayMetrics.density).toInt()
    val left = badge(engine().name.take(1)).apply { setBounds(0, 0, size, size) }
    val right = getDrawable(R.drawable.ic_x_go)!!.apply { setBounds(0, 0, size, size) }
    e.setCompoundDrawables(left, null, right, null)
  }
  draw(); e.compoundDrawablePadding = 16
  e.setOnTouchListener { _, ev ->
    val left = ev.x < e.totalPaddingLeft
    val right = ev.x > e.width - e.totalPaddingRight
    if (ev.action == MotionEvent.ACTION_UP && left) list("Search engine", ENGINES.map { it.name }) {
      prefs.edit().putString("engine", ENGINES[it].search).apply(); draw()
    }
    if (ev.action == MotionEvent.ACTION_UP && right) go(e.text.toString())
    left || right
  }
}

/** Copy, paste and live suggestions under the home search box. */
fun MainActivity.homeSearchExtras(e: EditText, go: (String) -> Unit): View {
  val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
  val clip = getSystemService(ClipboardManager::class.java)
  val buttons = LinearLayout(this)
  buttons.addView(line("Copy") { clip.setPrimaryClip(ClipData.newPlainText("text", e.text)) }.apply { setIcon(R.drawable.ic_copy) })
  buttons.addView(line("Paste") { e.setText(clip.primaryClip?.getItemAt(0)?.coerceToText(this)); e.setSelection(e.length()) }
    .apply { setIcon(R.drawable.ic_x_paste) })
  val found = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
  box.addView(buttons); box.addView(found)
  e.addTextChangedListener(object : TextWatcher {
    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    override fun afterTextChanged(s: Editable?) {
      val q = s.toString().trim()
      found.removeAllViews()
      if (q.length < 2 || "://" in q || tab.private) return
      val url = "https://" + engine().suggest + Uri.encode(q)
      Thread {
        val words = runCatching {
          val c = java.net.URL(url).openConnection(); c.connectTimeout = 2000; c.readTimeout = 2000
          parseSuggestions(c.getInputStream().bufferedReader().use { it.readText() })
        }.getOrDefault(emptyList())
        runOnUiThread {
          if (e.text.toString().trim() != q) return@runOnUiThread
          found.removeAllViews()
          words.take(6).forEach { w -> found.addView(line(w) { go(w) }) }
        }
      }.start()
    }
  })
  return box
}
