package bb.geo.net.app

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

val GLASS_BG = Color.parseColor("#CC0D1117")
val GLASS_STROKE = Color.parseColor("#552F8CFF")
val NEON = Color.parseColor("#2F8CFF")
val PANEL_BG = Color.parseColor("#E6080808")

fun glassDrawable(radius: Float = 28f, fill: Int = GLASS_BG, stroke: Int = GLASS_STROKE): GradientDrawable {
  return GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    cornerRadius = radius
    setColor(fill)
    setStroke(2, stroke)
  }
}

fun MainActivity.glassDialog(title: String, view: View? = null, items: Array<String>? = null, onItem: ((Int) -> Unit)? = null): AlertDialog {
  val b = AlertDialog.Builder(this)
  b.setTitle(title)
  if (view != null) b.setView(view)
  if (items != null && onItem != null) b.setItems(items) { _, i -> onItem(i) }
  b.setNegativeButton("Close", null)
  val d = b.create()
  d.setOnShowListener {
    d.window?.setBackgroundDrawable(glassDrawable(36f, PANEL_BG))
    d.window?.decorView?.setPadding(24, 16, 24, 16)
  }
  d.show(); d.toBottom()
  d.iconButtons()
  return d
}

fun MainActivity.styledButton(text: String, onClick: () -> Unit): Button {
  return Button(this).apply {
    this.text = text
    setTextColor(Color.WHITE)
    background = glassDrawable(20f, Color.parseColor("#332F8CFF"), NEON)
    setOnClickListener { onClick() }
    setPadding(28, 16, 28, 16)
  }
}

object HostsEngine {
  val blocked = ConcurrentHashMap.newKeySet<String>()
  @Volatile var enabled = true

  fun loadFromPrefs(raw: String) {
    blocked.clear()
    raw.lineSequence().forEach { line ->
      val t = line.trim()
      if (t.isEmpty() || t.startsWith("#")) return@forEach
      val parts = t.split(Regex("\\s+"))
      val host = when {
        parts.size >= 2 && (parts[0] == "0.0.0.0" || parts[0] == "127.0.0.1") -> parts[1].lowercase()
        parts.size == 1 -> parts[0].lowercase()
        else -> null
      }
      if (host != null && host != "localhost" && host != "localhost.localdomain") blocked.add(host)
    }
  }

  fun isBlocked(url: String): Boolean {
    if (!enabled) return false
    val host = try { Uri.parse(url).host?.lowercase() } catch (_: Exception) { null } ?: return false
    if (host in blocked) return true
    var h = host
    while (h.contains('.')) {
      h = h.substringAfter('.')
      if (h in blocked) return true
    }
    return false
  }

  fun stats() = "Hosts: ${blocked.size} domains · ${if (enabled) "ON" else "OFF"}"
}

fun MainActivity.hostsMenu() {
  list("Hosts / Ad block", listOf(
    HostsEngine.stats(),
    "Toggle hosts block ON/OFF",
    "Download StevenBlack hosts",
    "Download AdGuard DNS hosts",
    "Download 1Hosts (Lite)",
    "Add custom host",
    "Remove host",
    "View sample (first 30)",
    "Clear all hosts",
    "Import hosts text",
    "Export count to clipboard"
  )) { i ->
    when (i) {
      0 -> toast(HostsEngine.stats())
      1 -> {
        HostsEngine.enabled = !HostsEngine.enabled
        prefs.edit().putBoolean("hosts_on", HostsEngine.enabled).apply()
        toast(if (HostsEngine.enabled) "Hosts ON" else "Hosts OFF")
      }
      2 -> downloadHosts("https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts", "StevenBlack")
      3 -> downloadHosts("https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt", "AdGuard-style")
      4 -> downloadHosts("https://raw.githubusercontent.com/badmojr/1Hosts/master/Lite/hosts.txt", "1Hosts Lite")
      5 -> ask("Host to block") {
        if (it.isNotEmpty()) {
          HostsEngine.blocked.add(it.lowercase().removePrefix("www."))
          saveHosts()
          toast("Blocked $it")
        }
      }
      6 -> {
        val sample = HostsEngine.blocked.take(50).toList()
        if (sample.isEmpty()) toast("Empty") else list("Remove", sample) { x ->
          HostsEngine.blocked.remove(sample[x]); saveHosts(); toast("Removed")
        }
      }
      7 -> {
        val s = HostsEngine.blocked.take(30).joinToString("\n")
        AlertDialog.Builder(this).setTitle("Sample").setMessage(s.ifEmpty { "(empty)" })
          .setPositiveButton("OK", null).showIcons()
      }
      8 -> { HostsEngine.blocked.clear(); saveHosts(); toast("Hosts cleared") }
      9 -> ask("Paste hosts lines") {
        HostsEngine.loadFromPrefs(it); saveHosts(); toast("Imported · ${HostsEngine.blocked.size}")
      }
      10 -> {
        getSystemService(ClipboardManager::class.java)
          .setPrimaryClip(ClipData.newPlainText("hosts", HostsEngine.stats()))
        toast("Copied stats")
      }
    }
  }
}

fun MainActivity.saveHosts() {
  prefs.edit().putString("hosts_data", HostsEngine.blocked.joinToString("\n")).apply()
}

fun MainActivity.loadHosts() {
  HostsEngine.enabled = prefs.getBoolean("hosts_on", true)
  window.decorView.postDelayed({ autoUpdate() }, 15000)
  val raw = prefs.getString("hosts_data", "") ?: ""
  if (raw.isNotEmpty()) {
    HostsEngine.blocked.clear()
    raw.lineSequence().map { it.trim().lowercase() }.filter { it.isNotEmpty() }
      .forEach { HostsEngine.blocked.add(it) }
  }
}

fun MainActivity.downloadHosts(url: String, label: String) {
  toast("Downloading $label…")
  Thread {
    try {
      val c = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 20000; readTimeout = 60000
        setRequestProperty("User-Agent", "GEO-NET/3.5")
      }
      val body = c.inputStream.bufferedReader().readText()
      val before = HostsEngine.blocked.size
      HostsEngine.loadFromPrefs(body)
      saveHosts()
      val after = HostsEngine.blocked.size
      runOnUiThread { toast("$label OK · $after domains (+${after - before})") }
    } catch (e: Exception) {
      runOnUiThread { toast("Download failed: ${e.message?.take(40)}") }
    }
  }.start()
}

data class Cred(val host: String, val user: String, val pass: String)

fun MainActivity.credKey() = "creds_v1"

fun MainActivity.loadCreds(): MutableList<Cred> {
  val raw = prefs.getString(credKey(), "") ?: ""
  return raw.split("\n").filter { it.isNotEmpty() }.mapNotNull {
    val p = it.split("\t")
    if (p.size >= 3) Cred(p[0], p[1], p[2]) else null
  }.toMutableList()
}

fun MainActivity.saveCreds(list: List<Cred>) {
  prefs.edit().putString(credKey(), list.joinToString("\n") { "${it.host}\t${it.user}\t${it.pass}" }).apply()
}

fun MainActivity.passwordMenu() {
  if (prefs.getBoolean("lock", false) || prefs.getBoolean("pwd_lock", true)) {
    val km = getSystemService(android.app.KeyguardManager::class.java)
    val i = km.createConfirmDeviceCredentialIntent("GEO-NET Passwords", "Unlock to view")
    if (i != null) {
      prefs.edit().putBoolean("pwd_pending", true).apply()
      startActivityForResult(i, 7)
      return
    }
  }
  showPasswordManager()
}

fun MainActivity.showPasswordManager() {
  val list = loadCreds()
  val items = list.map { "${it.host} · ${it.user}" }.toMutableList()
  items.add(0, "Add login")
  items.add("Export (clipboard)")
  items.add("Import line (host\\tuser\\tpass)")
  items.add("Clear all passwords")
  this.list("Password manager", items) { i ->
    when {
      i == 0 -> addPasswordDialog()
      i == items.size - 3 -> {
        val text = list.joinToString("\n") { "${it.host}\t${it.user}\t${it.pass}" }
        getSystemService(ClipboardManager::class.java)
          .setPrimaryClip(ClipData.newPlainText("creds", text))
        toast("Exported ${list.size} to clipboard")
      }
      i == items.size - 2 -> ask("host\\tuser\\tpass") {
        val p = it.split("\t")
        if (p.size >= 3) {
          val c = loadCreds(); c.add(Cred(p[0], p[1], p[2])); saveCreds(c); toast("Imported")
        }
      }
      i == items.size - 1 -> { saveCreds(emptyList()); toast("All passwords cleared") }
      else -> {
        val c = list[i - 1]
        this.list(c.host, listOf("Copy user", "Copy password", "Fill note (manual)", "Delete", "Edit")) { a ->
          when (a) {
            0 -> {
              getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("user", c.user))
              toast("User copied")
            }
            1 -> {
              getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("pass", c.pass))
              toast("Password copied")
            }
            2 -> toast("Paste into page fields")
            3 -> { saveCreds(loadCreds().filter { it != c }); toast("Deleted") }
            4 -> editPasswordDialog(c)
          }
        }
      }
    }
  }
}

fun MainActivity.addPasswordDialog() {
  val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 16, 32, 16) }
  fun field(hint: String, password: Boolean = false) = EditText(this).apply {
    this.hint = hint
    setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
    if (password) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
  }
  val host = field("Host (example.com)").also {
    box.addView(it); it.setText(Uri.parse(tab.url).host ?: "")
  }
  val user = field("Username").also { box.addView(it) }
  val pass = field("Password", true).also { box.addView(it) }
  AlertDialog.Builder(this).setTitle("Add password").setView(box)
    .setPositiveButton("Save") { _, _ ->
      val h = host.text.toString().trim().lowercase()
      val u = user.text.toString()
      val p = pass.text.toString()
      if (h.isNotEmpty() && u.isNotEmpty()) {
        val c = loadCreds()
        c.removeAll { it.host == h && it.user == u }
        c.add(Cred(h, u, p))
        saveCreds(c)
        toast("Saved")
      }
    }.setNegativeButton("Cancel", null).showIcons()
}

fun MainActivity.editPasswordDialog(old: Cred) {
  val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 16, 32, 16) }
  fun field(v: String, password: Boolean = false) = EditText(this).apply {
    setText(v); setTextColor(Color.WHITE)
    if (password) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
  }
  val host = field(old.host).also { box.addView(it) }
  val user = field(old.user).also { box.addView(it) }
  val pass = field(old.pass, true).also { box.addView(it) }
  AlertDialog.Builder(this).setTitle("Edit").setView(box)
    .setPositiveButton("Save") { _, _ ->
      val c = loadCreds().filter { it != old }.toMutableList()
      c.add(Cred(host.text.toString().trim().lowercase(), user.text.toString(), pass.text.toString()))
      saveCreds(c); toast("Updated")
    }.setNegativeButton("Cancel", null).showIcons()
}

fun MainActivity.suggestSavePassword(host: String) {
  if (!prefs.getBoolean("ask_save_pwd", true)) return
  if (host.isEmpty()) return
  AlertDialog.Builder(this).setTitle("Save password?")
    .setMessage("Save login for $host?")
    .setPositiveButton("Save") { _, _ -> addPasswordDialog() }
    .setNegativeButton("Never for site") { _, _ -> add("pwd_never", host) }
    .setNeutralButton("Not now", null).showIcons()
}

fun MainActivity.scriptsKey() = "user_scripts_v1"

fun MainActivity.loadScripts(): MutableList<Pair<String, String>> {
  val raw = prefs.getString(scriptsKey(), "") ?: ""
  val out = mutableListOf<Pair<String, String>>()
  for (b in raw.split("\n§§\n")) {
    if (b.isBlank()) continue
    val idx = b.indexOf('\n')
    if (idx > 0) out.add(b.substring(0, idx) to b.substring(idx + 1))
  }
  return out
}

fun MainActivity.saveScripts(list: List<Pair<String, String>>) {
  prefs.edit().putString(scriptsKey(), list.joinToString("\n§§\n") { "${it.first}\n${it.second}" }).apply()
}

fun MainActivity.scriptsMenu() {
  val scripts = loadScripts()
  val items = scripts.map { "Script: ${it.first}" }.toMutableList()
  items.add(0, "New script")
  items.add("Inject all on this page")
  items.add("Pack as WebExtension")
  items.add("Auto-inject on load: ${if (prefs.getBoolean("auto_script", false)) "ON" else "OFF"}")
  this.list("User scripts", items) { i ->
    when {
      i == 0 -> editScriptDialog(null)
      i == items.size - 3 -> injectAllScripts()
      i == items.size - 2 -> installUserScriptsAsExtension()
      i == items.size - 1 -> {
        val v = !prefs.getBoolean("auto_script", false)
        prefs.edit().putBoolean("auto_script", v).apply()
        toast("Auto-inject: $v")
      }
      else -> {
        val s = scripts[i - 1]
        this.list(s.first, listOf("Inject now", "Edit", "Delete", "Copy code")) { a ->
          when (a) {
            0 -> injectScript(s.second)
            1 -> editScriptDialog(s)
            2 -> {
              saveScripts(loadScripts().filter { it.first != s.first || it.second != s.second })
              toast("Deleted")
            }
            3 -> {
              getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("js", s.second))
              toast("Copied")
            }
          }
        }
      }
    }
  }
}

fun MainActivity.editScriptDialog(existing: Pair<String, String>?) {
  val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 12, 24, 12) }
  val name = EditText(this).apply {
    hint = "Script name"; setText(existing?.first ?: "")
    setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
  }
  val code = EditText(this).apply {
    hint = "JavaScript code"
    setText(existing?.second ?: "// GEO-NET user script\nconsole.log('GEO-NET script');")
    setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
    minLines = 8; gravity = Gravity.TOP
  }
  box.addView(name); box.addView(code)
  AlertDialog.Builder(this).setTitle(if (existing == null) "New script" else "Edit script").setView(box)
    .setPositiveButton("Save") { _, _ ->
      val n = name.text.toString().trim().ifEmpty { "script" }
      val c = code.text.toString()
      val list = loadScripts().filter { existing == null || it != existing }.toMutableList()
      list.add(n to c)
      saveScripts(list); toast("Script saved")
    }.setNegativeButton("Cancel", null).showIcons()
}

fun MainActivity.injectScript(code: String) {
  try {
    tab.s.loadUri("javascript:(function(){try{$code}catch(e){console.error(e)}})();")
    toast("Injected")
  } catch (e: Exception) {
    toast("Inject failed")
  }
}

fun MainActivity.injectAllScripts() {
  val scripts = loadScripts()
  if (scripts.isEmpty()) { toast("No scripts"); return }
  scripts.forEach { injectScript(it.second) }
  toast("Injected ${scripts.size} script(s)")
}
