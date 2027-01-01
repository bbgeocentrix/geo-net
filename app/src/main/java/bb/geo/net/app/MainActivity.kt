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
  var url = ""; var title = ""; var load = -1; var back = false; var fwd = false; var group = ""
  var state: GeckoSession.SessionState? = null
  var secure = false
  var solo = false // removed from its group by the user
  var hist: GeckoSession.HistoryDelegate.HistoryList? = null
}

class MainActivity : Activity() {
  companion object { var engine: GeckoRuntime? = null; var instance: MainActivity? = null }
  val runtime get() = engine ?: GeckoRuntime.create(applicationContext, org.mozilla.geckoview.GeckoRuntimeSettings.Builder().extensionsWebAPIEnabled(true).configFilePath(engineConfig()).build()).also { engine = it }
  /** Turns on website folder pickers; also clears old upload copies. */
  private fun engineConfig(): String {
    java.io.File(cacheDir, "uploads").deleteRecursively()
    val f = java.io.File(filesDir, "geckoview-config.yaml")
    val memory = android.app.ActivityManager.MemoryInfo()
    getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(memory)
    // Phones with about 3 GB or less: fewer web processes and a smaller memory cache.
    val low = if (memory.totalMem > 3_300_000_000L) "" else
      "  dom.ipc.processCount: 2\n  browser.cache.memory.capacity: 16384\n  browser.sessionhistory.max_total_viewers: 1\n"
    f.writeText("prefs:\n  dom.webkitBlink.dirPicker.enabled: true\n$low")
    return f.absolutePath
  }
  val prefs by lazy { getSharedPreferences("geo", 0) }
  val tabs = mutableListOf<Tab>()
  var siteBtn: ImageButton? = null
  var cur = 0
  var lpX = 0; var lpY = 0
  private val openGroups = mutableSetOf<String>()
  // Remember where the finger went down so menus open there.
  override fun dispatchTouchEvent(e: MotionEvent): Boolean {
    if (e.actionMasked == MotionEvent.ACTION_DOWN) { lpX = e.rawX.toInt(); lpY = e.rawY.toInt() }
    return super.dispatchTouchEvent(e)
  }
  lateinit var view: GeckoView
  lateinit var bar: EditText
  lateinit var prog: ProgressBar
  var homeOverlay: android.view.View? = null
  var contentFrame: android.widget.FrameLayout? = null
  var isFull = false
  var detectBtn: ImageButton? = null
  lateinit var tabStrip: HorizontalScrollView
  lateinit var tabRow: LinearLayout
  val tab get() = tabs[cur]
  val neon = Color.parseColor("#2F8CFF")
  val bg = Color.parseColor("#080808")
  val groups = mutableMapOf<Tab, String>()
  private var restoreUrl: String? = null

  override fun onStart() {
    super.onStart()
    if (tabs.isEmpty()) return
    if (!tab.s.isOpen) revive(tab) else { view.releaseSession(); view.setSession(tab.s) }
    tab.s.setActive(true)
  }

  override fun onSaveInstanceState(out: Bundle) {
    super.onSaveInstanceState(out)
    if (tabs.isNotEmpty() && !tab.private) out.putString("url", tab.url)
  }

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    instance = this
    installCrashLog(this)
    restoreUrl = b?.getString("url")
    val first = prefs.getBoolean("first", true)
    val d = resources.displayMetrics.density
    setContentView(LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setBackgroundColor(Color.BLACK)
      addView(ImageView(context).apply { setImageResource(R.drawable.logo) },
        LinearLayout.LayoutParams((96 * d).toInt(), (96 * d).toInt()))
      addView(TextView(context).apply {
        text = "GEO-NET\nGEOCENTRIX-LK · BIG BOSS\nv5.0"
        textSize = 16f; gravity = Gravity.CENTER; setTextColor(neon); setPadding(0, (16 * d).toInt(), 0, 0)
      }, LinearLayout.LayoutParams(-1, -2))
    })
    // Start the engine behind the splash, after its first frame is on screen.
    window.decorView.post { Handler(Looper.getMainLooper()).post { if (!isFinishing) runtime } }
    Handler(Looper.getMainLooper()).postDelayed({
      val lock = getSystemService(KeyguardManager::class.java)
        .createConfirmDeviceCredentialIntent("GEO-NET Lock", null)
      if (prefs.getBoolean("lock", false) && lock != null) startActivityForResult(lock, 3)
      else if (first) welcome() else start()
    }, if (b != null) 0L else 350L)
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
    if (q == 9 && tabs.isNotEmpty()) onSettingsClosed(d?.getStringExtra("open"))
    if (q == REQ_SITE_FILE) filePick?.invoke(if (res == RESULT_OK) d else null)
    if (q == REQ_SHORTCUT_IMAGE && res == RESULT_OK) d?.data?.let { saveShortcutImage(it) }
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

  override fun onRequestPermissionsResult(q: Int, p: Array<out String>, r: IntArray) {
    super.onRequestPermissionsResult(q, p, r)
    if (q != REQ_SITE_PERMS) return
    val granted = p.indices.filter { r.getOrNull(it) == android.content.pm.PackageManager.PERMISSION_GRANTED }.map { p[it] }
    // Location counts as granted when the user picks approximate only.
    val ok = p.isNotEmpty() && p.all { it in granted || (it.endsWith("LOCATION") && granted.any { g -> g.endsWith("LOCATION") }) }
    if (ok) androidPermCallback?.grant() else androidPermCallback?.reject()
    androidPermCallback = null
  }

  fun start() {
    apply()
    doh(prefs.getString("doh", "") ?: "")
    loadHosts()
    turbo()
    applyExtras()
    Notify.ensureChannels(this)
    applyChromeGlass()
    allowExtensionInstalls()
    hookExtensions()
    hookLogins()
    loadPicker()
    siteNotifications()
    videoDetector()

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
      background = glassDrawable(48f); setPadding(28, 6, 28, 6)
      textSize = 13f; includeFontPadding = false; gravity = android.view.Gravity.CENTER_VERTICAL
      minHeight = (40 * resources.displayMetrics.density).toInt(); minimumHeight = minHeight
      setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
      imeOptions = EditorInfo.IME_ACTION_GO
      setOnEditorActionListener { v, _, _ -> go(v.text.toString()); true }
      setOnLongClickListener {
        val clip = getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString()
        val items = mutableListOf("Paste", "Copy URL", "Share", "Clear", "Search engines", "QR scan", "Voice search")
        if (!clip.isNullOrBlank()) items[0] = "Paste: ${clip.take(40)}"
        dropdown(items, lpX, lpY) { i ->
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
    siteBtn = iconBtn(R.drawable.ic_info, "Site info") { siteInfo() }
    top.addView(siteBtn)
    detectBtn = iconBtn(R.drawable.ic_bookmark, "Bookmark and downloads") { detectMenu() }
    top.addView(detectBtn)
    top.addView(bar, LinearLayout.LayoutParams(0, -2, 1f))
    top.addView(iconBtn(R.drawable.ic_refresh, "Reload") { tab.s.reload() })
    top.addView(iconBtn(R.drawable.ic_puzzle, "Extensions") { extensionDropdown() })
    lateinit var more: ImageButton
    more = iconBtn(R.drawable.ic_more, "Menu") { mainMenu(more) }
    more.rotation = 90f
    top.addView(more)
    arrangeTop(top)
    root.addView(top)
    root.isFocusableInTouchMode = true
    root.addView(buildSearchPanel())

    prog = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
      max = 1000; progress = 0; visibility = View.INVISIBLE
      progressDrawable?.setColorFilter(neon, android.graphics.PorterDuff.Mode.SRC_IN)
    }
    root.addView(prog, LinearLayout.LayoutParams(-1, 8))

    view = GeckoView(this)
    view.isFocusable = true
    view.isFocusableInTouchMode = true
    // Without focus on the page, Android never attaches the keyboard to website text fields.
    view.setOnTouchListener { _, e ->
      if (e.action == android.view.MotionEvent.ACTION_DOWN && !view.hasFocus()) {
        closeSearch(); view.requestFocus()
        if (tabs.isNotEmpty()) tab.s.setFocused(true)
      }
      false
    }
    // Frame over GeckoView only: home dashboard overlays content, bars stay visible.
    val frame = android.widget.FrameLayout(this)
    frame.addView(view, android.widget.FrameLayout.LayoutParams(-1, -1))
    contentFrame = frame
    root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))

    root.addView(bottomBar(), LinearLayout.LayoutParams(-1, -2))
    setContentView(root)
    Downloads.load(this)
    applyPlus()
    showLastCrash()
    if (tabs.isEmpty()) {
      val link = intent?.dataString
      if (restoreTabs()) {
        link?.let { newTab(it) }
        // Restored session: show home if current tab is blank
        maybeShowHome()
      } else newTab(link ?: restoreUrl)
    } else {
      show(cur)
      maybeShowHome()
    }
  }

  fun historyNav(back: Boolean): Boolean {
    val h = tab.hist ?: run { toast("No history"); return true }
    val ids = if (back) (h.currentIndex - 1 downTo 0).toList() else (h.currentIndex + 1 until h.size).toList()
    if (ids.isEmpty()) toast("No history")
    else dropdown(ids.map { h[it].title.ifEmpty { h[it].uri }.take(60) }, lpX, lpY) {
      tab.s.gotoHistoryIndex(ids[it])
    }
    return true
  }

  fun create(private: Boolean): Tab {
    val s = GeckoSession(GeckoSessionSettings.Builder().usePrivateMode(private).build())
    val t = Tab(s, private)
    s.progressDelegate = object : GeckoSession.ProgressDelegate {
      override fun onPageStart(session: GeckoSession, url: String) {
        t.url = url; t.secure = false
        if (tabs.getOrNull(cur) == t) {
          foundVideos.clear(); clearFoundFiles()
          // Keep home visible for about:blank / empty; hide only on real navigation.
          if (url.isNotEmpty() && !url.startsWith("about:")) hideHomeOverlay()
        }
        t.load = 0
        if (tabs.getOrNull(cur) == t) { showAddress(); progressTo(0) }
      }
      override fun onProgressChange(session: GeckoSession, p: Int) {
        if (t.load >= 0) { t.load = p; if (tabs.getOrNull(cur) == t) progressTo(p) }
      }
      override fun onPageStop(session: GeckoSession, success: Boolean) {
        t.load = -1
        if (tabs.getOrNull(cur) == t) progressDone(success)
        if (t.url.isNotEmpty() && !t.url.startsWith("about:")) {
          val save = if (private) prefs.getBoolean("incog_hist", false) else true
          if (save) add("history", t.url)
          NetLog.add(t.url, if (private) "priv" else "nav")
          ResourceSniffer.add(t.url)
        }
        refreshTabStrip()
        if (success && tabs.getOrNull(cur) == t) loadIcon(t)
        if (success && prefs.getBoolean("auto_script", false) && tabs.getOrNull(cur) == t) {
          try { injectAllScripts() } catch (_: Exception) {}
        }
        if (success && tabs.getOrNull(cur) == t) {
          try { maybePromptAutofill() } catch (_: Exception) {}
          try { if (prefs.getBoolean("block_images", false)) injectHideImagesScript() } catch (_: Exception) {}
        }
      }
      override fun onSessionStateChange(session: GeckoSession, state: GeckoSession.SessionState) { t.state = state }
      override fun onSecurityChange(session: GeckoSession, securityInfo: GeckoSession.ProgressDelegate.SecurityInformation) { t.secure = securityInfo.isSecure; if (tabs.getOrNull(cur) == t) showAddress() }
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
        if (tabs.getOrNull(cur) == t) showAddress()
      }
      override fun onLoadRequest(
        session: GeckoSession, request: GeckoSession.NavigationDelegate.LoadRequest
      ): GeckoResult<AllowOrDeny> {
        val target = request.uri ?: ""
        ResourceSniffer.add(target)
        if (isAdOrBlocked(target)) {
          runOnUiThread { toast("Blocked ad or listed site") }
          return GeckoResult.fromValue(AllowOrDeny.DENY)
        }
        return GeckoResult.fromValue(AllowOrDeny.ALLOW)
      }
      override fun onLoadError(session: GeckoSession, uri: String?, error: WebRequestError): GeckoResult<String> =
        GeckoResult.fromValue(errorPage(uri, error))
      override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession> {
        val result = GeckoResult<GeckoSession>()
        askNewWindow(t.url, uri) { ok ->
          if (ok) {
            // GeckoView opens this session itself; opening it here crashes the app.
            val nt = create(private); tabs.add(nt); showWhenOpen(nt, 0)
            result.complete(nt.s)
          } else result.complete(null)
        }
        return result
      }
    }
    s.historyDelegate = object : GeckoSession.HistoryDelegate {
      override fun onHistoryStateChange(session: GeckoSession, historyList: GeckoSession.HistoryDelegate.HistoryList) {
        t.hist = historyList
      }
    }
    watchMedia(s)
    attachPicker(s)
    s.permissionDelegate = sitePermissions()
    s.promptDelegate = sitePrompts()
    s.contentDelegate = object : GeckoSession.ContentDelegate {
      override fun onCrash(session: GeckoSession) { if (tabs.isNotEmpty() && t === tab) revive(t) }
      override fun onKill(session: GeckoSession) { if (tabs.isNotEmpty() && t === tab) revive(t) }
      override fun onTitleChange(session: GeckoSession, title: String?) {
        rememberTitle(t, title)
        t.title = title ?: ""; refreshTabStrip()
      }
      override fun onExternalResponse(session: GeckoSession, response: WebResponse) = confirmDownload(response)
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
        fullScreenUi(fullScreen)
        isFull = fullScreen
        if (fullScreen) window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
      }
    }
    return t
  }

  fun showWhenOpen(t: Tab, tries: Int) {
    view.postDelayed({
      val i = tabs.indexOf(t)
      if (i >= 0) { if (t.s.isOpen) show(i) else if (tries < 30) showWhenOpen(t, tries + 1) }
    }, 100)
  }

  fun newTab(url: String? = null, private: Boolean = false) {
    val t = create(private)
    t.s.open(runtime)
    tabs.add(t)
    enforceTabLimit()
    show(tabs.lastIndex)
    val target = url ?: prefs.getString("home", "about:blank") ?: "about:blank"
    t.s.loadUri(target)
    t.url = target
    refreshTabStrip()
    // App start / new tab: show home when target is blank
    if (url == null || target.isEmpty() || target.startsWith("about:blank") || target == "about:blank") {
      maybeShowHome()
    }
  }

  fun show(i: Int) {
    if (i !in tabs.indices) return
    try {
      cur = i
      val t = tabs[i]
      revive(t)
      // Ensure session is open before attaching to GeckoView (crash fix)
      if (!t.s.isOpen) {
        try { t.s.open(runtime) } catch (_: Exception) {}
        if (t.url.isNotEmpty()) try { t.s.loadUri(t.url) } catch (_: Exception) {}
      }
      try { view.releaseSession() } catch (_: Exception) {}
      // Throttle hidden tabs to save CPU and battery.
      tabs.forEach { other ->
        if (other !== t && other.s.isOpen) {
          try { other.s.setActive(false) } catch (_: Exception) {}
        }
      }
      try {
        if (t.s.isOpen) view.setSession(t.s)
      } catch (_: Exception) {
        // Session not ready — retry shortly
        view.postDelayed({ if (tabs.getOrNull(cur) === t && t.s.isOpen) {
          try { view.setSession(t.s) } catch (_: Exception) {}
        } }, 80)
      }
      try { t.s.setActive(true) } catch (_: Exception) {}
      tabs.forEach { other ->
        if (other !== t && other.s.isOpen) {
          try { other.s.setFocused(false) } catch (_: Exception) {}
        }
      }
      try { view.requestFocus(); t.s.setFocused(true) } catch (_: Exception) {}
      syncProgress(t.load)
      showAddress()
      refreshTabStrip()
      val u = t.url.trim()
      if (u.isEmpty() || u == "about:blank" || u.startsWith("about:blank")) maybeShowHome()
      else hideHomeOverlay()
    } catch (_: Exception) {
      // Never crash the UI on tab switch
    }
  }

  fun groupOf(t: Tab): String {
    if (t.solo) return ""
    if (t.group.isNotEmpty()) return t.group
    val u = t.url.trim()
    if (u.isEmpty() || u.startsWith("about:")) return ""
    return try {
      Uri.parse(u).host?.removePrefix("www.") ?: ""
    } catch (_: Exception) { "" }
  }

  /** Same style + size for tab groups and individual tabs. */
  private fun chip(label: String, on: Boolean) = Button(this).apply {
    text = label
    textSize = 12f
    isAllCaps = false
    setTextColor(if (on) Color.WHITE else neon)
    background = glassDrawable(28f, if (on) Color.parseColor("#CC1A3A6E") else GLASS_BG)
    val dp = resources.displayMetrics.density
    val padH = (10 * dp).toInt()
    val padV = (6 * dp).toInt()
    setPadding(padH, padV, padH, padV)
    minimumHeight = (36 * dp).toInt()
  }

  private val stripUpdate = Runnable { buildTabStrip() }

  /** Batches rapid title/URL updates, so tabs are not rebuilt under the finger. */
  fun refreshTabStrip() {
    if (!::tabRow.isInitialized) return
    tabRow.removeCallbacks(stripUpdate)
    tabRow.postDelayed(stripUpdate, 120)
  }

  private fun buildTabStrip() {
    if (!::tabRow.isInitialized) return
    tabRow.removeAllViews()
    val snapshot = tabs.toList()
    val groupsNow = snapshot.groupBy { groupOf(it) }
    val done = mutableSetOf<String>()
    snapshot.forEach { first ->
      val g = groupOf(first)
      val members = groupsNow[g].orEmpty()
      if (g.isEmpty() || members.size < 2) addTab(first)
      else if (done.add(g)) {
        val open = g in openGroups
        val active = tabs.getOrNull(cur) in members
        tabRow.addView(chip("${g.take(14)} (${members.size})", active).apply {
          setCompoundDrawablesWithIntrinsicBounds(0, 0, if (open) R.drawable.ic_back else R.drawable.ic_forward, 0)
          setOnClickListener {
            if (open) openGroups.remove(g) else openGroups.add(g)
            refreshTabStrip()
          }
          // Long-press group chip → switch to first tab in group
          setOnLongClickListener {
            val idx = tabs.indexOf(members.firstOrNull())
            if (idx >= 0) show(idx)
            true
          }
        })
        if (open) members.forEach { addTab(it) }
      }
    }
  }

  private fun addTab(t: Tab) {
    tabRow.addView(tabItem(t, false) {})
  }

  /** One tab: same glass chip style and size as tab groups. */
  fun tabItem(t: Tab, wide: Boolean, changed: () -> Unit): LinearLayout {
    val dp = resources.displayMetrics.density
    fun px(v: Int) = (v * dp).toInt()
    val g = groupOf(t)
    val grouped = t.group.isNotEmpty() || (g.isNotEmpty() && tabs.count { groupOf(it) == g } > 1)
    val tint = if (g.isNotEmpty())
      Color.HSVToColor(floatArrayOf((g.hashCode() and 0xffff) % 360f, 0.7f, 1f))
    else neon
    val selected = tabs.getOrNull(cur) === t
    val row = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      // Same radius + padding as group chips
      setPadding(px(if (wide) 10 else 8), px(if (wide) 8 else 6), px(if (wide) 6 else 4), px(if (wide) 8 else 6))
      background = glassDrawable(28f, if (selected) Color.parseColor("#CC1A3A6E") else GLASS_BG)
      minimumHeight = px(36)
    }
    if (grouped) {
      row.addView(View(this).apply { setBackgroundColor(tint) },
        LinearLayout.LayoutParams(px(4), px(22)).apply { rightMargin = px(6) })
    }
    val host = try {
      if (t.url.isEmpty() || t.url.startsWith("about:")) "" else Uri.parse(t.url).host.orEmpty()
    } catch (_: Exception) { "" }
    row.addView(ImageView(this).apply {
      val icon = if (host.isNotEmpty()) siteIcons[host] else null
      if (icon != null) setImageBitmap(icon) else {
        setImageResource(R.drawable.ic_public)
        if (host.isNotEmpty()) loadIcon(t)
      }
      scaleType = ImageView.ScaleType.FIT_CENTER
    }, LinearLayout.LayoutParams(px(if (wide) 32 else 20), px(if (wide) 32 else 20)))
    row.addView(TextView(this).apply {
      text = (if (t.private) "[P] " else "") + t.title.ifEmpty { t.url.ifEmpty { "New tab" } }
      setTextColor(if (selected) Color.WHITE else Color.LTGRAY)
      textSize = 12f
      maxLines = if (wide) 2 else 1
      ellipsize = android.text.TextUtils.TruncateAt.END
      setPadding(px(6), 0, px(4), 0)
    }, if (wide) LinearLayout.LayoutParams(0, -2, 1f) else LinearLayout.LayoutParams(px(100), -2))
    val end = ImageView(this).apply {
      setImageResource(if (grouped) R.drawable.ic_more else R.drawable.ic_close)
      if (grouped) rotation = 90f
      setColorFilter(if (grouped) tint else Color.WHITE)
      setPadding(px(6), px(6), px(6), px(6))
    }
    fun menu() = try { tabMenu(t, end, changed) } catch (_: Exception) {}
    end.setOnClickListener {
      val idx = tabs.indexOf(t)
      if (grouped) menu()
      else if (idx >= 0) { closeTab(idx); changed() }
    }
    row.addView(end, LinearLayout.LayoutParams(px(32), px(32)))
    row.setOnClickListener {
      val idx = tabs.indexOf(t)
      if (idx >= 0) {
        show(idx)
        changed()
      }
    }
    row.setOnLongClickListener { menu(); true }
    return row
  }

  fun closeTab(i: Int) {
    if (i !in tabs.indices) return
    try {
      val closing = tabs[i]
      if (tabs.getOrNull(cur) === closing) {
        try { view.releaseSession() } catch (_: Exception) {}
      }
      try { closing.s.close() } catch (_: Exception) {}
      tabs.removeAt(i)
      if (tabs.isEmpty()) newTab()
      else {
        val next = minOf(i, tabs.lastIndex).coerceAtLeast(0)
        show(next)
      }
    } catch (_: Exception) {
      if (tabs.isEmpty()) try { newTab() } catch (_: Exception) {}
    }
  }

  fun go(q: String) {
    val x = q.trim(); if (x.isEmpty()) return
    closeSearch()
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

  fun engines() = openSettings("search")

  fun list(title: String, items: List<String>, decorate: ((Int, TextView) -> Unit)? = null, onLong: ((Int) -> Unit)? = null, f: (Int) -> Unit) {
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 16, 32, 16) }
    val d = AlertDialog.Builder(this).setTitle(title).setView(ScrollView(this).apply { addView(box) })
      .setNegativeButton("Back", null).create()
    items.forEachIndexed { i, label ->
      box.addView(TextView(this).apply {
        text = label; textSize = 15f; setTextColor(Color.WHITE); setPadding(40, 32, 40, 32)
        background = glassDrawable(36f)
        withIcon()
        decorate?.invoke(i, this)
        setOnClickListener { d.dismiss(); f(i) }
        if (onLong != null) setOnLongClickListener { d.dismiss(); onLong(i); true }
      }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 8, 0, 8) })
    }
    d.show()
    d.iconButtons()
    d.window?.setLayout(-1, -1)
  }
  fun ask(title: String, f: (String) -> Unit) {
    val e = EditText(this).apply {
      setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
    }
    AlertDialog.Builder(this).setTitle(title).setView(e)
      .setPositiveButton("OK") { _, _ -> f(e.text.toString().trim()) }.showIcons()
  }
  fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
  fun items(k: String) = prefs.getString(k, "")!!.split("\n").filter { it.isNotEmpty() }
  fun add(k: String, u: String) =
    prefs.edit().putString(k, (listOf(u) + (items(k) - u)).take(300).joinToString("\n")).apply()
  fun saved(k: String) {
    val l = items(k)
    if (l.isEmpty()) { toast("Empty"); return }
    list(k, l.map { (titleOf(it)?.let { t -> "$t\n" } ?: "") + it.take(60) }, { i, row -> siteIcon(row, l[i]) }, onLong = { first ->
      fun store(x: List<String>) { prefs.edit().putString(k, x.joinToString("\n")).apply(); saved(k) }
      fun select() = pickMany("Select to delete", l.map { titleOf(it) ?: it.take(60) }, first) { s ->
        store(l.filterIndexed { n, _ -> n !in s })
      }
      fun move(to: Int) = store(l.toMutableList().apply { add(to.coerceIn(0, l.lastIndex), removeAt(first)) })
      if (k != "marks") select()
      else list("Bookmark", listOf("Move up", "Move down", "Move to top", "Move to bottom", "Edit address", "Select to delete")) { a ->
        when (a) {
          0 -> move(first - 1)
          1 -> move(first + 1)
          2 -> move(0)
          3 -> move(l.lastIndex)
          4 -> ask("New address") { u -> if (u.isNotEmpty()) store(l.mapIndexed { n, old -> if (n == first) u else old }) }
          else -> select()
        }
      }
    }) { i ->
      dropdown(listOf("This tab", "New tab", "Private tab", "Copy", "Share", "Delete"), lpX, lpY) { a ->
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
    runtime.webExtensionController.install(url).accept(
      { e -> e?.let { hookExtension(it) }; toast("Installed ${e?.metaData?.name ?: "extension"}") },
      { err -> toast("Install failed: ${err?.message ?: "unsigned or incompatible file"}") })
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
        val x = l.orEmpty().filter { it.id != "pick@geo.net" }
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
      21 -> { saveTabs(); finishAffinity() }
      22 -> tabGroups()
      23 -> menuLayout()
      24 -> extensionManager()
      25 -> plusMenu()
    }
  }

  fun dnsMenu() = openSettings("search")

  fun clearMenu() = openSettings("clear")

  fun download(r: WebResponse) {
    if (r.headers["content-type"]?.contains("x-xpinstall") == true || r.uri.substringBefore('?').endsWith(".xpi")) {
      r.body?.close(); install(r.uri); return
    }
    val name = android.webkit.URLUtil.guessFileName(r.uri, r.headers["content-disposition"], r.headers["content-type"])
    val body = r.body ?: return managed(r.uri, name)
    val j = Job(r.uri, name)
    j.mime = r.headers["content-type"] ?: j.mime
    j.size = r.headers["content-length"]?.toLongOrNull() ?: -1L
    j.fixName(); jobs.add(0, j); j.stream(this, body)
    toast("Downloading ${j.name}")
  }

  override fun onNewIntent(i: Intent) {
    super.onNewIntent(i); setIntent(i)
    if (tabs.isNotEmpty()) i.dataString?.let { newTab(it) }
  }

  override fun onPause() { saveTabs(); super.onPause() }

  @Deprecated("Deprecated in Java")
  override fun onBackPressed() {
    if (::bar.isInitialized && bar.hasFocus()) { closeSearch(); showAddress(); return }
    when {
      tabs.isNotEmpty() && isFull -> { isFull = false; tab.s.exitFullScreen(); fullScreenUi(false); window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN) }
      tabs.isNotEmpty() && tab.back -> tab.s.goBack()
      tabs.size > 1 -> closeBackTab()
      else -> exitDialog()
    }
  }
}
