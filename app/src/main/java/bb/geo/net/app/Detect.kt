package bb.geo.net.app

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Color
import android.net.Uri

/** A direct media or file address seen on the current page. linked = only linked, not loaded. */
class PageFile(val url: String, val kind: String, val linked: Boolean)

val foundFiles = mutableListOf<PageFile>()
private var autoCount = 0

private fun fileName(u: String) = Uri.parse(u).lastPathSegment ?: u

fun MainActivity.clearFoundFiles() {
  foundFiles.clear(); autoCount = 0
  detectBtn?.setColorFilter(NEON)
}

fun MainActivity.addFoundFile(url: String, kind: String, linked: Boolean) {
  if (!url.startsWith("http") || foundFiles.size >= 200 || foundFiles.any { it.url == url }) return
  foundFiles.add(PageFile(url, kind, linked))
  detectBtn?.setColorFilter(Color.parseColor("#39D98A"))
  // Auto-download covers media and files the page really loads, never plain links or streams.
  if (prefs.getBoolean("auto_dl", false) && !linked && kind != "stream" && tabs.isNotEmpty() &&
    !tab.private && autoCount < 10 && jobs.none { it.url == url }) {
    autoCount++
    managed(url)
  }
}

private fun MainActivity.fileActions(f: PageFile) {
  val items = mutableListOf("Open in new tab", "Copy link")
  if (f.kind != "stream") items.add(0, "Download")
  list(fileName(f.url), items) { i ->
    when (items[i]) {
      "Download" -> managed(f.url)
      "Open in new tab" -> newTab(f.url)
      else -> getSystemService(ClipboardManager::class.java)
        .setPrimaryClip(ClipData.newPlainText("url", f.url))
    }
  }
}

/** The button on the left of the address bar. */
fun MainActivity.detectMenu() = mediaSheet()

private fun MainActivity.oldDetectMenu() {
  val files = foundFiles.toList()
  val direct = files.filter { it.kind != "stream" }
  val auto = prefs.getBoolean("auto_dl", false)
  dropdown(listOf(
    "Add bookmark",
    "Detected media and files (${files.size})",
    "Download all (${direct.size})",
    "Auto-download: ${if (auto) "On" else "Off"}"
  ), lpX, lpY, listOf(R.drawable.ic_bookmark, R.drawable.ic_sniffer, R.drawable.ic_download,
    if (auto) R.drawable.ic_check else R.drawable.ic_close)) { i ->
    when (i) {
      0 -> if (tab.url.startsWith("http")) { add("marks", tab.url); toast("Saved") } else toast("Open a page first")
      1 -> if (files.isEmpty()) toast("Nothing detected on this page")
        else list("Detected on this page", files.map { "${it.kind}: ${fileName(it.url).take(50)}\n${Uri.parse(it.url).host}" }) {
          fileActions(files[it])
        }
      2 -> if (direct.isEmpty()) toast("Nothing to download")
        else android.app.AlertDialog.Builder(this).setTitle("Download ${direct.size} files?")
          .setPositiveButton("OK") { _, _ -> direct.filter { f -> jobs.none { it.url == f.url } }.forEach { managed(it.url) } }
          .setNegativeButton("Cancel", null).showIcons()
      3 -> { prefs.edit().putBoolean("auto_dl", !auto).apply(); toast("Auto-download: ${if (auto) "Off" else "On"}") }
    }
  }
}
