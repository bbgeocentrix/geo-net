package bb.geo.net.app

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.*
import org.json.JSONArray

private fun MainActivity.copy(u: String) {
  getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("url", u))
  toast("Copied")
}

private fun host(u: String) = Uri.parse(u).host?.removePrefix("www.")

/** Domain name while browsing, full URL while typing. */
fun MainActivity.showAddress() {
  if (tabs.isEmpty()) return
  val u = tab.url
  val blank = u.startsWith("about:")
  bar.setText(if (blank) "" else if (bar.hasFocus()) u else host(u) ?: u)
  siteBtn?.setImageResource(if (tab.secure) R.drawable.ic_lock else R.drawable.ic_info)
}

fun MainActivity.closeSearch() {
  if (!bar.hasFocus()) return
  getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(bar.windowToken, 0)
  bar.clearFocus()
}

fun MainActivity.buildSearchPanel(): View {
  val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
  val current = TextView(this).apply { setTextColor(-1); maxLines = 1; setPadding(32, 20, 32, 12) }
  val buttons = LinearLayout(this)
  val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
  fun clip() = getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
  fun add(label: String, f: () -> Unit) = buttons.addView(Button(this).apply {
    text = label; textSize = 12f; isAllCaps = false; setOnClickListener { f() }
  }, LinearLayout.LayoutParams(0, -2, 1f))
  add("📋 Copy URL") { copy(tab.url) }
  add("📥 Paste") { bar.setText(clip()); bar.setSelection(bar.length()) }
  add("➡️ Paste & go") { go(clip()) }
  panel.addView(current); panel.addView(buttons); panel.addView(list)

  bar.setOnFocusChangeListener { _, on ->
    panel.visibility = if (on) View.VISIBLE else View.GONE
    list.removeAllViews()
    current.text = "🔗 " + (tabs.getOrNull(cur)?.url ?: "")
    bar.post { showAddress(); if (on) bar.selectAll() }
  }
  bar.addTextChangedListener(object : TextWatcher {
    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    override fun afterTextChanged(s: Editable?) {
      val q = s.toString().trim()
      list.removeAllViews()
      if (!bar.hasFocus() || q.length < 2 || "://" in q || tabs.getOrNull(cur)?.private != false) return
      Thread {
        val found = runCatching {
          val c = java.net.URL("https://suggestqueries.google.com/complete/search?client=firefox&ie=utf-8&oe=utf-8&q=" + Uri.encode(q)).openConnection()
          c.connectTimeout = 2000; c.readTimeout = 2000
          val a = JSONArray(c.getInputStream().bufferedReader().use { it.readText() }).getJSONArray(1)
          (0 until minOf(a.length(), 6)).map { a.getString(it) }
        }.getOrDefault(emptyList())
        runOnUiThread {
          if (!bar.hasFocus() || bar.text.toString().trim() != q) return@runOnUiThread
          list.removeAllViews()
          found.forEach { word ->
            list.addView(TextView(this@buildSearchPanel).apply {
              text = "🔍  $word"; setTextColor(-1); textSize = 15f; setPadding(32, 22, 32, 22)
              setOnClickListener { go(word) }
            })
          }
        }
      }.start()
    }
  })
  return panel
}

fun MainActivity.siteInfo() {
  val u = tab.url
  AlertDialog.Builder(this).setTitle(host(u) ?: "Site info")
    .setMessage((if (tab.secure) "🔒 Secure connection" else "⚠️ Not verified as secure") + "\n\n${tab.title}\n$u")
    .setPositiveButton("Copy URL") { _, _ -> copy(u) }
    .setNeutralButton("Clear site data") { _, _ -> clearCurrentSiteData() }
    .setNegativeButton("Close", null).show()
}

fun MainActivity.addMenu() {
  val items = listOf<Pair<String, () -> Unit>>(
    "⭐ Bookmark page" to { if (tab.url.isNotEmpty()) { add("marks", tab.url); toast("Saved") } },
    "⬇️ Downloads" to { downloadList() },
    "🔑 Autofill" to { autofillForCurrentPage(); Unit },
    "📡 Sniffer" to { resourceSnifferMenu(); Unit },
    "📶 Network log" to { networkLogMenu(); Unit },
    "🛠️ Tools" to { toolsDropdown(); Unit },
    "➕ Extra Plus" to { plusMenu(); Unit })
  dropdown(items.map { it.first }, lpX, lpY) { items[it].second() }
}
