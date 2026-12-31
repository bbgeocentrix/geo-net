package bb.geo.net.app

import android.content.*
import android.net.Uri
import android.view.View
import android.view.WindowManager
import org.mozilla.geckoview.GeckoRuntimeSettings as G

val menuIcons = intArrayOf(
  R.drawable.m_0, R.drawable.m_1, R.drawable.m_2, R.drawable.m_3, R.drawable.m_4, R.drawable.m_5, R.drawable.m_6, R.drawable.m_7, R.drawable.m_8, R.drawable.m_9, R.drawable.m_10, R.drawable.m_11, R.drawable.m_12, R.drawable.m_13, R.drawable.m_14, R.drawable.m_15, R.drawable.m_16, R.drawable.m_17, R.drawable.m_18, R.drawable.m_19, R.drawable.m_20, R.drawable.m_21, R.drawable.m_22, R.drawable.m_23, R.drawable.m_24, R.drawable.m_25, R.drawable.m_26, R.drawable.m_27, R.drawable.m_28, R.drawable.m_29, R.drawable.m_30, R.drawable.m_31, R.drawable.m_32, R.drawable.m_33, R.drawable.m_34, R.drawable.m_35, R.drawable.m_36, R.drawable.m_37, R.drawable.m_38, R.drawable.m_39, R.drawable.m_40, R.drawable.m_41, R.drawable.m_42)

private fun MainActivity.copy(t: String) {
  getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("url", t)); toast("Copied")
}
private fun MainActivity.togglePlus(key: String, def: Boolean = false): Boolean {
  val v = !prefs.getBoolean(key, def); prefs.edit().putBoolean(key, v).apply()
  toast(if (v) "On" else "Off"); applyPlus(); return v
}

fun MainActivity.applyPlus() {
  val s = runtime.settings
  s.javaScriptEnabled = !prefs.getBoolean("js_off", false)
  s.setAllowInsecureConnections(if (prefs.getBoolean("https_only", false)) G.HTTPS_ONLY else G.ALLOW_ALL)
  s.preferredColorScheme = if (prefs.getBoolean("web_dark", false)) G.COLOR_SCHEME_DARK else G.COLOR_SCHEME_SYSTEM
  s.remoteDebuggingEnabled = prefs.getBoolean("debug", false)
  if (prefs.getBoolean("awake", false)) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
  else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
  (tabStrip.parent as View).visibility =
    if (prefs.getBoolean("hide_tabs", false)) View.GONE else View.VISIBLE
}

val plusScripts = listOf(
  "Dark page" to "document.documentElement.style.filter='invert(1) hue-rotate(180deg)'",
  "Force zoom" to "document.querySelectorAll('meta[name=viewport]').forEach(m=>m.content='width=device-width,user-scalable=yes')",
  "Allow copy/select" to "document.querySelectorAll('*').forEach(e=>{e.style.userSelect='text';e.oncopy=null;e.oncontextmenu=null})",
  "Remove overlays" to "document.querySelectorAll('body *').forEach(e=>{var s=getComputedStyle(e);if(s.position=='fixed'&&+s.zIndex>99)e.remove()});document.body.style.overflow='auto'",
  "Reader text" to "document.querySelectorAll('aside,nav,iframe,footer').forEach(e=>e.remove());document.body.style.cssText='max-width:40em;margin:auto;padding:16px;line-height:1.7'",
  "Stop autoplay" to "document.querySelectorAll('video,audio').forEach(v=>{v.autoplay=false;v.pause()})",
  "Auto scroll" to "setInterval(()=>scrollBy(0,1),30)",
  "Go to top" to "scrollTo(0,0)")

val plusHosts = listOf("doubleclick.net", "googlesyndication.com", "googleadservices.com", "adnxs.com",
  "adsrvr.org", "taboola.com", "outbrain.com", "popads.net", "propellerads.com", "scorecardresearch.com")

fun MainActivity.plusMenu() = gridMenu("Extra Plus", listOf(
  "Page scripts / Injector", "Add extra block hosts", "JavaScript on/off", "HTTPS only on/off",
  "Web dark mode on/off", "Web debugging on/off", "Text size", "Keep screen awake", "Hide tab bar",
  "Download from link", "Download this page", "Pause all downloads", "Resume all downloads",
  "App permissions", "Hide menu item", "Show all menu items", "Allow background run"
)) { i ->
  when (i) {
    0 -> list("Scripts", plusScripts.map { it.first }) { injectScript(plusScripts[it].second) }
    1 -> {
      val all = ((prefs.getString("hosts_data", "") ?: "").lines().filter { it.isNotBlank() } + plusHosts).distinct()
      prefs.edit().putString("hosts_data", all.joinToString("\n")).apply()
      HostsEngine.blocked.addAll(plusHosts); toast("${plusHosts.size} hosts added")
    }
    2 -> { togglePlus("js_off"); tab.s.reload() }
    3 -> togglePlus("https_only")
    4 -> togglePlus("web_dark")
    5 -> togglePlus("debug")
    6 -> list("Text size", listOf("80%", "100%", "130%", "160%")) {
      runtime.settings.automaticFontSizeAdjustment = false
      runtime.settings.fontSizeFactor = floatArrayOf(0.8f, 1f, 1.3f, 1.6f)[it]
    }
    7 -> togglePlus("awake")
    8 -> togglePlus("hide_tabs")
    9 -> ask("File link") { if (it.startsWith("http")) managed(it) }
    10 -> if (tab.url.startsWith("http")) managed(tab.url)
    11 -> jobs.filter { it.state == "running" }.forEach { it.state = "paused" }
    12 -> jobs.filter { it.state == "paused" || it.state == "failed" }.forEach { it.start(this) }
    13 -> startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    14 -> list("Hide", menuNames.filter { it != "Extra Plus" }) {
      val n = menuNames.filter { m -> m != "Extra Plus" }[it]
      prefs.edit().putStringSet("hidden", hiddenMenu() + n).apply()
    }
    15 -> prefs.edit().remove("hidden").apply()
    16 -> try { startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
      catch (_: Exception) { toast("Open battery settings for GEO-NET") }
  }
}

fun MainActivity.hiddenMenu(): Set<String> = prefs.getStringSet("hidden", emptySet()) ?: emptySet()

fun MainActivity.moreActions(u: String, src: String?) {
  val img = src ?: u
  list("More actions", listOf("Copy clean link (no tracking)", "Copy site name", "Open archived page",
    "Copy image / media link", "Open image / media in new tab", "Search image on Bing", "Search image on TinEye")) { i ->
    when (i) {
      0 -> {
        val x = Uri.parse(u)
        if (!x.isHierarchical) copy(u) else {
          val b = x.buildUpon().clearQuery()
          x.queryParameterNames.filterNot { it.startsWith("utm_") || it == "fbclid" || it == "gclid" }
            .forEach { k -> x.getQueryParameters(k).forEach { b.appendQueryParameter(k, it) } }
          copy(b.build().toString())
        }
      }
      1 -> copy(Uri.parse(u).host ?: u)
      2 -> newTab("https://web.archive.org/web/" + u)
      3 -> copy(img)
      4 -> newTab(img)
      5 -> newTab("https://www.bing.com/images/search?view=detailv2&iss=sbi&q=imgurl:" + Uri.encode(img))
      6 -> newTab("https://tineye.com/search?url=" + Uri.encode(img))
    }
  }
}
