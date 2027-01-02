package bb.geo.net.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import android.view.WindowManager
import android.widget.LinearLayout
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoRuntimeSettings
import java.io.File

fun MainActivity.flag(k: String, def: Boolean = false) = prefs.getBoolean(k, def)
private fun MainActivity.flipPref(k: String, def: Boolean = false) {
  prefs.edit().putBoolean(k, !flag(k, def)).apply(); applyExtras()
}
private fun mark(on: Boolean) = if (on) " (on)" else " (off)"
fun MainActivity.copyText(t: String) {
  getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("text", t)); toast("Copied")
}

fun MainActivity.applyExtras() {
  val s = runtime.settings
  s.setAllowInsecureConnections(if (flag("https_only")) GeckoRuntimeSettings.HTTPS_ONLY else GeckoRuntimeSettings.ALLOW_ALL)
  s.javaScriptEnabled = !flag("js_off")
  s.setForceUserScalableEnabled(flag("force_zoom"))
  if (flag("strict_etp")) s.contentBlocking.setEnhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.STRICT)
  val size = prefs.getInt("font_pct", 100)
  if (size != 100) { s.automaticFontSizeAdjustment = false; s.fontSizeFactor = size / 100f }
  if (flag("secure_screen")) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
  else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
  if (flag("keep_on")) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
  else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
}

fun MainActivity.extrasMenu(): Unit = list("Extras", listOf("Script store", "Injector", "Download boost",
  "Batch download", "Security", "Permissions", "Page tools", "Customize UI", "Download media")) {
  when (it) {
    0 -> scriptStore()
    1 -> injector()
    2 -> boost()
    3 -> ask("Links separated by spaces") { t ->
      t.split(Regex("\\s+")).filter { u -> u.startsWith("http") }.forEach { u -> managed(u) }
    }
    4 -> securityMenu()
    5 -> permissionMenu()
    6 -> pageTools()
    7 -> customizeUi()
    8 -> downloadMedia()
  }
}

private val storeScripts = listOf(
  "Dark page" to "document.documentElement.style.filter='invert(1) hue-rotate(180deg)';",
  "Allow copy and select" to "['copy','contextmenu','selectstart'].forEach(e=>document.addEventListener(e,v=>v.stopPropagation(),true));document.body.style.userSelect='text';",
  "Remove overlays" to "document.querySelectorAll('body *').forEach(e=>{if(getComputedStyle(e).position=='fixed')e.remove()});document.body.style.overflow='auto';",
  "Auto scroll" to "setInterval(()=>scrollBy(0,1),30);",
  "Highlight links" to "document.querySelectorAll('a').forEach(a=>a.style.outline='1px solid orange');",
  "Hide images" to "document.querySelectorAll('img,video').forEach(e=>e.style.visibility='hidden');",
  "Speed up videos 2x" to "document.querySelectorAll('video').forEach(v=>v.playbackRate=2);",
  "Loop videos" to "document.querySelectorAll('video').forEach(v=>v.loop=true);",
  "Video controls" to "document.querySelectorAll('video').forEach(v=>v.controls=true);",
  "Readable text" to "document.body.style.cssText+=';font-size:18px;line-height:1.7';",
  "Back to top" to "scrollTo({top:0,behavior:'smooth'});",
  "Show passwords" to "document.querySelectorAll('input[type=password]').forEach(e=>e.type='text');"
)

private val storeAddons = listOf(
  "uBlock Origin" to "ublock-origin", "Dark Reader" to "darkreader", "SponsorBlock" to "sponsorblock",
  "Privacy Badger" to "privacy-badger17", "ClearURLs" to "clearurls", "Violentmonkey" to "violentmonkey",
  "Return YouTube Dislikes" to "return-youtube-dislikes", "Decentraleyes" to "decentraleyes",
  "I don't care about cookies" to "i-dont-care-about-cookies", "Background video play" to "video-background-play-fix"
)

fun MainActivity.scriptStore(): Unit {
  list("Scripts and extensions", storeAddons.map { "Extension: ${it.first}" } + storeScripts.map { "Script: ${it.first}" }) { i ->
    if (i < storeAddons.size) install("https://addons.mozilla.org/firefox/downloads/latest/${storeAddons[i].second}/latest.xpi")
    else {
      val s = storeScripts[i - storeAddons.size]
      list(s.first, listOf("Run now", "Add to my scripts")) { a ->
        if (a == 0) injectScript(s.second)
        else { saveScripts(loadScripts().filter { p -> p.first != s.first } + s); toast("Added") }
      }
    }
  }
}

fun MainActivity.injector() = list("Injector", listOf("Run JavaScript", "Add CSS")) { i ->
  if (i == 0) ask("JavaScript") { injectScript(it) }
  else ask("CSS rules") {
    val css = org.json.JSONObject.quote(it)
    injectScript("var s=document.createElement('style');s.textContent=$css;document.head.appendChild(s);")
  }
}

fun MainActivity.boost() = list("Split download", listOf(
  "Connections (now ${prefs.getInt("conns", CONNS_DEFAULT)})", "Split files larger than ${prefs.getInt("split_mb", 1)} MB"
)) { i ->
  val v = if (i == 0) CONNS else listOf(1, 5, 20, 100)
  list("Choose", v.map { "$it" }) { prefs.edit().putInt(if (i == 0) "conns" else "split_mb", v[it]).apply() }
}

fun MainActivity.downloadMedia() {
  val media = foundFiles.filter { it.kind != "stream" }
  if (media.isEmpty()) { toast("No media found yet. Play or scroll the page first."); return }
  list("Media (${media.size})", listOf("Download all") + media.map { "${it.kind}: ${it.url.take(60)}" }) { i ->
    if (i == 0) media.forEach { managed(it.url) } else managed(media[i - 1].url)
  }
}

fun MainActivity.securityMenu() = list("Security", listOf(
  "HTTPS only" + mark(flag("https_only")), "Strict tracking protection" + mark(flag("strict_etp")),
  "Block screenshots" + mark(flag("secure_screen")), "Disable JavaScript" + mark(flag("js_off"))
)) {
  flipPref(listOf("https_only", "strict_etp", "secure_screen", "js_off")[it])
  toast("Saved. Restart if turning strict protection off")
}

fun MainActivity.permissionMenu() {
  val p = listOf("Camera" to Manifest.permission.CAMERA, "Microphone" to Manifest.permission.RECORD_AUDIO,
    "Location" to Manifest.permission.ACCESS_FINE_LOCATION, "Notifications" to "android.permission.POST_NOTIFICATIONS")
  list("Permissions", p.map { it.first } + "Open app settings") {
    if (it < p.size) requestPermissions(arrayOf(p[it].second), 90)
    else startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
  }
}

fun MainActivity.pageTools() = list("Page tools", listOf("Save page as PDF", "Text size",
  "Force zoom" + mark(flag("force_zoom")), "View source")) { i ->
  when (i) {
    0 -> tab.s.saveAsPdf().accept { input ->
      val f = File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "page-${System.currentTimeMillis()}.pdf")
      Thread {
        input?.use { a -> f.outputStream().use { b -> a.copyTo(b) } }
        runOnUiThread { toast("Saved: ${f.path}") }
      }.start()
    }
    1 -> listOf(80, 100, 120, 150).let { v ->
      list("Text size", v.map { "$it%" }) {
        prefs.edit().putInt("font_pct", v[it]).apply(); applyExtras()
        if (v[it] == 100) runtime.settings.fontSizeFactor = 1f
      }
    }
    2 -> flipPref("force_zoom")
    3 -> newTab("view-source:" + tab.url)
  }
}

val topNames = listOf("Site info", "Bookmark and downloads", "Address", "Search engine", "Reload", "Menu")

fun MainActivity.arrangeTop(top: LinearLayout) {
  val views = (0 until top.childCount).map { top.getChildAt(it) }
    .associateBy { it.contentDescription?.toString() ?: "Address" }
  top.removeAllViews()
  val extra = actions()
  val names = (order("top_order", topNames) + "Address" + "Menu").distinct().toMutableList()
  names.removeAll(listOf("Extensions", "Passkeys and passwords"))
  val at = names.indexOf("Reload").let { if (it < 0) names.indexOf("Menu") else it + 1 }
  names.addAll(at, listOf("Extensions"))
  // Bookmark star on the left of the address bar.
  if ("Add bookmark" !in names) names.add(names.indexOf("Address"), "Add bookmark")
  names.forEach { n ->
    val v = views[n] ?: extra.find { it.name == n }?.let { a -> iconBtn(a.icon, a.name) { a.run() } }
    v?.let { top.addView(it) }
    if (n == "Extensions") {
      val row = LinearLayout(this)
      pinRow = row
      val max = (80 * resources.displayMetrics.density).toInt()
      val scroll = object : android.widget.HorizontalScrollView(this) {
        override fun onMeasure(w: Int, h: Int) =
          super.onMeasure(android.view.View.MeasureSpec.makeMeasureSpec(max, android.view.View.MeasureSpec.AT_MOST), h)
      }
      scroll.addView(row)
      top.addView(scroll, LinearLayout.LayoutParams(-2, -2))
    }
  }
  drawPins()
}

fun MainActivity.customizeUi(): Unit = list("Customize", listOf("Top bar", "Bottom bar", "Mini menu",
  "Keep screen on" + mark(flag("keep_on")), "Reset all")) { i ->
  val all = actions().map { it.name }
  when (i) {
    0 -> editOrder("top_order", topNames, (topNames + all).distinct())
    1 -> editOrder("bar_order", barDefault, all)
    2 -> editOrder("mini_order", miniDefault, all)
    3 -> flipPref("keep_on")
    4 -> { prefs.edit().remove("top_order").remove("bar_order").remove("mini_order").apply(); recreate() }
  }
}

fun MainActivity.editOrder(key: String, def: List<String>, all: List<String>) {
  val cur = order(key, def).toMutableList()
  fun save() {
    prefs.edit().putString(key, cur.joinToString("|")).apply()
    editOrder(key, def, all)
  }
  list("Tap an item to change", cur + "Add item" + "Done") { i ->
    val rest = all.filter { it !in cur }
    when {
      i == cur.size ->
        if (key != "mini_order" && cur.size >= 8) toast("This bar holds 8 items. Remove one first.")
        else if (rest.isEmpty()) toast("Everything is already added")
        else list("Add", rest) { cur.add(rest[it]); save() }
      i > cur.size -> recreate()
      else -> list(cur[i], listOf("Move up", "Move down", "Remove", "Replace")) { a ->
        when (a) {
          0 -> { if (i > 0) java.util.Collections.swap(cur, i, i - 1); save() }
          1 -> { if (i < cur.lastIndex) java.util.Collections.swap(cur, i, i + 1); save() }
          2 -> { cur.removeAt(i); save() }
          3 -> list("Replace with", rest) { cur[i] = rest[it]; save() }
        }
      }
    }
  }
}

val extraPressItems = listOf("Open in background", "Copy domain", "Copy as HTML link", "Open image/source", "Search image (Google)")

fun MainActivity.extraPress(name: String, u: String, src: String?) {
  when (name) {
    extraPressItems[0] -> {
      val t = create(false); t.s.open(runtime); tabs.add(t); t.s.loadUri(u); t.s.setActive(false); refreshTabStrip()
    }
    extraPressItems[1] -> copyText(Uri.parse(u).host ?: u)
    extraPressItems[2] -> copyText("<a href=\"$u\">$u</a>")
    extraPressItems[3] -> newTab(src ?: u)
    extraPressItems[4] -> newTab("https://lens.google.com/uploadbyurl?url=" + Uri.encode(src ?: u))
  }
}
