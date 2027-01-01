package bb.geo.net.app

import android.content.ClipData
import android.content.ClipboardManager
import android.view.View
import android.widget.LinearLayout
import android.widget.PopupMenu

class Act(val name: String, val icon: Int, val hold: (() -> Unit)? = null, val run: () -> Unit)

fun MainActivity.actions(): List<Act> = listOf(
  Act("Passwords and passkeys", R.drawable.ic_passkey) { passkeyMenu() },
  Act("Block element", R.drawable.ic_x_block_element) { pickerCommand("pick") },
  Act("Unblock elements", R.drawable.ic_x_unblock) { pickerCommand("reset") },
  Act("Back", R.drawable.ic_back, { historySheet(true) }) { tab.s.goBack() },
  Act("Forward", R.drawable.ic_forward, { historySheet(false) }) { tab.s.goForward() },
  Act("Bookmarks", R.drawable.ic_bookmark) { saved("marks") },
  Act("Home", R.drawable.ic_home) { goHome() },
  Act("History", R.drawable.ic_history) { saved("history") },
  Act("Mini menu", R.drawable.ic_menu) { miniMenu() },
  Act("New tab", R.drawable.ic_add) { newTab() },
  Act("Private tab", R.drawable.ic_incognito) { newTab(private = true) },
  Act("Reload", R.drawable.ic_refresh) { tab.s.reload() },
  Act("Share", R.drawable.ic_share) { share(tab.url) },
  Act("Add bookmark", R.drawable.ic_star) { if (tab.url.isNotEmpty()) { add("marks", tab.url); toast("Saved") } },
  Act("Download media", R.drawable.ic_download) { mediaSheet() },
  Act("Extension store", R.drawable.ic_x_store) { extensionStore() },
  Act("Extension manager", R.drawable.ic_x_modules) { extensionManager() },
  Act("Block common ads", R.drawable.ic_x_no_ads) { blockCommonAds() },
  Act("Tools", R.drawable.ic_tools) { tools() },
  Act("Extras", R.drawable.ic_x_sparkle) { extrasMenu() },
  Act("Downloads", R.drawable.ic_folder) { downloadList() },
  Act("Settings", R.drawable.ic_settings) { settings() },
  Act("Tabs", R.drawable.ic_tabs) { tabsDialog() },
  Act("Close tab", R.drawable.ic_x_tab_close) { closeTab(cur) },
  Act("Find in page", R.drawable.ic_find) { ask("Find text") { if (it.isNotEmpty()) tab.s.finder.find(it, 0) } },
  Act("Translate", R.drawable.ic_translate) { tab.s.loadUri("https://translate.google.com/translate?sl=auto&tl=si&u=" + android.net.Uri.encode(tab.url)) },
  Act("QR scan", R.drawable.ic_qr) { toolsQr() },
  Act("Voice search", R.drawable.ic_mic) { toolsVoice() },
  Act("Search engines", R.drawable.ic_search) { engineMenu() },
  Act("Copy URL", R.drawable.ic_copy) { copyText(tab.url) },
  Act("Site info", R.drawable.ic_info) { siteInfo() },
  Act("Page tools", R.drawable.ic_x_wrench) { pageTools() },
  Act("Play page video", R.drawable.ic_play) { playPageVideo() },
  Act("Resource sniffer", R.drawable.ic_sniffer) { resourceSnifferMenu() },
  Act("Scripts", R.drawable.ic_code) { scriptsMenu() },
  Act("Passwords", R.drawable.ic_key) { passwordMenu() },
  Act("Ad block", R.drawable.ic_shield) { hostsMenu() },
  Act("Clear data", R.drawable.ic_delete) { clearMenu() },
  Act("Home page", R.drawable.ic_x_dashboard) { showHomeDashboard() },
  Act("Exit", R.drawable.ic_exit) { exitDialog() }
)

val barDefault = listOf("Back", "Forward", "Bookmarks", "Home", "Downloads", "History", "Mini menu")
val miniDefault = listOf("New tab", "Private tab", "Add bookmark", "Download media",
  "Extension store", "Extension manager", "Block common ads", "Tools", "Extras")

fun MainActivity.order(key: String, def: List<String>) =
  prefs.getString(key, null)?.split("|")?.filter { it.isNotEmpty() } ?: def

fun MainActivity.bottomBar(): LinearLayout {
  val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
  val all = actions()
  (order("bar_order", barDefault) + "Downloads" + "Mini menu").distinct().forEach { n ->
    val a = all.find { it.name == n } ?: return@forEach
    val b = iconBtn(a.icon, a.name) { a.run() }
    a.hold?.let { h -> b.setOnLongClickListener { h(); true } }
    row.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
  }
  row.gravity = android.view.Gravity.CENTER
  bottomRow = row
  return row
}

fun MainActivity.goHome() {
  val home = prefs.getString("home", "about:blank") ?: "about:blank"
  tab.s.loadUri(home)
  tab.url = home
  if (home.isEmpty() || home == "about:blank" || home.startsWith("about:blank")) {
    maybeShowHome()
  } else {
    hideHomeOverlay()
  }
}

fun MainActivity.miniMenu() {
  val names = (order("mini_order", miniDefault) + "Passwords and passkeys" + "Block element" + "Unblock elements" + "Customize").distinct()
  dropdown(names, lpX, lpY, null, 0.65f) { i ->
    if (i == names.lastIndex) customizeUi() else actions().find { it.name == names[i] }?.run?.invoke()
  }
}

fun MainActivity.extensionStore() = addonStore()

private fun MainActivity.oldExtensionStore() {
  val store = listOf(
    "uBlock Origin" to "ublock-origin",
    "Dark Reader" to "darkreader",
    "Privacy Badger" to "privacy-badger17",
    "SponsorBlock" to "sponsorblock",
    "ClearURLs" to "clearurls",
    "Decentraleyes" to "decentraleyes"
  )
  list("Extension store", store.map { it.first }) { i ->
    install("https://addons.mozilla.org/firefox/downloads/latest/${store[i].second}/latest.xpi")
  }
}

fun MainActivity.blockCommonAds() {
  HostsEngine.blocked.addAll(listOf(
    "doubleclick.net", "googlesyndication.com", "googleadservices.com",
    "adservice.google.com", "adnxs.com", "taboola.com", "outbrain.com",
    "popads.net", "propellerads.com", "adsterra.com", "scorecardresearch.com"
  ))
  prefs.edit().putString("hosts_data", HostsEngine.blocked.joinToString("\n")).apply()
  toast(HostsEngine.stats())
}

fun MainActivity.tabMenu(t: Tab, anchor: View, changed: () -> Unit) {
  val names = listOf("Reload", "Duplicate", "Bookmark", "Copy URL", "Share",
    "Set group", "Remove from group", "Close", "Close other tabs", "Select tabs")
  PopupMenu(this, anchor).apply {
    names.forEachIndexed { i, n -> menu.add(0, i, i, n) }
    setOnMenuItemClickListener {
      when (it.itemId) {
        0 -> t.s.reload()
        1 -> newTab(t.url.ifEmpty { null }, t.private)
        2 -> if (t.url.isNotEmpty()) { add("marks", t.url); toast("Saved") }
        3 -> getSystemService(ClipboardManager::class.java)
          .setPrimaryClip(ClipData.newPlainText("url", t.url))
        4 -> share(t.url)
        5 -> ask("Group name") { n -> groups[t] = n; t.group = n; t.solo = false; refreshTabStrip(); changed() }
        6 -> { groups.remove(t); t.group = ""; t.solo = true; refreshTabStrip() }
        7 -> closeTab(tabs.indexOf(t))
        9 -> pickTabs(t)
        8 -> {
          show(tabs.indexOf(t))
          tabs.filter { o -> o !== t }.forEach { o -> closeTab(tabs.indexOf(o)) }
        }
      }
      if (it.itemId != 5) changed()
      true
    }
  }.show()
}
