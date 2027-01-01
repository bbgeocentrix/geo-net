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
    range.forEach { i -> col.addView(line("${h[i].title}\n${h[i].uri.take(60)}") { d.dismiss(); tab.s.gotoHistoryIndex(i) }) }
  }
}

fun MainActivity.mediaSheet() {
  val files = foundFiles.toList()
  sheet("Detected media and files (${files.size})") { col, d ->
    col.addView(line("Add bookmark") { d.dismiss(); saveDialog("marks") })
    if (files.isEmpty()) col.addView(line("Nothing detected. Play the media, then open this again.") {})
    files.forEach { f ->
      val name = Uri.parse(f.url).lastPathSegment ?: f.url
      val info = "${f.kind} | ${Uri.parse(f.url).host}"
      var size = "size unknown"
      val row = line("$name\n$info | checking size") {
        val items = mutableListOf("Private preview (no download)", "Open in new tab", "Copy link", "Info")
        if (f.kind != "stream") items.add("Download")
        list(name, items) { i ->
          when (items[i]) {
            "Private preview (no download)" -> { d.dismiss(); newTab(f.url, true) }
            "Open in new tab" -> { d.dismiss(); newTab(f.url) }
            "Copy link" -> getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("url", f.url))
            "Info" -> list("$info | $size", listOf(f.url)) {}
            else -> managed(f.url)
          }
        }
      }
      row.setIcon(if (f.kind == "stream") R.drawable.ic_sniffer else R.drawable.ic_download)
      col.addView(row)
      // No size probe in private tabs, so nothing extra is requested there.
      if (!tab.private) Thread {
        val n = runCatching {
          val c = java.net.URL(f.url).openConnection() as java.net.HttpURLConnection
          c.requestMethod = "HEAD"; c.connectTimeout = 4000; c.readTimeout = 4000
          c.contentLengthLong.also { c.disconnect() }
        }.getOrDefault(-1L)
        if (n >= 0) size = android.text.format.Formatter.formatFileSize(this, n)
        runOnUiThread { row.text = "$name\n$info | $size" }
      }.start()
      else row.text = "$name\n$info"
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
  fun draw() = e.setCompoundDrawablesWithIntrinsicBounds(badge(engine().name.take(1)), null, getDrawable(R.drawable.ic_x_go), null)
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
