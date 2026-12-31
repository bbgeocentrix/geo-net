package bb.geo.net.app

import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.*
import org.mozilla.geckoview.StorageController

/** Full-screen settings page. MainActivity applies the changes when this closes. */
class SettingsActivity : Activity() {
  private val prefs by lazy { getSharedPreferences("geo", 0) }
  private lateinit var col: LinearLayout

  private var page: String? = null
  private var direct = false
  private val saves = mutableListOf<() -> Unit>()

  override fun onCreate(b: Bundle?) {
    super.onCreate(b)
    col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 24, 40, 60) }
    setContentView(ScrollView(this).apply {
      setBackgroundColor(Color.parseColor("#080808")); fitsSystemWindows = true; addView(col)
    })
    val start = intent.getStringExtra("page")
    direct = start != null
    show(start)
  }

  private fun save() { saves.forEach { it() }; saves.clear() }

  override fun onPause() { save(); super.onPause() }

  @Deprecated("Deprecated in Java")
  override fun onBackPressed() { if (page == null || direct) finish() else show(null) }

  private fun done(action: String) { save(); setResult(RESULT_OK, Intent().putExtra("open", action)); finish() }

  private fun show(p: String?) {
    save(); page = p; col.removeAllViews()
    val pages = linkedMapOf(
      "general" to "General", "search" to "Search and DNS", "privacy" to "Privacy and security",
      "sites" to "Site permissions", "look" to "Appearance", "media" to "Media and player", "data" to "Downloads and tabs",
      "clear" to "Clear data", "advanced" to "Passwords, scripts and extensions", "about" to "About")
    row(pages[p] ?: "Settings", 22f) { onBackPressed() }
    (col.getChildAt(0) as TextView).setIcon(R.drawable.ic_back)
    when (p) {
      null -> {
        pages.forEach { (k, n) -> row(n, 17f) { show(k) } }
        head("Protection")
        listOf("hosts" to "Ad block / Hosts", "morehosts" to "More ad-block lists")
          .forEach { (k, n) -> row(n, 17f) { done(k) } }
        head("Data and tools")
        listOf("passwords" to "Passwords", "scripts" to "Scripts", "webext" to "WebExt scripts",
          "memory" to "Memory", "datasaver" to "Data saver")
          .forEach { (k, n) -> row(n, 17f) { done(k) } }
      }
      "general" -> {
        toggle("Turbo loading (blocks trackers and web fonts)", "turbo", false); toggle("JavaScript", "js", true)
        keep("home", "Homepage URL"); keep("ua", "Custom user agent (empty = default)")
        row("Set as default browser") { defaultBrowser() }
      }
      "sites" -> {
        SITE_PERMS.forEach { (key, name, def) -> head(name); permission(key, def) }
        head("Saved decisions")
        row("Forget choices remembered for sites") { clear(StorageController.ClearFlags.PERMISSIONS); toast("Done") }
        row("Android app permissions") {
          startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            android.net.Uri.parse("package:$packageName")))
        }
      }
      "search" -> {
        head("Search engine")
        choose("engine", listOf("Google" to "google.com/search?q=", "DuckDuckGo" to "duckduckgo.com/?q=",
          "Bing" to "bing.com/search?q=", "Yahoo" to "search.yahoo.com/search?p=",
          "Startpage" to "startpage.com/sp/search?query=", "Brave" to "search.brave.com/search?q="))
        head("Secure DNS")
        choose("doh", listOf("System (default)" to "", "Cloudflare" to "https://cloudflare-dns.com/dns-query",
          "Google" to "https://dns.google/dns-query", "AdGuard" to "https://dns.adguard-dns.com/dns-query",
          "Quad9" to "https://dns.quad9.net/dns-query"))
        row("Current: ${prefs.getString("doh", "")?.ifEmpty { "system" }}") {}
        val custom = field("Custom primary DoH (https://...)", "")
        saves.add { val v = custom.text.toString().trim(); if (v.startsWith("https://")) prefs.edit().putString("doh", v).apply() }
        keep("doh2", "Secondary DNS (saved only)")
      }
      "privacy" -> {
        toggle("Block 3rd-party cookies", "no3p", true); toggle("Global Privacy Control", "gpc", false)
        toggle("HTTPS-only mode", "https", false); toggle("Anti-tracking", "antitrack", true)
        toggle("Hosts / ad block", "hosts_on", true); toggle("App lock", "lock", false)
        toggle("Secure screen (no screenshots)", "secure", false)
        toggle("Incognito history setting", "incog_hist", false)
        toggle("Incognito by default", "incognito_default", false)
      }
      "look" -> {
        toggle("Dark mode (app + web)", "dark", true); toggle("Glass blur (Android 12+)", "glass_blur", true)
        toggle("Hide tab strip", "hide_tabs", false)
        toggle("Compact mode", "compact", false); toggle("Always show progress bar", "always_prog", false)
        head("Menu layout")
        val cur = prefs.getInt("menu_style", 3)
        val g = RadioGroup(this)
        listOf("Small list", "Large list", "Grid", "5 × 3 pages").forEachIndexed { i, n -> g.addView(radio(n, i + 1, i == cur)) }
        g.setOnCheckedChangeListener { _, id -> prefs.edit().putInt("menu_style", id - 1).apply() }
        col.addView(g)
        head("Text size")
        val sizes = listOf(0.8f, 1f, 1.3f, 1.6f)
        val t = RadioGroup(this)
        sizes.forEachIndexed { i, v -> t.addView(radio("${(v * 100).toInt()}%", i + 1, v == prefs.getFloat("text_size", 1f))) }
        t.setOnCheckedChangeListener { _, id -> prefs.edit().putFloat("text_size", sizes[id - 1]).apply() }
        col.addView(t)
        row("Fullscreen") { done("fullscreen") }
        row("Exit fullscreen") { done("exit_fullscreen") }
        row("Show all menu items") { prefs.edit().remove("hidden").apply(); toast("Done") }
        row("Restart UI") { done("reset") }
      }
      "media" -> {
        toggle("Picture-in-Picture", "pip", true); toggle("Remember position", "player_pos", true)
        toggle("Background play", "bg_play", true); toggle("Autofill hints", "autofill_hint", true)
        row("Install YouTube background-play add-on") { done("bgfix") }
      }
      "data" -> {
        toggle("Block images (data saver)", "block_images", false)
        head("Download connections")
        choose("conns", listOf("1" to "1", "4" to "4", "8" to "8", "16" to "16"), 8)
        head("Maximum tabs"); choose("max_tabs", listOf("5" to "5", "10" to "10", "20" to "20", "50" to "50"), 20)
        head("History size"); choose("hist_max", listOf("100" to "100", "300" to "300", "1000" to "1000"), 300)
      }
      "clear" -> {
        wipe("History") { prefs.edit().remove("history").apply() }
        wipe("Bookmarks") { prefs.edit().remove("marks").apply() }
        wipe("Recent searches") { prefs.edit().remove("searches").apply() }
        wipe("Cookies and site data") { clear(StorageController.ClearFlags.COOKIES or StorageController.ClearFlags.DOM_STORAGES) }
        wipe("Cache") { clear(StorageController.ClearFlags.ALL_CACHES) }
        wipe("All (full reset)") { clear(StorageController.ClearFlags.ALL); saves.clear(); prefs.edit().clear().apply(); done("reset") }
      }
      "advanced" -> {
        toggle("Ask to save passwords", "ask_save_pwd", true); toggle("Lock password manager", "pwd_lock", true)
        toggle("Auto-inject scripts", "auto_script", false)
        row("Password manager") { done("passwords") }
        row("Scripts") { done("scripts") }
        row("Hosts manager") { done("hosts") }
      }
      "about" -> {
        row("GEO-NET v5.0 \u00b7 bb.geo.net.app") {}
        row("GEOCENTRIX-LK \u00b7 BIG BOSS") {}
        row("For a privacy signal like DNT, use Global Privacy Control") {}
        row("Orientation follows the system sensor") {}
      }
    }
  }

  private fun permission(key: String, def: String) {
    val values = listOf("ask", "off", "allow")
    val now = prefs.getString("perm_$key", def)
    val g = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
    listOf("Ask", "Off", "Allowed").forEachIndexed { i, n ->
      g.addView(radio(n, i + 1, values[i] == now).apply { setPadding(0, 0, 40, 0) })
    }
    g.setOnCheckedChangeListener { _, id ->
      prefs.edit().putString("perm_$key", values[id - 1]).apply()
      // Gecko remembers answers per site, so clear them for the new setting to apply.
      clear(StorageController.ClearFlags.PERMISSIONS)
    }
    col.addView(g)
  }

  private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()

  private fun clear(flags: Long) { MainActivity.engine?.storageController?.clearData(flags) }

  private fun wipe(n: String, f: () -> Unit) {
    var armed = false
    row("Clear $n") { v ->
      if (!armed) { armed = true; (v as TextView).text = "Tap again to clear $n" }
      else { (v as TextView).text = "$n cleared"; f() }
    }
  }

  private fun keep(key: String, hint: String) {
    val e = field(hint, prefs.getString(key, ""))
    saves.add {
      val v = e.text.toString().trim()
      if (v.isEmpty()) prefs.edit().remove(key).apply() else prefs.edit().putString(key, v).apply()
    }
  }

  private fun radio(n: String, i: Int, on: Boolean) = RadioButton(this).apply {
    id = i; text = n; textSize = 16f; setTextColor(Color.WHITE); isChecked = on
  }

  /** Radio list. Pass intDefault for preferences stored as numbers. */
  private fun choose(key: String, options: List<Pair<String, String>>, intDefault: Int? = null) {
    val cur = if (intDefault != null) prefs.getInt(key, intDefault).toString()
      else prefs.getString(key, if (key == "engine") options[0].second else "")
    val g = RadioGroup(this)
    options.forEachIndexed { i, o -> g.addView(radio(o.first, i + 1, o.second == cur)) }
    g.setOnCheckedChangeListener { _, id ->
      val v = options[id - 1].second
      if (intDefault != null) prefs.edit().putInt(key, v.toInt()).apply() else prefs.edit().putString(key, v).apply()
    }
    col.addView(g)
  }

  private fun head(t: String) = col.addView(TextView(this).apply {
    text = t; textSize = 14f; setTextColor(NEON); setPadding(0, 40, 0, 8)
  })

  private fun row(t: String, size: Float = 16f, f: (View) -> Unit) = col.addView(TextView(this).apply {
    text = t; textSize = size; setTextColor(Color.WHITE); setPadding(0, 30, 0, 30)
    setOnClickListener(f)
    if (size < 20f) withIcon()
  })

  private fun toggle(t: String, key: String, def: Boolean) = col.addView(Switch(this).apply {
    text = t; textSize = 16f; setTextColor(Color.WHITE); setPadding(0, 26, 0, 26)
    withIcon()
    isChecked = prefs.getBoolean(key, def)
    setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean(key, v).apply() }
  })

  private fun field(h: String, v: String?) = EditText(this).apply {
    hint = h; setSingleLine(); setText(v); setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
  }.also { col.addView(it) }

  private fun defaultBrowser() {
    try {
      val rm = getSystemService(RoleManager::class.java)
      if (rm.isRoleAvailable(RoleManager.ROLE_BROWSER) && !rm.isRoleHeld(RoleManager.ROLE_BROWSER))
        startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_BROWSER), 5)
      else Toast.makeText(this, "Already default or unavailable", Toast.LENGTH_SHORT).show()
    } catch (_: Exception) { Toast.makeText(this, "Open system settings", Toast.LENGTH_SHORT).show() }
  }
}
