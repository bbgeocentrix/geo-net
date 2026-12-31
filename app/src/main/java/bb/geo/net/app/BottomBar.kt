package bb.geo.net.app

import android.content.ClipData
import android.content.ClipboardManager
import android.view.View
import android.widget.LinearLayout
import android.widget.PopupMenu

class Act(val name: String, val icon: Int, val hold: (() -> Unit)? = null, val run: () -> Unit)

fun MainActivity.actions() = listOf(
  Act("Back", R.drawable.ic_back, { historyNav(true) }) { tab.s.goBack() },
  Act("Forward", R.drawable.ic_forward, { historyNav(false) }) { tab.s.goForward() },
  Act("Bookmarks", R.drawable.ic_bookmark) { saved("marks") },
  Act("Home", R.drawable.ic_home) { goHome() },
  Act("History", R.drawable.ic_history) { saved("history") },
  Act("Mini menu", R.drawable.ic_menu) { miniMenu() },
  Act("New tab", R.drawable.ic_add) { newTab() },
  Act("Private tab", R.drawable.ic_incognito) { newTab(private = true) },
  Act("Reload", R.drawable.ic_refresh) { tab.s.reload() },
  Act("Share", R.drawable.ic_share) { share(tab.url) },
  Act("Add bookmark", R.drawable.ic_star) { if (tab.url.isNotEmpty()) { add("marks", tab.url); toast("Saved") } },
  Act("Download media", R.drawable.ic_download) { downloadMedia() },
  Act("Extension store", R.drawable.ic_extension) { extensionStore() },
  Act("Extension manager", R.drawable.ic_extension) { extensionManager() },
  Act("Block common ads", R.drawable.ic_shield) { blockCommonAds() },
  Act("Tools", R.drawable.ic_tools) { tools() },
  Act("Extras", R.drawable.ic_plus) { extrasMenu() }
)

val barDefault = listOf("Back", "Forward", "Bookmarks", "Home", "History", "Mini menu")
val miniDefault = listOf("New tab", "Private tab", "Add bookmark", "Download media",
  "Extension store", "Extension manager", "Block common ads", "Tools", "Extras")

fun MainActivity.order(key: String, def: List<String>) =
  prefs.getString(key, null)?.split("|")?.filter { it.isNotEmpty() } ?: def

fun MainActivity.bottomBar(): LinearLayout {
  val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
  val all = actions()
  (order("bar_order", barDefault) + "Mini menu").distinct().forEach { n ->
    val a = all.find { it.name == n } ?: return@forEach
    val b = iconBtn(a.icon, a.name) { a.run() }
    a.hold?.let { h -> b.setOnLongClickListener { h(); true } }
    row.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
  }
  return row
}

fun MainActivity.goHome() {
  val home = prefs.getString("home", "about:blank") ?: "about:blank"
  tab.s.loadUri(home)
  if (home == "about:blank") showHomeDashboard()
}

fun MainActivity.miniMenu() {
  val names = order("mini_order", miniDefault) + "Customize"
  dropdown(names, lpX, lpY) { i ->
    if (i == names.lastIndex) customizeUi() else actions().find { it.name == names[i] }?.run?.invoke()
  }
}

fun MainActivity.extensionStore() {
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
    "Set group", "Remove from group", "Close", "Close other tabs")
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
