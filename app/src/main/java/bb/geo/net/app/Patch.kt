package bb.geo.net.app

import android.app.AlertDialog
import android.graphics.Color
import android.view.Gravity
import android.widget.*
import org.mozilla.geckoview.WebResponse
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun stamp(t: Long) = if (t <= 0) "-" else SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(t))

fun MainActivity.confirmDownload(r: WebResponse) {
  try {
    val type = r.headers["content-type"] ?: ""
    if (type.contains("x-xpinstall") || r.uri.substringBefore('?').endsWith(".xpi")) {
      r.body?.close(); install(r.uri); return
    }
    val name = android.webkit.URLUtil.guessFileName(r.uri, r.headers["content-disposition"], type)
    val size = r.headers["content-length"]?.toLongOrNull()
    val info = "File: $name\nSize: ${size?.let { "%.1f MB".format(it / 1048576.0) } ?: "unknown"}\n" +
      "Type: ${type.ifEmpty { "unknown" }}\nFrom: ${android.net.Uri.parse(r.uri).host}"
    if (isFinishing) return
    AlertDialog.Builder(this).setTitle("Download").setMessage(info)
      .setPositiveButton("Normal") { _, _ -> try { download(r) } catch (_: Exception) { toast("Download failed") } }
      .setNeutralButton("Boost") { _, _ -> r.body?.close(); if (r.uri.startsWith("http")) managed(r.uri, name) }
      .setNegativeButton("Cancel") { _, _ -> r.body?.close() }
      .setOnCancelListener { r.body?.close() }
      .showIcons()
  } catch (_: Exception) { toast("Download failed") }
}

/** One-column scrollable menu. x/y are screen pixels. */
fun MainActivity.dropdown(
  items: List<String>, x: Int, y: Int, icons: List<Int>? = null, maxPart: Float = 0.45f,
  decorate: ((Int, TextView) -> Unit)? = null, f: (Int) -> Unit
) {
  val dp = resources.displayMetrics.density
  val screen = resources.displayMetrics
  val w = (190 * dp).toInt()
  // Stay below the press point; scroll when space is short.
  val below = if (y > screen.heightPixels * 2 / 3) screen.heightPixels / 2 else maxOf(screen.heightPixels - y, (180 * dp).toInt())
  val h = minOf((items.size * 44 * dp).toInt(), (screen.heightPixels * maxPart).toInt(), below)
  val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
  val pop = PopupWindow(ScrollView(this).apply { addView(box) }, w, h, true)
  pop.setBackgroundDrawable(glassDrawable(36f, Color.parseColor("#F2101820")))
  pop.elevation = 12 * dp
  items.forEachIndexed { i, label ->
    box.addView(TextView(this).apply {
      text = label; textSize = 14f; setTextColor(Color.WHITE); gravity = Gravity.CENTER_VERTICAL
      setPadding((16 * dp).toInt(), 0, (16 * dp).toInt(), 0)
      setOnClickListener { pop.dismiss(); f(i) }
      if (icons == null) withIcon(label) else setIcon(icons[i])
      decorate?.invoke(i, this)
    }, LinearLayout.LayoutParams(-1, (44 * dp).toInt()))
  }
  pop.showAtLocation(view, Gravity.NO_GRAVITY,
    x.coerceIn(0, maxOf(0, screen.widthPixels - w)), y.coerceIn(0, maxOf(0, screen.heightPixels - h)))
}

private fun MainActivity.actions(x: Int, y: Int, a: List<Pair<String, () -> Unit>>) =
  dropdown(a.map { it.first }, x, y) { a[it].second() }

fun MainActivity.pageActions(): List<Pair<String, () -> Unit>> = listOf(
  "Play page video" to { playPageVideo() },
  "Share page" to { share(tab.url); Unit },
  "Find in page" to { ask("Find text") { if (it.isNotEmpty()) tab.s.finder.find(it, 0) } },
  "Translate to Sinhala" to { tab.s.loadUri("https://translate.google.com/translate?sl=auto&tl=si&u=" + android.net.Uri.encode(tab.url)) },
  "Desktop / Mobile" to { val c = tab.s.settings; c.userAgentMode = if (c.userAgentMode == 0) 1 else 0; tab.s.reload() },
  "QR scan" to { toolsQr() },
  "Clear this site" to { clearCurrentSiteData() }
)

fun MainActivity.toolActions(): List<Pair<String, () -> Unit>> = listOf(
  "Resource sniffer" to { resourceSnifferMenu() },
  "Network log" to { networkLogMenu() },
  "Script store" to { scriptStore() },
  "More tools" to { moreToolsMenu() },
  "Page extras" to { more() },
  "Extra Plus" to { plusMenu(); Unit }
)

fun MainActivity.pageMenu() = actions(resources.displayMetrics.widthPixels, bar.bottom + 80, pageActions())

fun MainActivity.toolsDropdown() = actions(resources.displayMetrics.widthPixels, bar.bottom + 200, toolActions())

/** The single top-right menu: everything from the old bottom bar and menus. */
fun MainActivity.mainMenu(anchor: android.view.View) {
  val all: List<Pair<String, () -> Unit>> = listOf<Pair<String, () -> Unit>>(
    "Back" to { if (tab.back) tab.s.goBack() else toast("No back") },
    "Forward" to { if (tab.fwd) tab.s.goForward() else toast("No forward") },
    "Back history" to { historyNav(true); Unit },
    "Forward history" to { historyNav(false); Unit },
    "Home" to { showHomeDashboard() },
    "New tab" to { newTab() },
    "Private tab" to { newTab(private = true) },
    "Tabs" to { tabsDialog() },
    "Tab groups" to { tabGroups() },
    "Add bookmark" to { if (tab.url.isNotEmpty()) { add("marks", tab.url); toast("Saved") } },
    "Bookmarks" to { saved("marks") },
    "History" to { saved("history") },
    "Downloads" to { downloadList() },
    "Autofill" to { autofillForCurrentPage(); Unit }
  ) + pageActions() + toolActions() + listOf<Pair<String, () -> Unit>>(
    "Extensions" to { extensionManager() },
    "Firefox add-ons" to { addonStore() },
    "Site permissions" to { openSettings("sites") },
    "Settings" to { openSettings() },
    "Copy title + link" to { getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("link", tab.title + "\n" + tab.url)) },
    "Open in other app" to { runCatching { startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(tab.url)), "Open with")) }; Unit },
    "Close all tabs" to { closeAllTabs() },
    "Select extensions" to { selectExtensions() },
    "Update hosts + extensions" to { autoUpdate(true) },
    "Restart + clear cache" to { runtime.storageController.clearData(org.mozilla.geckoview.StorageController.ClearFlags.ALL_CACHES).accept { recreate() }; Unit },
    "Exit app" to { saveTabs(); finishAffinity() }
  )
  val at = IntArray(2); anchor.getLocationOnScreen(at)
  dropdown(all.map { it.first }, resources.displayMetrics.widthPixels, at[1] + anchor.height, maxPart = 0.5f) { all[it].second() }
}

fun MainActivity.moreHostLists() {
  val l = listOf(
    "AdAway" to "https://adaway.org/hosts.txt",
    "Peter Lowe" to "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext",
    "HaGeZi Pro" to "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/hosts/pro.txt",
    "StevenBlack + fake news" to "https://raw.githubusercontent.com/StevenBlack/hosts/master/alternates/fakenews/hosts",
    "StevenBlack + gambling" to "https://raw.githubusercontent.com/StevenBlack/hosts/master/alternates/gambling/hosts",
    "StevenBlack + adult" to "https://raw.githubusercontent.com/StevenBlack/hosts/master/alternates/porn/hosts",
    "StevenBlack + social" to "https://raw.githubusercontent.com/StevenBlack/hosts/master/alternates/social/hosts",
    "HaGeZi Threat Intel (large)" to "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/hosts/tif.txt",
    "URLHaus (malware)" to "https://urlhaus.abuse.ch/downloads/hostfile/",
    "HaGeZi Light" to "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/hosts/light.txt"
  )
  list("Add host list", l.map { it.first } + "Add my own list URL…") { i ->
    if (i < l.size) downloadHosts(l[i].second, l[i].first)
    else ask("https:// link to a hosts file") { if (it.startsWith("https://")) downloadHosts(it, "My list") else toast("Use an https link") }
  }
}

/** In-app list of Firefox for Android extensions from addons.mozilla.org. */
fun MainActivity.addonStore(query: String = "", page: Int = 1) {
  toast("Loading add-ons…")
  Thread {
    try {
      val u = "https://addons.mozilla.org/api/v5/addons/search/?app=android&type=extension&lang=en-US&page_size=50&page=$page" +
        if (query.isEmpty()) "&sort=users" else "&q=" + android.net.Uri.encode(query)
      val o = org.json.JSONObject(java.net.URL(u).readText())
      val a = o.getJSONArray("results")
      val pics = HashMap<String, String>()
      val found = (0 until a.length()).mapNotNull { i ->
        val x = a.getJSONObject(i)
        val n = x.optJSONObject("name")?.optString("en-US") ?: x.optString("name")
        val file = x.optJSONObject("current_version")?.optJSONObject("file")?.optString("url")
        if (!file.isNullOrEmpty()) pics[file] = x.optString("icon_url")
        if (file.isNullOrEmpty()) null else Triple(n, file, x.optInt("average_daily_users"))
      }
      val more = !o.isNull("next")
      runOnUiThread {
        if (isFinishing) return@runOnUiThread
        val names = listOf("Search add-ons…") + found.map { "${it.first}\n${it.third} users · tap to install · hold to select" } +
          if (more) listOf("Next page") else emptyList()
        list("Firefox add-ons · page $page", names, { i, row ->
          val link = found.getOrNull(i - 1)?.let { pics[it.second] }
          if (!link.isNullOrEmpty()) iconPool.execute {
            runCatching { java.net.URL(link).openStream().use { android.graphics.BitmapFactory.decodeStream(it) } }
              .getOrNull()?.let { bmp -> runOnUiThread { row.leftIcon(bmp) } }
          }
        }, onLong = { i ->
          if (i in 1..found.size) pickMany("Install add-ons", found.map { it.first }, i - 1, "Install") { s ->
            installAll(s.map { found[it].second })
          }
        }) { i ->
          when {
            i == 0 -> ask("Search add-ons") { addonStore(it) }
            i <= found.size -> install(found[i - 1].second)
            else -> addonStore(query, page + 1)
          }
        }
      }
    } catch (_: Exception) { runOnUiThread { toast("Could not load add-ons") } }
  }.start()
}

fun MainActivity.listWithout(title: String, hide: Set<Int>, items: List<String>, f: (Int) -> Unit) {
  val shown = items.indices.filter { it !in hide }
  list(title, shown.map { items[it] }) { f(shown[it]) }
}

fun MainActivity.turbo() {
  if (!prefs.getBoolean("turbo", false)) return
  runtime.settings.setWebFontsEnabled(false)
  runtime.settings.contentBlocking.setAntiTracking(org.mozilla.geckoview.ContentBlocking.AntiTracking.STRICT)
}

private val hiddenBars = mutableListOf<android.view.View>()

/** Video full screen on any site: hide the bars and turn to landscape. */
fun MainActivity.fullScreenUi(on: Boolean) {
  val root = view.parent as? android.view.ViewGroup ?: return
  if (on) {
    for (i in 0 until root.childCount) {
      val c = root.getChildAt(i)
      if (c !== view && c.visibility == android.view.View.VISIBLE) { hiddenBars.add(c); c.visibility = android.view.View.GONE }
    }
  } else {
    hiddenBars.forEach { it.visibility = android.view.View.VISIBLE }
    hiddenBars.clear()
  }
  requestedOrientation = if (on) 6 else -1
  root.fitsSystemWindows = !on
  if (!on) root.setPadding(0, 0, 0, 0)
  immersive(on)
  root.requestApplyInsets()
}

fun menuIcon(label: String): Int? {
  exactIcon(label)?.let { return it }
  val l = label.lowercase()
  return when {
    l in setOf("ok", "allow", "done") -> R.drawable.ic_check
    l == "cancel" -> R.drawable.ic_close
    l == "back" -> R.drawable.ic_back
    l in setOf("normal", "boost") -> R.drawable.ic_download
    l in setOf("auto", "sensor", "portrait", "landscape") -> R.drawable.ic_rotate
    l.matches(Regex("[0-9.]+x")) -> R.drawable.ic_speed
    "block" == l -> R.drawable.ic_close
    l.startsWith("back") -> R.drawable.ic_back
    l.startsWith("forward") -> R.drawable.ic_forward
    l == "reload" -> R.drawable.ic_refresh
    l == "tabs" -> R.drawable.ic_tabs
    l.startsWith("add host") || l.startsWith("new script") -> R.drawable.ic_add
    l.startsWith("autofill") -> R.drawable.ic_autofill
    "permission" in l -> R.drawable.ic_shield
    "delete" in l -> R.drawable.ic_delete
    "remove" in l -> R.drawable.ic_delete
    "copy" in l -> R.drawable.ic_copy
    "open" in l -> R.drawable.ic_open
    "loop" in l -> R.drawable.ic_loop
    "mute" in l -> R.drawable.ic_mute
    "pip" in l -> R.drawable.ic_pip
    "sleep" in l -> R.drawable.ic_timer
    "<<" in l -> R.drawable.ic_rewind
    ">>" in l -> R.drawable.ic_speed
    "speed" in l -> R.drawable.ic_speed
    "cc" in l -> R.drawable.ic_subtitles
    "rotat" in l -> R.drawable.ic_rotate
    "zoom" in l -> R.drawable.ic_zoom
    "lock" in l -> R.drawable.ic_lock
    "password" in l -> R.drawable.ic_key
    "privacy" in l -> R.drawable.ic_shield
    "block" in l -> R.drawable.ic_shield
    "hosts" in l -> R.drawable.ic_shield
    "script" in l -> R.drawable.ic_code
    "memory" in l -> R.drawable.ic_memory
    "data" in l -> R.drawable.ic_data
    "history" in l -> R.drawable.ic_history
    "dns" in l -> R.drawable.ic_dns
    "appearance" in l -> R.drawable.ic_image
    "media" in l -> R.drawable.ic_play
    "general" in l -> R.drawable.ic_settings
    "about" in l -> R.drawable.ic_info
    "home" in l -> R.drawable.ic_home
    "javascript" in l -> R.drawable.ic_code
    "video" in l -> R.drawable.ic_play
    "private" in l -> R.drawable.ic_private
    "new tab" in l -> R.drawable.ic_plus
    "tab groups" in l -> R.drawable.ic_tabs
    "add-ons" in l -> R.drawable.ic_extension
    "extension" in l -> R.drawable.ic_extension
    "setting" in l -> R.drawable.ic_settings
    "restart" in l -> R.drawable.ic_restart
    "exit" in l -> R.drawable.ic_exit
    "share" in l -> R.drawable.ic_share
    "find" in l -> R.drawable.ic_find
    "translate" in l -> R.drawable.ic_translate
    "desktop" in l -> R.drawable.ic_desktop
    "qr" in l -> R.drawable.ic_qr
    "clear" in l -> R.drawable.ic_clear
    "sniffer" in l -> R.drawable.ic_sniffer
    "network" in l -> R.drawable.ic_network
    "page extras" in l -> R.drawable.ic_more
    "more" in l -> R.drawable.ic_tools
    "extra" in l -> R.drawable.ic_more
    "download" in l -> R.drawable.ic_download
    "bookmark" in l -> R.drawable.ic_bookmark
    "search" in l -> R.drawable.ic_search
    else -> R.drawable.ic_public
  }
}

fun android.widget.TextView.withIcon(label: String = text.toString()) {
  menuIcon(label)?.let { setIcon(it) }
}

fun android.widget.TextView.setIcon(id: Int) {
  val dp = resources.displayMetrics.density
  val icon = context.getDrawable(id)!!.mutate()
  icon.setTint(Color.parseColor("#2F8CFF"))
  icon.setBounds(0, 0, (20 * dp).toInt(), (20 * dp).toInt())
  setCompoundDrawables(icon, null, null, null); compoundDrawablePadding = (12 * dp).toInt()
}

fun android.app.AlertDialog.iconButtons() {
  for (w in intArrayOf(-1, -2, -3)) getButton(w)?.let { if (it.text.isNotEmpty()) it.withIcon() }
}

fun android.app.AlertDialog.Builder.showIcons(): android.app.AlertDialog = show().also { it.iconButtons(); it.toBottom() }

fun android.widget.PopupMenu.showIcons(c: android.content.Context) {
  for (i in 0 until menu.size()) {
    val item = menu.getItem(i)
    menuIcon(item.title.toString())?.let { item.icon = c.getDrawable(it)?.mutate()?.apply { setTint(Color.parseColor("#2F8CFF")) } }
  }
  setForceShowIcon(true)
  show()
}
