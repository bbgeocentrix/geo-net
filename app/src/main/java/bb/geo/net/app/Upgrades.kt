package bb.geo.net.app

import android.animation.ObjectAnimator
import android.app.AlertDialog
import android.content.*
import android.text.TextUtils
import android.view.View
import android.widget.*
import org.mozilla.geckoview.*

private var anim: ObjectAnimator? = null

/** Shows Gecko's real load percentage, animated. Scale is 0..1000. */
fun MainActivity.progressTo(percent: Int) {
  val target = percent.coerceIn(0, 100) * 10
  anim?.cancel()
  if (prog.visibility != View.VISIBLE || target == 0) { prog.progress = 0; prog.visibility = View.VISIBLE }
  anim = ObjectAnimator.ofInt(prog, "progress", prog.progress, maxOf(target, prog.progress)).apply { duration = 250; start() }
}

fun MainActivity.progressDone(success: Boolean) {
  if (success) progressTo(100) else anim?.cancel()
  prog.postDelayed({ if (!success || prog.progress == 1000) prog.visibility = View.INVISIBLE }, if (success) 450L else 0L)
}

fun errorPage(uri: String?, e: WebRequestError): String {
  val (title, fix) = when {
    e.code == WebRequestError.ERROR_OFFLINE -> "No internet connection" to listOf("Turn on Wi-Fi or mobile data", "Turn off airplane mode")
    e.code == WebRequestError.ERROR_UNKNOWN_HOST -> "Site not found" to listOf("Check the address spelling", "Change Secure DNS in Settings")
    e.code == WebRequestError.ERROR_NET_TIMEOUT -> "Connection timed out" to listOf("Move to a stronger signal", "Wait a minute, then reload")
    e.category == WebRequestError.ERROR_CATEGORY_SECURITY -> "Connection is not secure" to listOf("Check the phone date and time", "Do not enter passwords on this site")
    e.category == WebRequestError.ERROR_CATEGORY_PROXY -> "Proxy problem" to listOf("Check proxy or VPN settings")
    e.category == WebRequestError.ERROR_CATEGORY_SAFEBROWSING -> "Dangerous site blocked" to listOf("Go back and do not continue")
    e.category == WebRequestError.ERROR_CATEGORY_NETWORK -> "Network error" to listOf("Check your connection", "Turn VPN off and try again")
    else -> "Page could not load" to listOf("Reload the page", "Clear cache in Settings", "Check the address")
  }
  val url = TextUtils.htmlEncode(uri ?: "")
  val button = if (uri?.startsWith("http") == true) "<a href=\"$url\">&#8635; Reload</a>" else ""
  val page = "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width'><title>$title</title>" +
    "<style>body{background:#080808;color:#eee;font-family:sans-serif;padding:32px 32px 120px}h2,li::marker{color:#2F8CFF}small{word-break:break-all;color:#888}" +
    "a{position:fixed;left:24px;right:24px;bottom:24px;display:block;text-align:center;background:#2F8CFF;color:#000;padding:14px;border-radius:24px;text-decoration:none}</style>" +
    "<h2>$title</h2><small>$url<br>Error ${e.category}/${e.code}</small><h3>How to fix</h3><ol>" +
    fix.joinToString("") { "<li>$it</li>" } + "</ol>$button"
  return "data:text/html;charset=utf-8," + android.net.Uri.encode(page)
}

/** Handles the extension downloads.download() API, used by download-type add-ons. */
fun MainActivity.extensionDownloads(ext: WebExtension) {
  var nextId = (System.currentTimeMillis() % 1000000).toInt()
  ext.setDownloadDelegate(object : WebExtension.DownloadDelegate {
    override fun onDownload(source: WebExtension, request: WebExtension.DownloadRequest): GeckoResult<WebExtension.DownloadInitData> {
      val result = GeckoResult<WebExtension.DownloadInitData>()
      val uri = request.request.uri
      GeckoWebExecutor(runtime).fetch(request.request).accept({ r ->
        val body = r?.body
        if (body == null) { result.completeExceptionally(Exception("Empty response")); toast("Download failed") }
        else {
          val name = request.filename?.substringAfterLast('/')
            ?: android.webkit.URLUtil.guessFileName(uri, r.headers["content-disposition"], r.headers["content-type"])
          val j = Job(uri, name)
          j.mime = r.headers["content-type"] ?: j.mime
          j.size = r.headers["content-length"]?.toLongOrNull() ?: -1L
          j.fixName(); jobs.add(0, j); j.stream(this@extensionDownloads, body)
          toast("Downloading ${j.name}")
          result.complete(WebExtension.DownloadInitData(
            runtime.webExtensionController.createDownload(nextId++), object : WebExtension.Download.Info {}))
        }
      }, { e -> result.completeExceptionally(e ?: Exception("fetch")); toast("Download failed: ${e?.message}") })
      return result
    }
  })
}

fun MainActivity.pins() = prefs.getString("ext_pins", "")!!.split("\n").filter { it.isNotEmpty() }

fun MainActivity.togglePin(id: String) {
  val p = pins()
  prefs.edit().putString("ext_pins", (if (id in p) p - id else p + id).joinToString("\n")).apply()
  drawPins()
}

var pinRow: LinearLayout? = null

/** Any number of pinned extensions; the row scrolls sideways. */
fun MainActivity.drawPins() {
  val row = pinRow ?: return
  runtime.webExtensionController.list().accept { l ->
    row.removeAllViews()
    pins().mapNotNull { id -> l.orEmpty().find { it.id == id } }.forEach { e ->
      val name = e.metaData.name ?: e.id
      val b = iconBtn(R.drawable.ic_pin, name) { openExtensionPopup(e) }
      b.setOnLongClickListener { extensionActions(e); true }
      e.metaData.icon.getBitmap(64).accept({ bmp -> if (bmp != null) { b.clearColorFilter(); b.setImageBitmap(bmp) } }, {})
      row.addView(b)
    }
  }
}

fun MainActivity.extensionDropdown() {
  runtime.webExtensionController.list().accept { l ->
    val x = l.orEmpty().filter { it.id != "vid@geo.net" && it.id != "pick@geo.net" }
    val names = listOf("Add extension", "Manage extensions") +
      x.map { (it.metaData.name ?: it.id) + (if (it.id in pins()) " (pinned)" else "") } +
      "Select: remove / pin"
    val icons = listOf(R.drawable.ic_ext_add, R.drawable.ic_ext_manage) + x.map { R.drawable.ic_puzzle } + R.drawable.ic_ext_manage
    dropdown(names, lpX, lpY, icons, 0.6f, { i, row -> if (i >= 2 && i - 2 < x.size) row.extensionIcon(x[i - 2]) }) { i ->
      when (i) {
        0 -> ask("https link to .xpi (empty = Firefox Add-ons site)") {
          if (it.startsWith("https://")) install(it) else newTab("https://addons.mozilla.org/android/")
        }
        1 -> extensionManager()
        x.size + 2 -> selectExtensions()
        else -> extensionActions(x[i - 2])
      }
    }
  }
}

fun MainActivity.extensionActions(e: WebExtension) {
  val c = runtime.webExtensionController
  val on = e.metaData.enabled
  dropdown(listOf("Open", if (e.id in pins()) "Unpin" else "Pin", "Settings", if (on) "Disable" else "Enable", "Remove"), lpX, lpY) { a ->
    when (a) {
      0 -> openExtensionPopup(e)
      1 -> togglePin(e.id)
      2 -> e.metaData.optionsPageUrl?.let { newTab(it) } ?: toast("No settings page")
      3 -> if (on) c.disable(e, WebExtensionController.EnableSource.USER) else c.enable(e, WebExtensionController.EnableSource.USER)
      4 -> c.uninstall(e).accept({ if (e.id in pins()) togglePin(e.id) }, { toast("Remove failed") })
    }
  }
}

/** Lets Gecko fill logins saved in GEO-NET's password manager. */
fun MainActivity.hookLogins() {
  runtime.autocompleteStorageDelegate = object : Autocomplete.StorageDelegate {
    override fun onLoginFetch(domain: String): GeckoResult<Array<Autocomplete.LoginEntry>> =
      GeckoResult.fromValue(loadCreds().filter { it.host == domain }.map {
        Autocomplete.LoginEntry.Builder().origin("https://${it.host}").formActionOrigin("https://${it.host}")
          .username(it.user).password(it.pass).build()
      }.toTypedArray())
  }
}

fun MainActivity.askSaveLogin(login: Autocomplete.LoginEntry, done: (Boolean) -> Unit) {
  val host = android.net.Uri.parse(login.origin).host ?: login.origin
  AlertDialog.Builder(this).setTitle("Save password?").setMessage("$host\n${login.username}")
    .setPositiveButton("Save") { _, _ ->
      saveCreds(loadCreds().filterNot { it.host == host && it.user == login.username } + Cred(host, login.username, login.password))
      done(true)
    }
    .setNegativeButton("No") { _, _ -> done(false) }.setOnCancelListener { done(false) }.showIcons()
}

fun MainActivity.passkeyMenu() = dropdown(listOf("Saved passwords", "Generate password", "Passkey provider"), lpX, lpY,
  listOf(R.drawable.ic_key, R.drawable.ic_generate, R.drawable.ic_passkey)) { i ->
  when (i) {
    0 -> passwordMenu()
    1 -> {
      val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789!@#%*-_"
      val rnd = java.security.SecureRandom()
      val pw = (1..20).map { chars[rnd.nextInt(chars.length)] }.joinToString("")
      getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("password", pw))
      toast("Strong password copied")
    }
    2 -> if (android.os.Build.VERSION.SDK_INT >= 34) try {
      startActivity(Intent(android.provider.Settings.ACTION_CREDENTIAL_PROVIDER, android.net.Uri.parse("package:$packageName")))
    } catch (_: Exception) { toast("Open Settings > Passwords and accounts") }
    else toast("Open Settings > Passwords and accounts")
  }
}

/** Shows the selected tab's own progress after switching tabs. */
fun MainActivity.syncProgress(load: Int) {
  prog.progress = 0
  if (load < 0) prog.visibility = View.INVISIBLE else progressTo(load)
}
