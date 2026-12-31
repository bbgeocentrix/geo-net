package bb.geo.net.app

import android.app.*
import android.content.*
import android.graphics.Color
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.view.*
import android.view.inputmethod.EditorInfo
import android.widget.*
import org.mozilla.geckoview.*

class Tab(val s: GeckoSession, val private: Boolean) {
  var url = ""; var title = ""; var back = false; var fwd = false; var group = ""
  var hist: GeckoSession.HistoryDelegate.HistoryList? = null
}

class MainActivity : Activity() {
  companion object { var engine: GeckoRuntime? = null }
  val runtime get() = engine ?: GeckoRuntime.create(applicationContext).also { engine = it }
  val prefs by lazy { getSharedPreferences("geo", 0) }
  val tabs = mutableListOf<Tab>()
  var cur = 0
  lateinit var view: GeckoView
  lateinit var bar: EditText
  lateinit var prog: ProgressBar
  lateinit var bottom: LinearLayout
  lateinit var tabStrip: HorizontalScrollView
  lateinit var tabRow: LinearLayout
  val tab get() = tabs[cur]
  val neon = Color.parseColor("#2F8CFF")
  val bg = Color.parseColor("#080808")
  val groups = mutableMapOf<Tab, String>()

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    val first = prefs.getBoolean("first", true)
    setContentView(TextView(this).apply {
      text = "GEO-NET\nGEOCENTRIX-LK · BIG BOSS\nv5.0"
      textSize = 22f; gravity = Gravity.CENTER; setTextColor(neon); setBackgroundColor(bg)
      setCompoundDrawablesWithIntrinsicBounds(0, R.drawable.logo, 0, 0)
    })
    Handler(Looper.getMainLooper()).postDelayed({
      val lock = getSystemService(KeyguardManager::class.java)
        .createConfirmDeviceCredentialIntent("GEO-NET Lock", null)
      if (prefs.getBoolean("lock", false) && lock != null) startActivityForResult(lock, 3)
      else if (first) welcome() else start()
    }, if (first) 4000L else 1600L)
  }

  fun welcome() {
    val box = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL; setBackgroundColor(bg); setPadding(48, 80, 48, 48)
    }
    fun label(t: String, size: Float = 18f) = TextView(this).apply {
      text = t; textSize = size; setTextColor(neon); gravity = Gravity.CENTER
    }
    box.addView(label("Welcome to GEO-NET", 24f))
    box.addView(label("GEOCENTRIX-LK · BIG BOSS\nModern GeckoView browser", 14f))
    box.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(-1, 40) })
    box.addView(Button(this).apply {
      text = "Set as default browser"
      setOnClickListener {
        try {
          val rm = getSystemService(android.app.role.RoleManager::class.java)
          if (rm != null && rm.isRoleAvailable(android.app.role.RoleManager.ROLE_BROWSER) &&
            !rm.isRoleHeld(android.app.role.RoleManager.ROLE_BROWSER))
            startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_BROWSER), 5)
          else toast("Open system Default apps settings")
        } catch (e: Exception) { toast("Open system Default apps") }
      }
    })
    box.addView(Button(this).apply {
      text = "Allow notifications"
      setOnClickListener {
        if (Build.VERSION.SDK_INT >= 33)
          requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 6)
        else toast("Notifications OK")
      }
    })
    box.addView(Button(this).apply {
      text = "Continue"; setBackgroundColor(neon); setTextColor(Color.BLACK)
      setOnClickListener { prefs.edit().putBoolean("first", false).apply(); start() }
    })
    setContentView(box)
  }

  override fun onActivityResult(q: Int, res: Int, d: Intent?) {
    super.onActivityResult(q, res, d)
    if (q == 4) d?.getStringArrayListExtra("android.speech.extra.RESULTS")?.firstOrNull()?.let { go(it) }
    if (q == 3) { if (res != RESULT_OK) finish() else if (prefs.getBoolean("first", true)) welcome() else start() }
    if (q == 5) toast(if (res == RESULT_OK) "Default browser set" else "Skipped")
    if (q == 7) {
      if (res == RESULT_OK && prefs.getBoolean("pwd_pending", false)) {
        prefs.edit().putBoolean("pwd_pending", false).apply()
        showPasswordManager()
      } else prefs.edit().putBoolean("pwd_pending", false).apply()
    }
  }

  fun start() {
    apply()
    doh(prefs.getString("doh", "") ?: "")
    loadHosts()
    Notify.ensureChannels(this)
    applyChromeGlass()

    val root = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL; setBackgroundColor(bg); fitsSystemWindows = true
    }

    tabRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    tabStrip = HorizontalScrollView(this).apply {
      addView(tabRow); isHorizontalScrollBarEnabled = false
    }
    val stripBar = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      addView(tabStrip, LinearLayout.LayoutParams(0, -2, 1f))
      addView(iconBtn(R.drawable.ic_add, "New tab") { newTab() })
    }
    root.addView(stripBar)

    val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    bar = EditText(this).apply {
      hint = "Search or URL"; setSingleLine()
      background = glassDrawable(48f); setPadding(32, 20, 32, 20)
      setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
      imeOptions = EditorInfo.IME_ACTION_GO
      setOnEditorActionListener { v, _, _ -> go(v.text.toString()); true }
      setOnLongClickListener {
        val clip = getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString()
        val items = mutableListOf("Paste", "Copy URL", "Share", "Clear", "Search engines", "QR scan", "Voice search")
        if (!clip.isNullOrBlank()) items[0] = "Paste: ${clip.take(40)}"
        list("Address bar", items) { i ->
          when (i) {
            0 -> if (!clip.isNullOrBlank()) { setText(clip); setSelection(length()) }
            1 -> getSystemService(ClipboardManager::class.java)
              .setPrimaryClip(ClipData.newPlainText("url", tab.url))
            2 -> share(tab.url)
            3 -> setText("")
            4 -> engines()
            5 -> toolsQr()
            6 -> toolsVoice()
          }
        }
        true
      }
    }
    top.addView(bar, LinearLayout.LayoutParams(0, -2, 1f))
    top.addView(iconBtn(R.drawable.ic_refresh, "Reload") { tab.s.reload() })
    top.addView(iconBtn(R.drawable.ic_menu, "Menu", { menu() }))
    root.addView(top)

    prog = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
      max = 100; progress = 0
      progressDrawable?.setColorFilter(neon, android.graphics.PorterDuff.Mode.SRC_IN)
    }
    root.addView(prog, LinearLayout.LayoutParams(-1, 8))
    buildDualTopBar(root)

    view = GeckoView(this)
    root.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))

    bottom = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      setBackgroundColor(Color.parseColor("#CC101820"))
      background = glassDrawable(0f, Color.parseColor("#CC101820"), Color.parseColor("#332F8CFF"))
    }
    bottom.addView(iconBtnWeighted(R.drawable.ic_back, "Back",
      { if (tab.back) tab.s.goBack() }, { historyNav(true) }))
    bottom.addView(iconBtnWeighted(R.drawable.ic_forward, "Forward",
      { if (tab.fwd) tab.s.goForward() }, { historyNav(false) }))
    bottom.addView(iconBtnWeighted(R.drawable.ic_star, "Bookmarks", { saved("marks") }))
    bottom.addView(iconBtnWeighted(R.drawable.ic_home, "Home", { showHomeDashboard() }))
    bottom.addView(iconBtnWeighted(R.drawable.ic_history, "History", { saved("history") }))
    bottom.addView(iconBtnWeighted(R.drawable.ic_download, "Downloads", { downloadList() }))
    bottom.addView(iconBtnWeighted(R.drawable.ic_menu, "Menu", { menu() }))
    root.addView(bottom)

    setContentView(root)
    Downloads.load(this)
    applyPlus()
    if (tabs.isEmpty()) newTab(intent?.dataString) else show(cur)
  }

  fun historyNav(back: Boolean): Boolean {
    val h = tab.hist ?: run { toast("No history"); return true }
    val ids = if (back) (h.currentIndex - 1 downTo 0).toList() else (h.currentIndex + 1 until h.size).toList()
    if (ids.isEmpty()) toast("No history")
    else list(if (back) "Back" else "Forward", ids.map { h[it].title.ifEmpty { h[it].uri }.take(60) }) {
      tab.s.gotoHistoryIndex(ids[it])
    }
    return true
  }

  fun create(private: Boolean): Tab {
    val s = GeckoSession(GeckoSessionSettings.Builder().usePrivateMode(private).build())
    val t = Tab(s, private)
    s.progressDelegate = object : GeckoSession.ProgressDelegate {
      override fun onPageStart(session: GeckoSession, url: String) {
        t.url = url
        if (tabs.getOrNull(cur) == t) { bar.setText(url); prog.progress = 10 }
      }
      override fun onProgressChange(session: GeckoSession, p: Int) {
        if (tabs.getOrNull(cur) == t) prog.progress = p
      }
      override fun onPageStop(session: GeckoSession, success: Boolean) {
        if (tabs.getOrNull(cur) == t) prog.progress = 0
        if (t.url.isNotEmpty() && !t.url.startsWith("about:")) {
          val save = if (private) prefs.getBoolean("incog_hist", false) else true
          if (save) add("history", t.url)
          NetLog.add(t.url, if (private) "priv" else "nav")
          ResourceSniffer.add(t.url)
        }
        refreshTabStrip()
        if (success && prefs.getBoolean("auto_script", false) && tabs.getOrNull(cur) == t) {
          try { injectAllScripts() } catch (_: Exception) {}
        }
        if (success && tabs.getOrNull(cur) == t) {
          try { maybePromptAutofill() } catch (_: Exception) {}
          try { if (prefs.getBoolean("block_images", false)) injectHideImagesScript() } catch (_: Exception) {}
        }
      }
      override fun onSessionStateChange(session: GeckoSession, state: GeckoSession.SessionState) {}
      override fun onSecurityChange(session: GeckoSession, securityInfo: GeckoSession.ProgressDelegate.SecurityInformation) {}
    }
    s.navigationDelegate = object : GeckoSession.NavigationDelegate {
      override fun onCanGoBack(session: GeckoSession, can: Boolean) { t.back = can }
      override fun onCanGoForward(session: GeckoSession, can: Boolean) { t.fwd = can }
      override fun onLocationChange(
        session: GeckoSession, url: String?,
        perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
        hasUserGesture: Boolean
      ) {
        t.url = url ?: ""
        if (tabs.getOrNull(cur) == t) bar.setText(t.url)
      }
      override fun onLoadRequest(
        session: GeckoSession, request: GeckoSession.NavigationDelegate.LoadRequest
      ): GeckoResult<AllowOrDeny> {
        val target = request.uri ?: ""
        ResourceSniffer.add(target)
        if (HostsEngine.isBlocked(target)) {
          runOnUiThread { toast("Blocked by hosts") }
          return GeckoResult.fromValue(AllowOrDeny.DENY)
        }
        if (prefs.getBoolean("blockpop", false) && request.isRedirect && request.triggerUri != null) {
          val host = Uri.parse(t.url).host
          if (host != null && host !in items("popups"))
            return GeckoResult.fromValue(AllowOrDeny.DENY)
        }
        return GeckoResult.fromValue(AllowOrDeny.ALLOW)
      }
      override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession> {
        val nt = create(private); nt.s.open(runtime); tabs.add(nt); show(tabs.lastIndex)
        return GeckoResult.fromValue(nt.s)
      }
    }
    s.historyDelegate = object : GeckoSession.HistoryDelegate {
      override fun onHistoryStateChange(session: GeckoSession, historyList: GeckoSession.HistoryDelegate.HistoryList) {
        t.hist = historyList
      }
    }
    s.contentDelegate = object : GeckoSession.ContentDelegate {
      override fun onTitleChange(session: GeckoSession, title: String?) {
        t.title = title ?: ""; refreshTabStrip()
      }
      override fun onExternalResponse(session: GeckoSession, response: WebResponse) = download(response)
      override fun onContextMenu(
        session: GeckoSession, x: Int, y: Int, element: GeckoSession.ContentDelegate.ContextElement
      ) {
        longPress(
          element.linkUri, element.srcUri,
          element.type == GeckoSession.ContentDelegate.ContextElement.TYPE_VIDEO ||
            element.type == GeckoSession.ContentDelegate.ContextElement.TYPE_AUDIO ||
            element.type == GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE
        )
      }
      override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
        bottom.visibility = if (fullScreen) View.GONE else View.VISIBLE
        if (fullScreen) window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
      }
    }
    return t
  }

  fun newTab(url: String? = null, private: Boolean = false) {
    val t = create(private)
    t.s.open(runtime)
    tabs.add(t)
    enforceTabLimit()
    show(tabs.lastIndex)
    t.s.loadUri(url ?: prefs.getString("home", "about:blank") ?: "about:blank")
    refreshTabStrip()
  }

  fun show(i: Int) {
    if (i !in tabs.indices) return
    cur = i
    view.releaseSession()
    view.setSession(tab.s)
    bar.setText(tab.url)
    refreshTabStrip()
  }

  fun refreshTabStrip() {
    if (!::tabRow.isInitialized) return
    tabRow.removeAllViews()
    tabs.forEachIndexed { i, t ->
      val b = Button(this).apply {
        text = (if (t.private) "[P] " else "") +
          (t.title.ifEmpty { t.url.ifEmpty { "New" } }).take(18)
        setTextColor(if (i == cur) Color.WHITE else neon)
        background = glassDrawable(28f, if (i == cur) Color.parseColor("#CC1A3A6E") else GLASS_BG)
        setOnClickListener { show(i) }
        setOnLongClickListener {
          list("Tab", listOf("Close", "Close others", "Set group", "Copy URL")) { a ->
            when (a) {
              0 -> closeTab(i)
              1 -> {
                val keep = tabs[i]
                tabs.filter { it != keep }.forEach { it.s.close() }
                tabs.clear(); tabs.add(keep); show(0)
              }
              2 -> ask("Group name") { groups[t] = it; t.group = it; refreshTabStrip() }
              3 -> getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("url", t.url))
            }
          }
          true
        }
      }
      tabRow.addView(b)
    }
  }

  fun closeTab(i: Int) {
    if (i !in tabs.indices) return
    view.releaseSession()
    tabs.removeAt(i).s.close()
    if (tabs.isEmpty()) newTab() else show(minOf(i, tabs.lastIndex))
  }

  fun go(q: String) {
    val x = q.trim(); if (x.isEmpty()) return
    val engine = if (tab.private)
      (prefs.getString("engine_private", null) ?: prefs.getString("engine", "google.com/search?q="))
    else prefs.getString("engine", "google.com/search?q=")
    val eng = engine ?: "google.com/search?q="
    tab.s.loadUri(when {
      "://" in x -> x
      '.' in x && ' ' !in x -> "https://$x"
      else -> "https://$eng${Uri.encode(x)}"
    })
  }

  fun engines() = list(
    "Search engine",
    listOf("Google", "DuckDuckGo", "Bing", "Yahoo", "Startpage", "Brave")
  ) { i ->
    val e = listOf(
      "google.com/search?q=", "duckduckgo.com/?q=", "bing.com/search?q=",
      "search.yahoo.com/search?p=", "startpage.com/sp/search?query=", "search.brave.com/search?q="
    )[i]
    prefs.edit().putString("engine", e).apply(); toast("Engine set")
  }

  fun list(title: String, items: List<String>, f: (Int) -> Unit) {
    AlertDialog.Builder(this).setTitle(title).setItems(items.toTypedArray()) { _, i -> f(i) }.show()
  }
  fun ask(title: String, f: (String) -> Unit) {
    val e = EditText(this).apply {
      setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
      setBackgroundColor(Color.parseColor("#222222"))
    }
    AlertDialog.Builder(this).setTitle(title).setView(e)
      .setPositiveButton("OK") { _, _ -> f(e.text.toString().trim()) }.show()
  }
  fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
  fun items(k: String) = prefs.getString(k, "")!!.split("\n").filter { it.isNotEmpty() }
  fun add(k: String, u: String) =
    prefs.edit().putString(k, (listOf(u) + (items(k) - u)).take(300).joinToString("\n")).apply()
  fun saved(k: String) {
    val l = items(k)
    if (l.isEmpty()) { toast("Empty"); return }
    list(k, l.map { it.take(60) }) { i ->
      list("Open", listOf("This tab", "New tab", "Private tab", "Copy", "Share", "Delete")) { a ->
        when (a) {
          0 -> tab.s.loadUri(l[i])
          1 -> newTab(l[i])
          2 -> newTab(l[i], true)
          3 -> getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("url", l[i]))
          4 -> share(l[i])
          5 -> prefs.edit().putString(k, l.filterIndexed { idx, _ -> idx != i }.joinToString("\n")).apply()
        }
      }
    }
  }

  fun doh(url: String) {
    try { if (url.isNotEmpty()) runtime.settings.setTrustedRecursiveResolverUri(url) } catch (_: Exception) {}
  }

  fun install(url: String) {
    toast("Installing extension…")
    runtime.webExtensionController.install(url)
      .accept({ toast("Installed") }, { toast("Install failed") })
  }

  fun menu() = gridMenu("GEO-NET", listOf(
    "Add bookmark", "History", "Private tab", "Desktop / Mobile",
    "Install uBlock Origin", "Install extension (.xpi)", "Remove extension",
    "Secure DNS / Dual DNS", "Hosts / Ad block", "Passwords", "Autofill",
    "Scripts", "WebExt scripts", "Share", "Clear data",
    "Resource sniffer", "Tools", "More tools", "Settings", "More",
    "Restart + clear cache", "Exit app", "Tab groups", "Menu layout", "Extension manager", "Extra Plus"
  )) { i ->
    when (i) {
      0 -> if (tab.url.isNotEmpty()) { add("marks", tab.url); toast("Saved") }
      1 -> saved("history")
      2 -> newTab(private = true)
      3 -> {
        val s = tab.s.settings
        s.userAgentMode = if (s.userAgentMode == 0) 1 else 0
        tab.s.reload()
      }
      4 -> install("https://addons.mozilla.org/firefox/downloads/latest/ublock-origin/latest.xpi")
      5 -> ask("https link to .xpi") { if (it.startsWith("https://")) install(it) }
      6 -> runtime.webExtensionController.list().accept { l ->
        val x = l.orEmpty()
        if (x.isEmpty()) toast("No extensions")
        else list("Remove", x.map { it.metaData.name ?: it.id }) {
          runtime.webExtensionController.uninstall(x[it])
        }
      }
      7 -> dnsMenu()
      8 -> hostsMenu()
      9 -> passwordMenu()
      10 -> autofillForCurrentPage()
      11 -> scriptsMenu()
      12 -> webExtScriptsMenu()
      13 -> share(tab.url)
      14 -> clearMenu()
      15 -> resourceSnifferMenu()
      16 -> tools()
      17 -> moreToolsMenu()
      18 -> settings()
      19 -> more()
      20 -> runtime.storageController.clearData(StorageController.ClearFlags.ALL_CACHES).accept { recreate() }
      21 -> finishAndRemoveTask()
      22 -> tabGroups()
      23 -> menuLayout()
      24 -> extensionManager()
      25 -> plusMenu()
    }
  }

  fun dnsMenu() = list("DNS", listOf(
    "System (default)", "Cloudflare", "Google", "AdGuard", "Quad9",
    "Custom primary DoH", "Custom secondary (saved only)", "Show current"
  )) { n ->
    when (n) {
      0 -> { prefs.edit().putString("doh", "").apply(); doh(""); toast("System DNS") }
      1 -> { prefs.edit().putString("doh", "https://cloudflare-dns.com/dns-query").apply(); doh("https://cloudflare-dns.com/dns-query") }
      2 -> { prefs.edit().putString("doh", "https://dns.google/dns-query").apply(); doh("https://dns.google/dns-query") }
      3 -> { prefs.edit().putString("doh", "https://dns.adguard-dns.com/dns-query").apply(); doh("https://dns.adguard-dns.com/dns-query") }
      4 -> { prefs.edit().putString("doh", "https://dns.quad9.net/dns-query").apply(); doh("https://dns.quad9.net/dns-query") }
      5 -> ask("Primary DoH URL") {
        if (it.startsWith("https://")) { prefs.edit().putString("doh", it).apply(); doh(it) }
      }
      6 -> ask("Secondary DNS note") { prefs.edit().putString("doh2", it).apply(); toast("Secondary saved") }
      7 -> toast("Primary: ${prefs.getString("doh", "system")}\nSecondary: ${prefs.getString("doh2", "-")}")
    }
  }

  fun clearMenu() = list("Clear data", listOf(
    "History", "Bookmarks", "Cookies and site data", "Cache", "All (full reset)", "Recent searches"
  )) { i ->
    when (i) {
      0 -> { prefs.edit().remove("history").apply(); toast("History cleared") }
      1 -> { prefs.edit().remove("marks").apply(); toast("Bookmarks cleared") }
      2 -> { runtime.storageController.clearData(StorageController.ClearFlags.COOKIES or StorageController.ClearFlags.DOM_STORAGES); toast("Cookies cleared") }
      3 -> { runtime.storageController.clearData(StorageController.ClearFlags.ALL_CACHES); toast("Cache cleared") }
      4 -> {
        runtime.storageController.clearData(StorageController.ClearFlags.ALL)
        prefs.edit().clear().apply(); toast("Full clear"); recreate()
      }
      5 -> { prefs.edit().remove("searches").apply(); toast("Searches cleared") }
    }
  }

  fun download(r: WebResponse) {
    val name = android.webkit.URLUtil.guessFileName(r.uri, r.headers["content-disposition"], r.headers["content-type"])
    val body = r.body ?: return managed(r.uri, name)
    val j = Job(r.uri, name)
    j.mime = r.headers["content-type"] ?: j.mime
    j.size = r.headers["content-length"]?.toLongOrNull() ?: -1L
    jobs.add(0, j); j.stream(this, body)
    toast("Downloading $name")
  }

  override fun onNewIntent(i: Intent) {
    super.onNewIntent(i); setIntent(i)
    if (tabs.isNotEmpty()) i.dataString?.let { newTab(it) }
  }

  @Deprecated("Deprecated in Java")
  override fun onBackPressed() {
    when {
      tabs.isNotEmpty() && bottom.visibility == View.GONE -> { tab.s.exitFullScreen(); bottom.visibility = View.VISIBLE; window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN) }
      tabs.isNotEmpty() && tab.back -> tab.s.goBack()
      else -> super.onBackPressed()
    }
  }
}
