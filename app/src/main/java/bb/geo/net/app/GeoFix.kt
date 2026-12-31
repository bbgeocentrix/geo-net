package bb.geo.net.app

import android.app.AlertDialog
import android.graphics.Bitmap
import android.webkit.MimeTypeMap
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject

const val BACK_GAP_MS = 200L

fun MainActivity.saveTabs() {
  if (tabs.isEmpty()) return
  val a = JSONArray()
  var sel = 0
  tabs.forEachIndexed { i, t ->
    if (!t.private && t.url.isNotEmpty()) {
      if (i == cur) sel = a.length()
      a.put(JSONObject().put("u", t.url).put("t", t.title).put("g", t.group).put("s", t.solo))
    }
  }
  prefs.edit().putString("saved_tabs", a.toString()).putInt("saved_cur", sel).apply()
}

/** Restored tabs stay unloaded until they are shown; revive() then loads them. */
fun MainActivity.restoreTabs(): Boolean {
  val a = runCatching { JSONArray(prefs.getString("saved_tabs", "[]")) }.getOrNull() ?: return false
  for (i in 0 until a.length()) {
    val o = a.getJSONObject(i)
    tabs.add(create(false).apply { url = o.getString("u"); title = o.optString("t"); group = o.optString("g"); solo = o.optBoolean("s") })
  }
  if (tabs.isEmpty()) return false
  show(prefs.getInt("saved_cur", 0).coerceIn(0, tabs.lastIndex))
  return true
}

fun MainActivity.exitDialog() {
  AlertDialog.Builder(this).setTitle("Exit GEO-NET?")
    .setPositiveButton("Exit") { _, _ -> saveTabs(); finishAffinity() }
    .setNegativeButton("Cancel", null).show()
}

fun MainActivity.closeAllTabs() {
  view.releaseSession()
  tabs.forEach { it.s.close() }
  tabs.clear(); cur = 0
  prefs.edit().remove("saved_tabs").apply()
  newTab()
}

fun MainActivity.engineMenu() {
  val l = listOf("Google" to "google.com/search?q=", "DuckDuckGo" to "duckduckgo.com/?q=",
    "Bing" to "bing.com/search?q=", "Yahoo" to "search.yahoo.com/search?p=",
    "Startpage" to "startpage.com/sp/search?query=", "Brave" to "search.brave.com/search?q=",
    "YouTube" to "youtube.com/results?search_query=")
  val now = prefs.getString("engine", l[0].second)
  dropdown(l.map { if (it.second == now) "✓ ${it.first}" else it.first }, lpX, lpY) {
    prefs.edit().putString("engine", l[it].second).apply()
    toast("Search: ${l[it].first}")
  }
}

fun MainActivity.tabsDialog() {
  runCatching {
    val current = tabs.getOrNull(cur)
    view.capturePixels().accept({ b ->
      if (b != null) current?.thumb = Bitmap.createScaledBitmap(b, 240, maxOf(1, 240 * b.height / b.width), true)
      showTabList()
    }, { showTabList() })
  }.onFailure { showTabList() }
}

private fun MainActivity.showTabList() {
  val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 16, 24, 16) }
  val d = AlertDialog.Builder(this).setTitle("Tabs (${tabs.size})")
    .setView(ScrollView(this).apply { addView(box) })
    .setPositiveButton("New tab") { _, _ -> newTab() }
    .setNeutralButton("Close all") { _, _ -> closeAllTabs() }
    .create()
  tabs.toList().forEach { t ->
    val row = tabItem(t, true) { d.dismiss(); showTabList() }
    row.setOnClickListener { d.dismiss(); show(tabs.indexOf(t)) }
    box.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 12 })
  }
  d.show()
}

/** Replaces a missing or ".bin" extension using the MIME type or the file's first bytes. */
fun Job.fixName(head: ByteArray? = null) {
  val ext = name.substringAfterLast('.', "").lowercase()
  if (ext.isNotEmpty() && ext != "bin") return
  if (url.substringBefore('?').endsWith(".bin", true)) return
  val type = mime.substringBefore(';').trim().lowercase()
  var found = if (type == "application/octet-stream") null else MimeTypeMap.getSingleton().getExtensionFromMimeType(type)
  if (found == null && head != null) {
    val h = String(head, Charsets.ISO_8859_1)
    found = when {
      h.startsWith("%PDF") -> "pdf"
      h.startsWith("\u0089PNG") -> "png"
      h.startsWith("\u00ff\u00d8\u00ff") -> "jpg"
      h.startsWith("GIF8") -> "gif"
      h.startsWith("PK") -> "zip"
      h.startsWith("ID3") -> "mp3"
      h.drop(4).startsWith("ftyp") -> "mp4"
      h.startsWith("\u001aE\u00df\u00a3") -> "mkv"
      else -> null
    }
  }
  if (found == null) found = url.substringBefore('?').substringAfterLast('/').substringAfterLast('.', "")
    .lowercase().takeIf { it.length in 2..5 && it != "bin" && it != "php" }
  val base = if (ext == "bin") name.dropLast(4) else name
  if (found != null) {
    name = "$base.$found"
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(found)?.let { mime = it }
  } else name = base
}

fun MainActivity.snapshot(t: Tab) {
  if (tabs.getOrNull(cur) != t) return
  runCatching {
    view.capturePixels().accept({ b ->
      if (b != null && tabs.getOrNull(cur) == t) {
        t.thumb = Bitmap.createScaledBitmap(b, 240, maxOf(1, 240 * b.height / b.width), true)
        refreshTabStrip()
      }
    }, { })
  }
}

fun MainActivity.clipRow(): LinearLayout {
  val clip = getSystemService(android.content.ClipboardManager::class.java)
  fun pasted() = clip.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
  val row = LinearLayout(this)
  fun add(label: String, f: () -> Unit) = row.addView(Button(this).apply {
    text = label; textSize = 12f; isAllCaps = false; setOnClickListener { f() }
  }, LinearLayout.LayoutParams(0, -2, 1f))
  add("📋 Copy URL") { clip.setPrimaryClip(android.content.ClipData.newPlainText("url", tab.url)); toast("Copied") }
  add("📥 Paste") { bar.requestFocus(); bar.setText(pasted()); bar.setSelection(bar.length()) }
  add("➡️ Paste & go") { val x = pasted(); if (x.isNotBlank()) go(x) }
  return row
}

fun MainActivity.addSuggestions(box: AutoCompleteTextView) {
  val adapter = object : ArrayAdapter<String>(this, android.R.layout.simple_dropdown_item_1line, mutableListOf<String>()) {
    private val f = object : Filter() {
      override fun performFiltering(q: CharSequence?): FilterResults {
        val x = q?.toString()?.trim().orEmpty()
        val found = mutableListOf<String>()
        if (x.length > 1 && "://" !in x && box.hasFocus() && tabs.getOrNull(cur)?.private != true) runCatching {
          val c = java.net.URL("https://suggestqueries.google.com/complete/search?client=firefox&ie=utf-8&oe=utf-8&q=" +
            java.net.URLEncoder.encode(x, "UTF-8")).openConnection()
          c.connectTimeout = 2000; c.readTimeout = 2000
          val a = JSONArray(c.getInputStream().bufferedReader().use { it.readText() }).getJSONArray(1)
          for (i in 0 until minOf(a.length(), 6)) found.add(a.getString(i))
        }
        return FilterResults().apply { values = found; count = found.size }
      }
      override fun publishResults(q: CharSequence?, r: FilterResults) {
        clear()
        (r.values as? List<*>)?.forEach { add(it.toString()) }
        notifyDataSetChanged()
      }
    }
    override fun getFilter(): Filter = f
  }
  box.setAdapter(adapter)
  box.threshold = 2
  box.setOnItemClickListener { p, _, i, _ -> go(p.getItemAtPosition(i).toString()) }
}

fun android.app.Activity.downloadPlaying() {
  val u = intent.getStringExtra("url").orEmpty()
  val main = MainActivity.instance
  val path = u.substringBefore('?').lowercase()
  when {
    main == null || !u.startsWith("http") -> Toast.makeText(this, "This video can't be downloaded", Toast.LENGTH_SHORT).show()
    path.endsWith(".m3u8") || path.endsWith(".mpd") || intent.getStringExtra("type").orEmpty().startsWith("application/") ->
      Toast.makeText(this, "Streaming video (HLS/DASH): direct download not supported", Toast.LENGTH_LONG).show()
    else -> { main.managed(u); Toast.makeText(this, "Download started", Toast.LENGTH_SHORT).show() }
  }
}
