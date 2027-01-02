package bb.geo.net.app

import android.app.AlertDialog
import android.graphics.Bitmap
import android.webkit.MimeTypeMap
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject

/** Back with no history: close this tab, preferring the previous tab of the same group. */
fun MainActivity.closeBackTab() {
  val g = groupOf(tab)
  val before = tabs.take(cur).asReversed()
  val next = before.firstOrNull { g.isNotEmpty() && groupOf(it) == g }
    ?: tabs.drop(cur + 1).firstOrNull { g.isNotEmpty() && groupOf(it) == g }
    ?: before.firstOrNull() ?: tabs[cur + 1]
  closeTab(cur)
  show(tabs.indexOf(next))
  saveTabs()
}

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
  // Blank restored tab → show home dashboard on startup
  maybeShowHome()
  return true
}

fun MainActivity.exitDialog() {
  AlertDialog.Builder(this).setTitle("Exit GEO-NET?")
    .setPositiveButton("Exit") { _, _ -> saveTabs(); finishAffinity() }
    .setNegativeButton("Cancel", null).showBottom()
}

fun MainActivity.closeAllTabs() {
  view.releaseSession()
  tabs.forEach { it.s.close() }
  tabs.clear(); cur = 0
  prefs.edit().remove("saved_tabs").apply()
  newTab()
}

fun MainActivity.engineMenu() {
  val l = ENGINES.map { it.name to it.search }
  val now = prefs.getString("engine", l[0].second)
  dropdown(l.map { it.first }, lpX, lpY, l.map { if (it.second == now) R.drawable.ic_check else R.drawable.ic_search }) {
    prefs.edit().putString("engine", l[it].second).apply()
    toast("Search: ${l[it].first}")
  }
}

fun MainActivity.tabsDialog() = showTabList()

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
    val icon = android.widget.ImageView(this)
    if (!t.private && t.url.startsWith("http")) showSiteImage(icon, t.url) else icon.setImageResource(R.drawable.ic_public)
    val size = (28 * resources.displayMetrics.density).toInt()
    (row as? LinearLayout)?.addView(icon, 0, LinearLayout.LayoutParams(size, size))
    box.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 12 })
  }
  d.show(); d.toBottom()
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

val siteIcons = java.util.concurrent.ConcurrentHashMap<String, Bitmap>()
private val asked = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

/** Fetches the site's own /favicon.ico once per host. Private tabs are skipped. */
fun MainActivity.loadIcon(t: Tab) {
  val u = android.net.Uri.parse(t.url)
  val host = u.host ?: return
  if (t.private || u.scheme != "https") return
  if (siteIcons.containsKey(host)) { view.post { refreshTabStrip() }; return }
  if (!asked.add(host)) return
  Thread {
    val icon = runCatching {
      val c = java.net.URL("https://$host/favicon.ico").openConnection()
      c.connectTimeout = 4000; c.readTimeout = 4000
      c.getInputStream().use { android.graphics.BitmapFactory.decodeStream(it) }
    }.getOrNull()
    if (icon != null) { siteIcons[host] = icon; runOnUiThread { refreshTabStrip() } }
  }.start()
}

fun android.app.Activity.downloadPlaying() {
  val u = intent.getStringExtra("url").orEmpty()
  val main = MainActivity.instance
  val path = u.substringBefore('?').lowercase()
  when {
    main == null || !u.startsWith("http") -> Toast.makeText(this, "This video can't be downloaded", Toast.LENGTH_SHORT).show()
    path.endsWith(".m3u8") || path.endsWith(".m3u") || intent.getStringExtra("type").orEmpty().contains("mpegurl", true) -> {
      finish()
      main.hlsDownload(u)
    }
    path.endsWith(".mpd") || intent.getStringExtra("type").orEmpty().startsWith("application/") ->
      Toast.makeText(this, "Streaming video (HLS/DASH): direct download not supported", Toast.LENGTH_LONG).show()
    else -> { main.managed(u); Toast.makeText(this, "Download started", Toast.LENGTH_SHORT).show() }
  }
}
