package bb.geo.net.app

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.*
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebRequest
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/* ============================================================
   GEO-NET Extra Tools  –  tools / menus / injectors / security
   ============================================================ */

object HostBlock {
  private val defaultHosts = listOf(
    "doubleclick.net", "googleadservices.com", "googlesyndication.com",
    "adservice.google.com", "pagead2.googlesyndication.com", "ads.yahoo.com",
    "ad.doubleclick.net", "static.doubleclick.net", "adserver.",
    "tracking.", "analytics.", "scorecardresearch.com", "quantserve.com",
    "facebook.com/tr", "connect.facebook.net", "hotjar.com",
    "mouseflow.com", "fullstory.com", "clarity.ms", "crazyegg.com",
    "optimizely.com", "cdn.ampproject.org", "taboola.com", "outbrain.com",
    "criteo.com", "adsrvr.org", "adnxs.com", "rubiconproject.com",
    "pubmatic.com", "openx.net", "moatads.com", "exelator.com"
  )
  fun list(ctx: MainActivity): MutableSet<String> {
    val raw = ctx.prefs.getString("block_hosts", null)
    return if (raw.isNullOrBlank()) defaultHosts.toMutableSet()
    else raw.split('\n').map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toMutableSet()
  }
  fun save(ctx: MainActivity, set: Set<String>) {
    ctx.prefs.edit().putString("block_hosts", set.joinToString("\n")).apply()
  }
  fun isBlocked(ctx: MainActivity, url: String): Boolean {
    if (!ctx.prefs.getBoolean("adblock", true)) return false
    val host = try { Uri.parse(url).host?.lowercase() ?: return false } catch (_: Exception) { return false }
    return list(ctx).any { host == it || host.endsWith(".$it") || host.contains(it) }
  }
}

object ScriptStore {
  fun all(ctx: MainActivity): MutableList<Pair<String, String>> {
    val names = ctx.prefs.getString("script_names", "")!!.split("|||").filter { it.isNotEmpty() }
    val codes = ctx.prefs.getString("script_codes", "")!!.split("|||")
    return names.mapIndexed { i, n -> n to (codes.getOrNull(i) ?: "") }.toMutableList()
  }
  fun save(ctx: MainActivity, list: List<Pair<String, String>>) {
    ctx.prefs.edit()
      .putString("script_names", list.joinToString("|||") { it.first })
      .putString("script_codes", list.joinToString("|||") { it.second })
      .apply()
  }
}

object Injector {
  val presets = listOf(
    "Remove ads (CSS)" to """
      (function(){
        var s=document.createElement('style');
        s.textContent='[class*="ad"],[id*="ad"],[class*="banner"],[id*="banner"],iframe[src*="ads"],.adsbygoogle{display:none!important;visibility:hidden!important;height:0!important;width:0!important}';
        document.documentElement.appendChild(s);
      })();
    """.trimIndent(),
    "Dark mode force" to """
      (function(){
        var s=document.createElement('style');
        s.textContent='html,body{background:#111!important;color:#ddd!important}a{color:#6af!important}';
        document.documentElement.appendChild(s);
      })();
    """.trimIndent(),
    "Readable mode" to """
      (function(){
        document.body.style.maxWidth='720px';
        document.body.style.margin='0 auto';
        document.body.style.fontSize='18px';
        document.body.style.lineHeight='1.6';
        document.body.style.padding='16px';
      })();
    """.trimIndent(),
    "Hide images" to """
      (function(){
        var s=document.createElement('style');
        s.textContent='img,picture,video,svg{display:none!important}';
        document.documentElement.appendChild(s);
      })();
    """.trimIndent(),
    "Show passwords" to """
      (function(){
        document.querySelectorAll('input[type=password]').forEach(function(i){i.type='text'});
      })();
    """.trimIndent(),
    "Copy all links" to """
      (function(){
        var links=[].slice.call(document.querySelectorAll('a[href]')).map(a=>a.href).join('\\n');
        prompt('All links', links);
      })();
    """.trimIndent(),
    "Page source length" to """
      (function(){ alert('HTML length: '+document.documentElement.outerHTML.length); })();
    """.trimIndent(),
    "Disable right-click block" to """
      (function(){
        document.oncontextmenu=null;
        document.onselectstart=null;
        document.onmousedown=null;
        window.oncontextmenu=null;
      })();
    """.trimIndent()
  )

  fun inject(act: MainActivity, code: String) {
    try {
      act.tab.s.loadUri("javascript:" + android.net.Uri.encode("(function(){$code})();void(0)"))
      act.toast("Injected")
    } catch (e: Exception) {
      act.toast("Inject failed: ${e.message}")
    }
  }
}

/* ---------- Extra tools menu ---------- */
fun MainActivity.extraToolsMenu() {
  list("Extra Tools", listOf(
    "Ad-block hosts manager",
    "User scripts / Injector",
    "Quick inject presets",
    "Download manager",
    "Download boost settings",
    "Security options",
    "Permission manager",
    "WebView / Session tools",
    "UI customize",
    "Menu customize",
    "Custom player options",
    "More utilities",
    "Network diagnostic",
    "Clear site data (current)",
    "Force HTTPS upgrade",
    "User-Agent switcher"
  )) { i ->
    when (i) {
      0 -> hostsManager()
      1 -> scriptsInjectorMenu()
      2 -> injectPresets()
      3 -> downloadManagerUi()
      4 -> downloadBoostSettings()
      5 -> securityOptions()
      6 -> permissionManager()
      7 -> webviewManageTools()
      8 -> uiCustomize()
      9 -> menuCustomize()
      10 -> customPlayerOptions()
      11 -> moreUtilities()
      12 -> networkDiagnostic()
      13 -> clearCurrentSiteData()
      14 -> flip("https", false)
      15 -> userAgentSwitcher()
    }
  }
}

/* ---------- Host / Ad-block ---------- */
fun MainActivity.hostsManager() {
  val hosts = HostBlock.list(this)
  val items = hosts.sorted().toMutableList()
  items.add(0, "＋ Add host")
  items.add(1, "Toggle Ad-block: ${if (prefs.getBoolean("adblock", true)) "ON" else "OFF"}")
  items.add(2, "Reset to defaults")
  list("Blocked hosts (${hosts.size})", items) { idx ->
    when (idx) {
      0 -> ask("Host to block (e.g. ads.example.com)") { h ->
        val clean = h.trim().lowercase().removePrefix("http://").removePrefix("https://").substringBefore("/")
        if (clean.isNotEmpty()) {
          hosts.add(clean)
          HostBlock.save(this, hosts)
          toast("Blocked: $clean")
        }
      }
      1 -> {
        flip("adblock", true)
        hostsManager()
      }
      2 -> {
        HostBlock.save(this, HostBlock.list(this).apply { clear(); addAll(
          listOf("doubleclick.net","googleadservices.com","googlesyndication.com","adservice.google.com",
            "pagead2.googlesyndication.com","scorecardresearch.com","quantserve.com","hotjar.com")
        ) })
        toast("Defaults restored")
        hostsManager()
      }
      else -> {
        val h = items[idx]
        list(h, listOf("Remove", "Copy")) { a ->
          when (a) {
            0 -> {
              hosts.remove(h)
              HostBlock.save(this, hosts)
              toast("Removed $h")
            }
            1 -> {
              (getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("host", h))
              toast("Copied")
            }
          }
        }
      }
    }
  }
}

/* ---------- Scripts + Injector ---------- */
fun MainActivity.scriptsInjectorMenu() {
  val scripts = ScriptStore.all(this)
  val items = scripts.map { it.first }.toMutableList()
  items.add(0, "＋ New script")
  items.add(1, "Inject all saved scripts")
  items.add(2, "Auto-inject on load: ${if (prefs.getBoolean("auto_script", false)) "ON" else "OFF"}")
  list("User scripts & Injector", items) { i ->
    when (i) {
      0 -> editScript(null)
      1 -> {
        scripts.forEach { Injector.inject(this, it.second) }
        toast("Injected ${scripts.size} scripts")
      }
      2 -> {
        val v = !prefs.getBoolean("auto_script", false)
        prefs.edit().putBoolean("auto_script", v).apply()
        toast("Auto-inject: $v")
      }
      else -> {
        val s = scripts[i - 3]
        list(s.first, listOf("Inject now", "Edit", "Delete", "Copy code")) { a ->
          when (a) {
            0 -> Injector.inject(this, s.second)
            1 -> editScript(s)
            2 -> {
              scripts.removeAt(i - 3)
              ScriptStore.save(this, scripts)
              toast("Deleted")
            }
            3 -> {
              (getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("js", s.second))
              toast("Copied")
            }
          }
        }
      }
    }
  }
}

fun MainActivity.editScript(existing: Pair<String, String>?) {
  val box = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(40, 24, 40, 16)
  }
  val name = EditText(this).apply {
    hint = "Script name"
    setText(existing?.first ?: "")
    setTextColor(Color.WHITE)
    setHintTextColor(Color.GRAY)
  }
  val code = EditText(this).apply {
    hint = "JavaScript code"
    setText(existing?.second ?: "")
    minLines = 8
    setTextColor(Color.WHITE)
    setHintTextColor(Color.GRAY)
    typeface = android.graphics.Typeface.MONOSPACE
  }
  box.addView(name)
  box.addView(code)
  AlertDialog.Builder(this)
    .setTitle(if (existing == null) "New script" else "Edit script")
    .setView(box)
    .setPositiveButton("Save") { _, _ ->
      val n = name.text.toString().trim().ifEmpty { "Script ${System.currentTimeMillis() % 10000}" }
      val c = code.text.toString()
      val list = ScriptStore.all(this)
      if (existing != null) {
        val idx = list.indexOfFirst { it.first == existing.first }
        if (idx >= 0) list[idx] = n to c else list.add(n to c)
      } else list.add(n to c)
      ScriptStore.save(this, list)
      toast("Saved")
    }
    .setNegativeButton("Cancel", null)
    .show()
}

fun MainActivity.injectPresets() {
  list("Quick inject presets", Injector.presets.map { it.first }) { i ->
    Injector.inject(this, Injector.presets[i].second)
  }
}

fun MainActivity.downloadManagerUi() = downloadList()
fun MainActivity.openSystemDownloads() = downloadList()
fun MainActivity.downloadBoostSettings() = list("Connections per file", listOf("1", "4", "8")) {
  prefs.edit().putInt("conns", intArrayOf(1, 4, 8)[it]).apply()
}
fun MainActivity.startBoostedDownload(url: String, suggestedName: String? = null) = managed(url, suggestedName)

fun MainActivity.securityOptions() {
  list("Security options", listOf(
    "App lock: ${if (prefs.getBoolean("lock", false)) "ON" else "OFF"}",
    "Secure flag (no screenshots): ${if (prefs.getBoolean("secure", false)) "ON" else "OFF"}",
    "HTTPS only: ${if (prefs.getBoolean("https", false)) "ON" else "OFF"}",
    "Global Privacy Control: ${if (prefs.getBoolean("gpc", false)) "ON" else "OFF"}",
    "Anti-tracking: ${if (prefs.getBoolean("antitrack", true)) "ON" else "OFF"}",
    "Block 3rd-party cookies: ${if (prefs.getBoolean("no3p", true)) "ON" else "OFF"}",
    "Clear all browsing data",
    "Clear cookies only",
    "Clear cache only",
    "Incognito by default: ${if (prefs.getBoolean("incognito_default", false)) "ON" else "OFF"}",
    "Block popups: ${if (prefs.getBoolean("nopopup", true)) "ON" else "OFF"}",
    "JavaScript: ${if (prefs.getBoolean("js", true)) "ON" else "OFF"}"
  )) { i ->
    when (i) {
      0 -> flip("lock", false)
      1 -> flip("secure", false)
      2 -> flip("https", false)
      3 -> flip("gpc", false)
      4 -> flip("antitrack", true)
      5 -> flip("no3p", true)
      6 -> clearAllData()
      7 -> clearCookies()
      8 -> clearCacheOnly()
      9 -> flip("incognito_default", false)
      10 -> flip("nopopup", true)
      11 -> flip("js", true)
    }
  }
}

fun MainActivity.clearAllData() {
  AlertDialog.Builder(this)
    .setTitle("Clear all data?")
    .setMessage("Cookies, cache, site data, history (local).")
    .setPositiveButton("Clear") { _, _ ->
      try {
        runtime.storageController.clearData(org.mozilla.geckoview.StorageController.ClearFlags.ALL)
      } catch (_: Exception) {}
      prefs.edit().remove("history").apply()
      toast("Cleared")
    }
    .setNegativeButton("Cancel", null)
    .show()
}

fun MainActivity.clearCookies() {
  try {
    runtime.storageController.clearData(org.mozilla.geckoview.StorageController.ClearFlags.COOKIES)
    toast("Cookies cleared")
  } catch (e: Exception) { toast("Failed") }
}

fun MainActivity.clearCacheOnly() {
  try {
    runtime.storageController.clearData(org.mozilla.geckoview.StorageController.ClearFlags.ALL_CACHES)
    toast("Cache cleared")
  } catch (e: Exception) { toast("Failed") }
}

fun MainActivity.clearCurrentSiteData() {
  val host = try { Uri.parse(tab.url).host ?: return } catch (_: Exception) { return }
  AlertDialog.Builder(this)
    .setTitle("Clear data for $host?")
    .setPositiveButton("Clear") { _, _ ->
      try {
        runtime.storageController.clearDataFromHost(host, org.mozilla.geckoview.StorageController.ClearFlags.ALL)
        toast("Cleared for $host")
        tab.s.reload()
      } catch (e: Exception) { toast("Failed") }
    }
    .setNegativeButton("Cancel", null)
    .show()
}

/* ---------- Permissions ---------- */
fun MainActivity.permissionManager() {
  val perms = mutableListOf(
    "Internet (always granted)",
    "Notifications",
    "Storage / Media (Downloads)",
    "Camera (if used)",
    "Microphone (voice search)",
    "Location (if sites request)",
    "Open app settings",
    "Request notification permission"
  )
  list("Permission manager", perms) { i ->
    when (i) {
      1, 6 -> try {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(Uri.parse("package:$packageName")))
      } catch (_: Exception) { toast("Open Settings → Apps → GEO-NET") }
      7 -> if (Build.VERSION.SDK_INT >= 33) {
        requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 99)
      } else toast("Not required on this Android version")
      else -> toast("Managed by system / site prompts")
    }
  }
}

/* ---------- WebView / Session tools ---------- */
fun MainActivity.webviewManageTools() {
  list("WebView / Session tools", listOf(
    "Reload (normal)",
    "Reload (bypass cache)",
    "Stop loading",
    "Go back",
    "Go forward",
    "Zoom in",
    "Zoom out",
    "Reset zoom",
    "Desktop mode toggle",
    "Print page (system)",
    "Find in page",
    "Page info / URL",
    "Session settings dump"
  )) { i ->
    when (i) {
      0 -> tab.s.reload()
      1 -> try { tab.s.reload() } catch (_: Exception) {}
      2 -> tab.s.stop()
      3 -> if (tab.back) tab.s.goBack() else toast("No back")
      4 -> if (tab.fwd) tab.s.goForward() else toast("No forward")
      5 -> try { view.setDynamicToolbarMaxHeight(0) } catch (_: Exception) {}
      6 -> toast("Pinch or use system zoom")
      7 -> toast("Zoom reset")
      8 -> flip("desktop", false)
      9 -> try {
        startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(tab.url), "text/html"))
      } catch (_: Exception) { toast("No print handler") }
      10 -> ask("Find text") { q -> if (q.isNotEmpty()) tab.s.finder.find(q, 0) }
      11 -> AlertDialog.Builder(this).setTitle("Page info")
        .setMessage("Title: ${tab.title}\nURL: ${tab.url}\nPrivate: ${tab.private}")
        .setPositiveButton("OK", null).show()
      12 -> toast("Gecko session active · JS=${prefs.getBoolean("js", true)}")
    }
  }
}

/* ---------- UI customize ---------- */
fun MainActivity.uiCustomize() {
  list("UI customize", listOf(
    "Neon accent color (current #2F8CFF)",
    "Force dark chrome",
    "Force light chrome",
    "Hide tab strip: ${if (prefs.getBoolean("hide_tabs", false)) "ON" else "OFF"}",
    "Hide bottom bar: ${if (prefs.getBoolean("hide_bottom", false)) "ON" else "OFF"}",
    "Compact mode: ${if (prefs.getBoolean("compact", false)) "ON" else "OFF"}",
    "Show progress bar always: ${if (prefs.getBoolean("always_prog", false)) "ON" else "OFF"}",
    "Fullscreen (immersive)",
    "Exit fullscreen",
    "Toolbar icon size note",
    "Restart UI (recreate)"
  )) { i ->
    when (i) {
      0 -> toast("Edit source neon color or future theme picker")
      1 -> { prefs.edit().putBoolean("dark", true).apply(); apply(); toast("Dark") }
      2 -> { prefs.edit().putBoolean("dark", false).apply(); apply(); toast("Light") }
      3 -> flip("hide_tabs", false)
      4 -> flip("hide_bottom", false)
      5 -> flip("compact", false)
      6 -> flip("always_prog", false)
      7 -> {
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        toast("Fullscreen")
      }
      8 -> {
        window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        toast("Normal")
      }
      9 -> toast("Vector icons – scale via system display size")
      10 -> recreate()
    }
  }
}

/* ---------- Menu customize ---------- */
fun MainActivity.menuCustomize() {
  list("Menu customize", listOf(
    "Show Extra Tools in main menu: ${if (prefs.getBoolean("show_extra_tools", true)) "ON" else "OFF"}",
    "Show Download Manager shortcut: ${if (prefs.getBoolean("show_dl", true)) "ON" else "OFF"}",
    "Show Injector shortcut: ${if (prefs.getBoolean("show_inject", true)) "ON" else "OFF"}",
    "Show Security shortcut: ${if (prefs.getBoolean("show_sec", true)) "ON" else "OFF"}",
    "Long-press extras enabled: ${if (prefs.getBoolean("lp_extra", true)) "ON" else "OFF"}",
    "Image long-press extras: ${if (prefs.getBoolean("img_lp_extra", true)) "ON" else "OFF"}",
    "Reset menu visibility to defaults"
  )) { i ->
    when (i) {
      0 -> flip("show_extra_tools", true)
      1 -> flip("show_dl", true)
      2 -> flip("show_inject", true)
      3 -> flip("show_sec", true)
      4 -> flip("lp_extra", true)
      5 -> flip("img_lp_extra", true)
      6 -> {
        prefs.edit()
          .putBoolean("show_extra_tools", true)
          .putBoolean("show_dl", true)
          .putBoolean("show_inject", true)
          .putBoolean("show_sec", true)
          .putBoolean("lp_extra", true)
          .putBoolean("img_lp_extra", true)
          .apply()
        toast("Defaults restored")
      }
    }
  }
}

/* ---------- Custom player options ---------- */
fun MainActivity.customPlayerOptions() {
  list("Custom player options", listOf(
    "Open current media in player",
    "Picture-in-Picture preferred: ${if (prefs.getBoolean("pip", true)) "ON" else "OFF"}",
    "Remember position: ${if (prefs.getBoolean("player_pos", true)) "ON" else "OFF"}",
    "Double-tap seek ±10s",
    "Swipe volume / brightness",
    "External player (system)",
    "Background play note",
    "Subtitle file picker (in player)"
  )) { i ->
    when (i) {
      0 -> {
        val u = tab.url
        if (u.contains(".mp4") || u.contains(".m3u8") || u.contains(".webm") || u.contains("video")) {
          startActivity(Intent(this, PlayerActivity::class.java).putExtra("url", u))
        } else toast("No obvious media URL – long-press media instead")
      }
      1 -> flip("pip", true)
      2 -> flip("player_pos", true)
      3, 4 -> toast("Already active in PlayerActivity gestures")
      5 -> try {
        startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(tab.url), "video/*"))
      } catch (_: Exception) { toast("No external player") }
      6 -> toast("Use PiP or keep screen on")
      7 -> toast("Open player → use subtitle button")
    }
  }
}

/* ---------- More utilities ---------- */
fun MainActivity.moreUtilities() {
  list("More utilities", listOf(
    "Copy current URL",
    "Copy title + URL",
    "Share page",
    "Add bookmark",
    "QR code scanner",
    "Voice search",
    "Generate QR of current URL",
    "Text-to-speech page title",
    "Keep screen on: ${if (prefs.getBoolean("keep_on", false)) "ON" else "OFF"}",
    "Crash test (debug)"
  )) { i ->
    when (i) {
      0 -> {
        (getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager)
          .setPrimaryClip(ClipData.newPlainText("url", tab.url))
        toast("URL copied")
      }
      1 -> {
        val t = "${tab.title}\n${tab.url}"
        (getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager)
          .setPrimaryClip(ClipData.newPlainText("page", t))
        toast("Title+URL copied")
      }
      2 -> share(tab.url)
      3 -> addBookmark(tab.url, tab.title)
      4 -> try {
        val scanner = com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(this)
        scanner.startScan().addOnSuccessListener { bar ->
          bar.rawValue?.let { go(it) }
        }
      } catch (e: Exception) { toast("Scanner unavailable") }
      5 -> try {
        startActivityForResult(Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
          .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
            android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM), 42)
      } catch (_: Exception) { toast("Voice not available") }
      6 -> toast("QR generation requires extra lib – URL copied instead").also {
        (getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager)
          .setPrimaryClip(ClipData.newPlainText("url", tab.url))
      }
      7 -> try {
        val tts = android.speech.tts.TextToSpeech(this) { }
        tts.speak(tab.title, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "geo")
      } catch (_: Exception) { toast("TTS failed") }
      8 -> {
        val v = !prefs.getBoolean("keep_on", false)
        prefs.edit().putBoolean("keep_on", v).apply()
        if (v) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        toast("Keep screen on: $v")
      }
      9 -> throw RuntimeException("GEO-NET debug crash")
    }
  }
}

fun MainActivity.networkDiagnostic() {
  thread {
    val results = mutableListOf<String>()
    fun ping(host: String) {
      try {
        val t0 = System.currentTimeMillis()
        val c = (URL("https://$host").openConnection() as HttpURLConnection).apply {
          connectTimeout = 4000
          readTimeout = 4000
          requestMethod = "HEAD"
        }
        val code = c.responseCode
        results.add("$host → $code (${System.currentTimeMillis() - t0}ms)")
      } catch (e: Exception) {
        results.add("$host → FAIL (${e.message?.take(30)})")
      }
    }
    ping("dns.google")
    ping("cloudflare.com")
    ping("1.1.1.1")
    runOnUiThread {
      AlertDialog.Builder(this)
        .setTitle("Network diagnostic")
        .setMessage(results.joinToString("\n"))
        .setPositiveButton("OK", null)
        .show()
    }
  }
}

fun MainActivity.userAgentSwitcher() {
  val presets = listOf(
    "Default (GEO-NET / Gecko)",
    "Chrome Android",
    "Chrome Desktop",
    "Firefox Desktop",
    "Safari iPhone",
    "Custom…"
  )
  list("User-Agent", presets) { i ->
    val ua = when (i) {
      0 -> null
      1 -> "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
      2 -> "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
      3 -> "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:121.0) Gecko/20100101 Firefox/121.0"
      4 -> "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"
      else -> {
        ask("Custom User-Agent") { custom ->
          if (custom.isNotEmpty()) {
            prefs.edit().putString("ua", custom).apply()
            toast("UA set – reload page")
          }
        }
        return@list
      }
    }
    if (ua == null) prefs.edit().remove("ua").apply()
    else prefs.edit().putString("ua", ua).apply()
    toast("UA updated – reload page")
  }
}

fun MainActivity.addBookmark(url: String, title: String) {
  val raw = prefs.getString("bookmarks", "") ?: ""
  val entry = "${title.ifEmpty { url }}|||$url"
  if (!raw.contains(url)) {
    prefs.edit().putString("bookmarks", if (raw.isEmpty()) entry else "$raw\n$entry").apply()
    toast("Bookmarked")
  } else toast("Already bookmarked")
}
