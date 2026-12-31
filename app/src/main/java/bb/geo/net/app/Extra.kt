package bb.geo.net.app

import android.app.role.RoleManager
import android.content.*
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.provider.MediaStore
import android.view.WindowManager
import org.mozilla.geckoview.*

fun MainActivity.apply() {
  val s = runtime.settings
  s.javaScriptEnabled = prefs.getBoolean("js", true)
  try { s.setGlobalPrivacyControl(prefs.getBoolean("gpc", false)) } catch (_: Exception) {}
  try {
    s.setAllowInsecureConnections(
      if (prefs.getBoolean("https", false)) GeckoRuntimeSettings.HTTPS_ONLY
      else GeckoRuntimeSettings.ALLOW_ALL
    )
  } catch (_: Exception) {}
  s.preferredColorScheme =
    if (prefs.getBoolean("dark", true)) GeckoRuntimeSettings.COLOR_SCHEME_DARK
    else GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
  try {
    s.contentBlocking.setCookieBehavior(
      if (prefs.getBoolean("no3p", true)) ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY
      else ContentBlocking.CookieBehavior.ACCEPT_ALL
    )
  } catch (_: Exception) {}
  try {
    val cb = s.contentBlocking
    cb.setAntiTracking(
      if (prefs.getBoolean("antitrack", true))
        ContentBlocking.AntiTracking.AD or ContentBlocking.AntiTracking.ANALYTIC or
          ContentBlocking.AntiTracking.SOCIAL or ContentBlocking.AntiTracking.CONTENT
      else ContentBlocking.AntiTracking.NONE
    )
  } catch (_: Exception) {}
  val flag = WindowManager.LayoutParams.FLAG_SECURE
  if (prefs.getBoolean("secure", false)) window.addFlags(flag) else window.clearFlags(flag)
}

fun MainActivity.flip(k: String, def: Boolean) {
  val v = !prefs.getBoolean(k, def)
  prefs.edit().putBoolean(k, v).apply()
  apply()
  try { tab.s.reload() } catch (_: Exception) {}
  toast("$k: $v")
}

fun MainActivity.fetch(url: String) {
  toast("Starting")
  GeckoWebExecutor(runtime).fetch(WebRequest(url)).accept(
    { r -> r?.let { download(it) } },
    { toast("Download failed") }
  )
}

fun MainActivity.longPress(link: String?, src: String?, media: Boolean) {
  val u = link ?: src ?: return
  val items = mutableListOf(
    "New tab", "Private tab", "Background note", "Copy", "Share", "Download",
    "Open with", "Add bookmark", "Block host (ad-block)", "View image/link",
    "Search image (Lens)", "Open link", "Translate page", "Find in page", "Copy title+URL",
    "Inject script on this page", "Download (boosted)", "Copy as Markdown",
    "Whois / host info", "Add to reading list"
  )
  if (media && src != null) {
    items.add("Play in custom player")
    items.add("Download media (boosted)")
    items.add("Open media in external player")
    items.add("Set as wallpaper (image)")
    items.add("Reverse image search")
  }
  if (prefs.getBoolean("lp_extra", true)) {
    items.add("Extra tools…")
    items.add("Security options…")
  }
  items.add("More actions…")
  dropdown(items, lpX, lpY) { i ->
    when {
      items.getOrNull(i) == "More actions…" -> moreActions(u, src)
      i == 0 -> newTab(u)
      i == 1 -> newTab(u, true)
      i == 2 -> toast("Background tab: open as normal (Gecko limitation)")
      i == 3 -> getSystemService(ClipboardManager::class.java)
        .setPrimaryClip(ClipData.newPlainText("url", u))
      i == 4 -> share(u)
      i == 5 -> (src ?: u).let { if (it.startsWith("http")) managed(it) else fetch(it) }
      i == 6 -> try {
        startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, Uri.parse(u)), "Open with"))
      } catch (_: Exception) { toast("No app") }
      i == 7 -> { add("marks", u); toast("Bookmarked") }
      i == 8 -> {
        val host = try { Uri.parse(u).host } catch (_: Exception) { null }
        if (host != null) {
          val hosts = HostBlock.list(this)
          hosts.add(host.lowercase())
          HostBlock.save(this, hosts)
          toast("Blocked host: $host")
        }
      }
      i == 9 -> newTab(u)
      i == 10 -> tab.s.loadUri("https://lens.google.com/uploadbyurl?url=" + Uri.encode(u))
      i == 11 -> go(u)
      i == 12 -> tab.s.loadUri("https://translate.google.com/translate?sl=auto&tl=si&u=" + Uri.encode(tab.url))
      i == 13 -> ask("Find text") { q -> if (q.isNotEmpty()) tab.s.finder.find(q, 0) }
      i == 14 -> getSystemService(ClipboardManager::class.java).setPrimaryClip(
        ClipData.newPlainText("page", "${tab.title}\n${tab.url}")
      )
      i == 15 -> injectPresets()
      i == 16 -> startBoostedDownload(src ?: u)
      i == 17 -> {
        val md = "[${tab.title}](${u})"
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("md", md))
        toast("Markdown copied")
      }
      i == 18 -> {
        val host = try { Uri.parse(u).host } catch (_: Exception) { null }
        if (host != null) newTab("https://who.is/whois/$host") else toast("No host")
      }
      i == 19 -> {
        add("reading", u)
        toast("Added to reading list")
      }
      // media extras
      media && src != null && items.getOrNull(i) == "Play in custom player" ->
        startActivity(Intent(this, PlayerActivity::class.java).putExtra("url", src))
      media && src != null && items.getOrNull(i) == "Download media (boosted)" ->
        startBoostedDownload(src)
      media && src != null && items.getOrNull(i) == "Open media in external player" ->
        try {
          startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(src), "video/*"))
        } catch (_: Exception) { toast("No player") }
      media && src != null && items.getOrNull(i) == "Set as wallpaper (image)" ->
        toast("Save image first, then set via gallery")
      media && src != null && items.getOrNull(i) == "Reverse image search" ->
        tab.s.loadUri("https://lens.google.com/uploadbyurl?url=" + Uri.encode(src))
      items.getOrNull(i) == "Extra tools…" -> extraToolsMenu()
      items.getOrNull(i) == "Security options…" -> securityOptions()
      else -> {
        // fallback for dynamic media indices
        val label = items.getOrNull(i) ?: return@dropdown
        when (label) {
          "Play in custom player" -> startActivity(Intent(this, PlayerActivity::class.java).putExtra("url", src))
          "Download media (boosted)" -> startBoostedDownload(src!!)
          "Open media in external player" -> try {
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(src), "video/*"))
          } catch (_: Exception) { toast("No player") }
          "Set as wallpaper (image)" -> toast("Save image first")
          "Reverse image search" -> tab.s.loadUri("https://lens.google.com/uploadbyurl?url=" + Uri.encode(src!!))
          "Extra tools…" -> extraToolsMenu()
          "Security options…" -> securityOptions()
        }
      }
    }
  }
}

fun MainActivity.share(u: String) =
  startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, u), "Share"))

fun MainActivity.more() = listWithout("Page extras", setOf(1, 2, 6, 7, 8, 9, 11, 12, 13, 14, 17, 18, 19, 20, 21, 22), listOf(
  "Set homepage", "Find in page", "Translate to Sinhala", "Screenshot",
  "Add to home screen", "Open Downloads folder", "Dark / Light",
  "JavaScript on/off", "App lock on/off", "Secure keyboard",
  "Remote debugging", "Desktop site", "Anti-tracking on/off",
  "Block 3rd-party cookies", "Block popups on/off", "Go home",
  "★ Extra Tools", "★ Download Manager", "★ Injector / Scripts",
  "★ Security options", "★ UI customize", "★ Ad-block hosts",
  "★ Permission manager", "★ WebView tools", "★ Custom player options",
  "★ Menu customize", "★ User-Agent switcher", "★ Network diagnostic"
)) { i ->
  when (i) {
    0 -> ask("Homepage URL") { if (it.isNotEmpty()) prefs.edit().putString("home", it).apply() }
    1 -> ask("Find text") { q -> if (q.isNotEmpty()) tab.s.finder.find(q, 0) }
    2 -> if (tab.url.isNotEmpty())
      tab.s.loadUri("https://translate.google.com/translate?sl=auto&tl=si&u=" + Uri.encode(tab.url))
    3 -> {
      view.isDrawingCacheEnabled = true
      val bmp = view.drawingCache
      try {
        val name = "geonet_${System.currentTimeMillis()}.png"
        val v = ContentValues().apply {
          put(MediaStore.Images.Media.DISPLAY_NAME, name)
          put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        }
        val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)
        contentResolver.openOutputStream(uri!!)!!.use {
          bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        toast("Screenshot saved")
      } catch (e: Exception) { toast("Screenshot failed") }
      view.isDrawingCacheEnabled = false
    }
    4 -> {
      val shortcut = ShortcutInfo.Builder(this, "geo_${System.currentTimeMillis()}")
        .setShortLabel(tab.title.ifEmpty { "GEO-NET" }.take(20))
        .setLongLabel(tab.url.take(40))
        .setIcon(Icon.createWithResource(this, R.drawable.logo))
        .setIntent(Intent(this, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse(tab.url)))
        .build()
      getSystemService(ShortcutManager::class.java).requestPinShortcut(shortcut, null)
      toast("Pin requested")
    }
    5 -> try {
      downloadList()
    } catch (_: Exception) { toast("Open Downloads app") }
    6 -> flip("dark", true)
    7 -> flip("js", true)
    8 -> flip("lock", false)
    9 -> flip("secure", false)
    10 -> {
      val v = !runtime.settings.remoteDebuggingEnabled
      runtime.settings.remoteDebuggingEnabled = v
      toast("Remote debugging: $v")
    }
    11 -> flip("desktop", false)
    12 -> flip("antitrack", true)
    13 -> flip("no3p", true)
    14 -> flip("nopopup", true)
    15 -> go(prefs.getString("home", "https://www.google.com")!!)
    16 -> extraToolsMenu()
    17 -> downloadManagerUi()
    18 -> scriptsInjectorMenu()
    19 -> securityOptions()
    20 -> uiCustomize()
    21 -> hostsManager()
    22 -> permissionManager()
    23 -> webviewManageTools()
    24 -> customPlayerOptions()
    25 -> menuCustomize()
    26 -> userAgentSwitcher()
    27 -> networkDiagnostic()
  }
}

fun MainActivity.openSettings(page: String? = null) {
  startActivityForResult(Intent(this, SettingsActivity::class.java).putExtra("page", page), 9)
}

fun MainActivity.settings() = openSettings()

fun MainActivity.onSettingsClosed(action: String?) {
  if (action == "reset") { recreate(); return }
  HostsEngine.enabled = prefs.getBoolean("hosts_on", true)
  apply()
  applyPlus()
  applyChromeGlass()
  doh(prefs.getString("doh", "") ?: "")
  runtime.settings.automaticFontSizeAdjustment = false
  runtime.settings.fontSizeFactor = prefs.getFloat("text_size", 1f)
  bottom.visibility = if (prefs.getBoolean("hide_bottom", false)) android.view.View.GONE else android.view.View.VISIBLE
  val agent = prefs.getString("ua", "") ?: ""
  tab.s.settings.userAgentOverride = agent.ifEmpty { null }
  applyDataSaver()
  turbo()
  enforceTabLimit()
  tab.s.reload()
  when (action) {
    "passwords" -> passwordMenu()
    "scripts" -> scriptsMenu()
    "hosts" -> hostsMenu()
    "morehosts" -> moreHostLists()
    "siteperms" -> permissionManager()
    "webext" -> webExtScriptsMenu()
    "memory" -> memoryMenu()
    "datasaver" -> dataSaverMenu()
    "bgfix" -> install("https://addons.mozilla.org/firefox/downloads/latest/video-background-play-fix/latest.xpi")
    "fullscreen" -> window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
    "exit_fullscreen" -> window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
  }
}
