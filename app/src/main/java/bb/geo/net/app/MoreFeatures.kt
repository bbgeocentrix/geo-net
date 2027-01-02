package bb.geo.net.app

import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.view.Gravity
import android.widget.*
import org.mozilla.geckoview.StorageController
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

data class NetEntry(val time: Long, val url: String, val kind: String)

object NetLog {
  val entries = CopyOnWriteArrayList<NetEntry>()
  @Volatile var enabled = true
  fun add(url: String, kind: String) {
    if (!enabled) return
    entries.add(0, NetEntry(System.currentTimeMillis(), url, kind))
    while (entries.size > 300) entries.removeAt(entries.lastIndex)
  }
  fun clear() = entries.clear()
}

fun MainActivity.networkLogMenu() {
  val lines = NetLog.entries.take(80).map {
    val t = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(it.time))
    "[$t] ${it.kind} ${it.url.take(55)}"
  }
  list(
    "Network log (${NetLog.entries.size})",
    listOf(
      if (NetLog.enabled) "Pause logging" else "Resume logging",
      "Clear log",
      "Copy last 20"
    ) + (if (lines.isEmpty()) listOf("(empty)") else lines)
  ) { i ->
    when (i) {
      0 -> { NetLog.enabled = !NetLog.enabled; toast("Log: ${NetLog.enabled}") }
      1 -> { NetLog.clear(); toast("Cleared") }
      2 -> {
        val text = NetLog.entries.take(20).joinToString("\n") { it.url }
        getSystemService(android.content.ClipboardManager::class.java)
          .setPrimaryClip(android.content.ClipData.newPlainText("net", text))
        toast("Copied")
      }
      else -> {
        val e = NetLog.entries.getOrNull(i - 3) ?: return@list
        list(e.url.take(60), listOf("Open", "New tab", "Copy", "Block host")) { a ->
          when (a) {
            0 -> tab.s.loadUri(e.url)
            1 -> newTab(e.url)
            2 -> getSystemService(android.content.ClipboardManager::class.java)
              .setPrimaryClip(android.content.ClipData.newPlainText("url", e.url))
            3 -> {
              val h = Uri.parse(e.url).host
              if (h != null) {
                HostsEngine.blocked.add(h.lowercase()); saveHosts(); toast("Blocked $h")
              }
            }
          }
        }
      }
    }
  }
}

fun MainActivity.memoryMenu() {
  val maxTabs = prefs.getInt("max_tabs", 20)
  val histDays = prefs.getInt("hist_days", 30)
  val histMax = prefs.getInt("hist_max", 300)
  list("Memory and limits", listOf(
    "Max tabs: $maxTabs",
    "History max items: $histMax",
    "History keep days: $histDays (info)",
    "Trim history now",
    "Close all tabs except current",
    "Close all private tabs",
    "Clear cache (storage)",
    "Tab count: ${tabs.size}"
  )) { i ->
    when (i) {
      0 -> ask("Max tabs (5-50)") {
        it.toIntOrNull()?.coerceIn(5, 50)?.let { n ->
          prefs.edit().putInt("max_tabs", n).apply(); toast("Max tabs = $n")
        }
      }
      1 -> ask("History max (50-1000)") {
        it.toIntOrNull()?.coerceIn(50, 1000)?.let { n ->
          prefs.edit().putInt("hist_max", n).apply(); toast("History max = $n")
        }
      }
      2 -> ask("Keep days note (1-365)") {
        it.toIntOrNull()?.coerceIn(1, 365)?.let { n ->
          prefs.edit().putInt("hist_days", n).apply(); toast("Days = $n")
        }
      }
      3 -> {
        val max = prefs.getInt("hist_max", 300)
        val h = items("history").take(max)
        prefs.edit().putString("history", h.joinToString("\n")).apply()
        toast("History trimmed to ${h.size}")
      }
      4 -> {
        val keep = tab
        tabs.filter { it != keep }.forEach { it.s.close() }
        tabs.clear(); tabs.add(keep); cur = 0; show(0); refreshTabStrip()
        toast("Closed others")
      }
      5 -> {
        val priv = tabs.filter { it.private }
        priv.forEach { it.s.close(); tabs.remove(it) }
        if (tabs.isEmpty()) newTab() else show(0)
        toast("Closed ${priv.size} private")
      }
      6 -> {
        runtime.storageController.clearData(StorageController.ClearFlags.ALL)
        toast("Storage cleared")
      }
      7 -> toast("${tabs.size} tabs open")
    }
  }
}

fun MainActivity.enforceTabLimit() {
  val max = prefs.getInt("max_tabs", 20)
  while (tabs.size > max) {
    // Never close the current tab or the one just added at the end.
    val idx = (0 until tabs.lastIndex).firstOrNull { it != cur } ?: break
    tabs.removeAt(idx).s.close()
    if (idx < cur) cur--
  }
}

fun MainActivity.dataSaverMenu() {
  list("Data saver", listOf(
    "Block images: ${prefs.getBoolean("block_images", false)}",
    "Block media note",
    "Prefer lite search engine (DDG)",
    "Disable JS (extreme saver)",
    "Status summary"
  )) { i ->
    when (i) {
      0 -> {
        val v = !prefs.getBoolean("block_images", false)
        prefs.edit().putBoolean("block_images", v).apply()
        applyDataSaver()
        toast("Block images: $v")
        tab.s.reload()
      }
      1 -> toast("Use hosts list and uBlock for media ads")
      2 -> {
        prefs.edit().putString("engine", "duckduckgo.com/?q=").apply()
        toast("Search engine -> DuckDuckGo")
      }
      3 -> flip("js", true)
      4 -> toast(
        "Images blocked=${prefs.getBoolean("block_images", false)} JS=${prefs.getBoolean("js", true)}"
      )
    }
  }
}

fun MainActivity.applyDataSaver() {
  try {
    if (prefs.getBoolean("block_images", false)) {
      toast("Image block: hide-images script on load")
    }
  } catch (_: Exception) {}
}

fun MainActivity.injectHideImagesScript() {
  if (!prefs.getBoolean("block_images", false)) return
  injectScript(
    """
    (function(){
      var s=document.createElement('style');
      s.id='geonet-hide-img';
      s.textContent='img,picture,video{display:none!important;visibility:hidden!important}';
      document.documentElement.appendChild(s);
    })();
    """.trimIndent()
  )
}

fun MainActivity.sitePermsMenu() {
  val host = Uri.parse(tab.url).host ?: "this site"
  list("Site permissions · $host", listOf(
    "JS on/off (global)",
    "Desktop site toggle",
    "Allow popups for this host",
    "Block this host (hosts)",
    "Clear site data (cookies cache)",
    "Open site settings note",
    "DNT/GPC global",
    "Request notification permission (app)"
  )) { i ->
    when (i) {
      0 -> flip("js", true)
      1 -> {
        val s = tab.s.settings
        s.userAgentMode = if (s.userAgentMode == 0) 1 else 0
        tab.s.reload()
      }
      2 -> { add("popups", host); toast("Popups allowed: $host") }
      3 -> { HostsEngine.blocked.add(host.lowercase()); saveHosts(); toast("Blocked $host") }
      4 -> {
        runtime.storageController.clearData(StorageController.ClearFlags.COOKIES or StorageController.ClearFlags.DOM_STORAGES)
        toast("Site data cleared")
      }
      5 -> toast("Per-origin Gecko permission UI is limited in this shell")
      6 -> flip("gpc", false)
      7 -> {
        if (android.os.Build.VERSION.SDK_INT >= 33)
          requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 6)
        else toast("OK on this Android version")
      }
    }
  }
}

fun MainActivity.incognitoMenu() {
  list("Incognito options", listOf(
    "Open private tab",
    "Save private history: ${prefs.getBoolean("incog_hist", false)}",
    "Keep cookies in private (engine default)",
    "Close all private tabs",
    "Private search engine (DDG)",
    "Info"
  )) { i ->
    when (i) {
      0 -> newTab(private = true)
      1 -> flip("incog_hist", false)
      2 -> toast("Gecko private mode isolates storage automatically")
      3 -> {
        val priv = tabs.filter { it.private }
        priv.forEach { it.s.close(); tabs.remove(it) }
        if (tabs.isEmpty()) newTab() else show(minOf(cur, tabs.lastIndex))
        toast("Closed private tabs")
      }
      4 -> {
        prefs.edit().putString("engine_private", "duckduckgo.com/?q=").apply()
        toast("Private engine preference saved")
      }
      5 -> toast("Private tabs use Gecko private mode")
    }
  }
}

fun MainActivity.hideHomeOverlay() {
  homeOverlay?.let {
    try { (it.parent as? android.view.ViewGroup)?.removeView(it) } catch (_: Exception) {}
  }
  homeOverlay = null
}

/** Show home dashboard when the active page is blank (about:blank / empty).
 *  Used on app start, new tab, goHome, and restored blank tabs. */
fun MainActivity.maybeShowHome() {
  if (tabs.isEmpty()) return
  val u = tab.url.trim()
  val home = prefs.getString("home", "about:blank") ?: "about:blank"
  val blank = u.isEmpty() || u == "about:blank" || u.startsWith("about:blank") ||
    (home == "about:blank" && (u.isEmpty() || u.startsWith("about:")))
  if (blank) {
    // Post so contentFrame is laid out after setContentView / show()
    view.post { showHomeDashboard() }
  }
}

/** Home dashboard over the GeckoView only. Top/bottom bars stay visible.
 *  Auto-hides when a real page (http/https) starts loading. */
fun MainActivity.showHomeDashboard() {
  hideHomeOverlay()
  val frame = contentFrame ?: return

  val col = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(28, 24, 28, 40)
  }
  val w = (resources.displayMetrics.widthPixels - 56) / 4
  fun on(k: String) = prefs.getBoolean("home_$k", true)
  fun open(u: String) {
    hideHomeOverlay()
    if (u.isNotBlank()) go(u)
  }
  fun redraw() { hideHomeOverlay(); showHomeDashboard() }
  fun label(t: String, size: Float, color: Int = Color.WHITE) = TextView(this).apply {
    text = t; textSize = size; setTextColor(color); setPadding(8, 20, 8, 12)
  }
  fun menuFor(name: String, url: String, remove: () -> Unit) = list(name, listOf("Open", "New tab", "Remove")) {
    when (it) {
      0 -> open(url)
      1 -> { hideHomeOverlay(); newTab(url) }
      2 -> { remove(); redraw() }
    }
  }

  col.addView(label(prefs.getString("home_title", null) ?: "GEO-NET Home", 22f, NEON))

  val search = EditText(this).apply {
    hint = "Search or URL"
    setSingleLine()
    background = glassDrawable(48f)
    setPadding(32, 24, 32, 24)
    setTextColor(Color.WHITE)
    setHintTextColor(Color.GRAY)
    imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_GO
    setOnEditorActionListener { v, _, _ -> open(v.text.toString()); true }
  }
  engineEnds(search) { open(it) }
  if (on("search")) {
    col.addView(search)
    col.addView(homeSearchExtras(search) { open(it) })
  }

  col.addView(styledButton("Customize home") {
    val keys = arrayOf("search", "shortcuts", "marks", "history")
    val checked = BooleanArray(keys.size) { on(keys[it]) }
    android.app.AlertDialog.Builder(this).setTitle("Show on home")
      .setMultiChoiceItems(arrayOf("Search bar", "Shortcuts", "Bookmarks", "Recent"), checked) { _, i, v ->
        prefs.edit().putBoolean("home_" + keys[i], v).apply()
      }.setPositiveButton("Done") { _, _ -> redraw() }.showIcons()
  })

  if (on("shortcuts")) {
    col.addView(label("Shortcuts", 18f, NEON))
    val grid = GridLayout(this).apply { columnCount = 4 }
    val defaultShortcuts = listOf(
      "Google\thttps://www.google.com",
      "YouTube\thttps://www.youtube.com",
      "DuckDuckGo\thttps://duckduckgo.com",
      "Wikipedia\thttps://en.wikipedia.org"
    ).joinToString("\n")
    val saved = prefs.getString("shortcuts", null) ?: defaultShortcuts
    saved.split("\n").filter { it.isNotBlank() }.forEach { line ->
      val parts = line.split("\t", limit = 2)
      val name = parts.getOrNull(0) ?: "Site"
      val url = parts.getOrNull(1) ?: return@forEach
      grid.addView(siteTile(name, url).apply {
        setOnClickListener { open(url) }
        setOnLongClickListener {
          menuFor(name, url) {
            val left = saved.split("\n").filter { it != line }.joinToString("\n")
            prefs.edit().putString("shortcuts", left).apply()
          }
          true
        }
      }, GridLayout.LayoutParams().apply { width = w - 12; setMargins(6, 6, 6, 6) })
    }
    col.addView(grid)
  }

  if (on("marks")) {
    col.addView(label("Bookmarks", 18f, NEON))
    val marks = GridLayout(this).apply { columnCount = 4 }
    items("marks").forEach { u ->
      val t = prefs.getString("title_$u", null) ?: Uri.parse(u).host ?: u
      marks.addView(siteTile(t, u).apply {
        setOnClickListener { open(u) }
        setOnLongClickListener {
          menuFor(t, u) {
            prefs.edit().putString("marks", (items("marks") - u).joinToString("\n")).apply()
          }
          true
        }
      }, GridLayout.LayoutParams().apply { width = w - 12; setMargins(6, 6, 6, 6) })
    }
    col.addView(marks)
  }

  if (on("history") && tabs.isNotEmpty() && !tab.private) {
    col.addView(label("Recent", 18f, NEON))
    items("history").take(12).forEach { u ->
      col.addView(TextView(this).apply {
        text = prefs.getString("title_$u", null) ?: u.take(60)
        setTextColor(Color.LTGRAY)
        textSize = 14f
        setPadding(12, 10, 12, 10)
        setOnClickListener { open(u) }
      })
    }
  }

  val scroll = ScrollView(this).apply {
    // Fully opaque dark so content is readable over GeckoView
    setBackgroundColor(Color.parseColor("#FF080808"))
    addView(col)
    isClickable = true
    isFocusable = true
  }

  frame.addView(scroll, android.widget.FrameLayout.LayoutParams(-1, -1))
  homeOverlay = scroll
}

fun MainActivity.showErrorPage(message: String, url: String) {
  val box = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(48, 80, 48, 48)
    setBackgroundColor(Color.parseColor("#080808"))
    gravity = Gravity.CENTER_HORIZONTAL
  }
  box.addView(TextView(this).apply {
    text = "Page unavailable"
    textSize = 22f; setTextColor(NEON); gravity = Gravity.CENTER
  })
  box.addView(TextView(this).apply {
    text = message.take(200)
    textSize = 14f; setTextColor(Color.LTGRAY); gravity = Gravity.CENTER
    setPadding(0, 24, 0, 24)
  })
  box.addView(TextView(this).apply {
    text = url.take(80); setTextColor(Color.GRAY); gravity = Gravity.CENTER; textSize = 12f
  })
  box.addView(styledButton("Reload") { tab.s.reload() })
  box.addView(styledButton("Home") { showHomeDashboard() })
  box.addView(styledButton("Back") { if (tab.back) tab.s.goBack() })
  AlertDialog.Builder(this).setView(box).setCancelable(true).showIcons()
}

fun MainActivity.mediaDetectMenu() {
  list("Media tools", listOf(
    "Open current URL in player",
    "Download current URL",
    "Image search (Lens)",
    "Hide images (data saver script)",
    "Show images (remove hide style)"
  )) { i ->
    when (i) {
      0 -> if (tab.url.isNotEmpty())
        startActivity(android.content.Intent(this, PlayerActivity::class.java).putExtra("url", tab.url))
      1 -> if (tab.url.startsWith("http")) managed(tab.url)
      2 -> if (tab.url.isNotEmpty())
        tab.s.loadUri("https://lens.google.com/uploadbyurl?url=" + Uri.encode(tab.url))
      3 -> injectHideImagesScript()
      4 -> injectScript("document.getElementById('geonet-hide-img')?.remove();")
    }
  }
}

fun MainActivity.moreToolsMenu() {
  list("More tools", listOf(
    "Home dashboard",
    "Network log",
    "Resource sniffer",
    "Memory and limits",
    "Data saver",
    "Site permissions",
    "Incognito options",
    "Media tools",
    "Enable system Autofill",
    "Share page as text",
    "Session info"
  )) { i ->
    when (i) {
      0 -> showHomeDashboard()
      1 -> networkLogMenu()
      2 -> resourceSnifferMenu()
      3 -> memoryMenu()
      4 -> dataSaverMenu()
      5 -> sitePermsMenu()
      6 -> incognitoMenu()
      7 -> mediaDetectMenu()
      8 -> {
        try {
          startActivity(
            android.content.Intent(android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE)
              .setData(Uri.parse("package://bb.geo.net.app"))
          )
        } catch (_: Exception) {
          try {
            startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS))
            toast("Settings -> Passwords -> Autofill -> GEO-NET")
          } catch (_: Exception) {
            toast("Open system Autofill settings")
          }
        }
      }
      9 -> share("${tab.title}\n${tab.url}")
      10 -> toast(
        "Tabs=${tabs.size} · Hosts=${HostsEngine.blocked.size} · Res=${ResourceSniffer.items.size} · Net=${NetLog.entries.size}"
      )
    }
  }
}
