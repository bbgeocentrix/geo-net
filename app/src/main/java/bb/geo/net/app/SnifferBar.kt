package bb.geo.net.app

import android.graphics.Color
import android.net.Uri
import android.widget.LinearLayout
import java.util.concurrent.CopyOnWriteArrayList

data class ResItem(val url: String, val type: String, val time: Long = System.currentTimeMillis())

object ResourceSniffer {
  val items = CopyOnWriteArrayList<ResItem>()
  @Volatile var enabled = true

  fun classify(url: String): String {
    val u = url.lowercase().substringBefore("?")
    return when {
      u.endsWith(".js") || u.endsWith(".mjs") -> "js"
      u.endsWith(".css") -> "css"
      u.endsWith(".png") || u.endsWith(".jpg") || u.endsWith(".jpeg") || u.endsWith(".gif") ||
        u.endsWith(".webp") || u.endsWith(".svg") || u.endsWith(".ico") || u.endsWith(".avif") -> "img"
      u.endsWith(".mp4") || u.endsWith(".webm") || u.endsWith(".m3u8") || u.endsWith(".mp3") ||
        u.endsWith(".m4a") || u.endsWith(".aac") || u.endsWith(".ogg") -> "media"
      u.endsWith(".woff") || u.endsWith(".woff2") || u.endsWith(".ttf") || u.endsWith(".otf") -> "font"
      u.endsWith(".json") || u.endsWith(".xml") -> "data"
      u.endsWith(".html") || u.endsWith(".htm") -> "html"
      else -> "other"
    }
  }

  fun add(url: String) {
    if (!enabled || url.isBlank()) return
    if (url.startsWith("about:") || url.startsWith("data:") || url.startsWith("blob:")) return
    val type = classify(url)
    if (items.isNotEmpty() && items[0].url == url) return
    items.add(0, ResItem(url, type))
    while (items.size > 500) items.removeAt(items.lastIndex)
  }

  fun filtered(type: String?): List<ResItem> =
    if (type == null || type == "all") items.toList() else items.filter { it.type == type }
}

fun MainActivity.resourceSnifferMenu() {
  val types = listOf("all", "media", "img", "js", "css", "font", "data", "html", "other")
  list("Resource sniffer", listOf(
    if (ResourceSniffer.enabled) "Pause capture" else "Resume capture",
    "Clear (${ResourceSniffer.items.size})",
    "Copy all URLs",
    "Filter",
    "All (${ResourceSniffer.items.size})",
    "Media (${ResourceSniffer.items.count { it.type == "media" }})",
    "Images (${ResourceSniffer.items.count { it.type == "img" }})",
    "JS (${ResourceSniffer.items.count { it.type == "js" }})",
    "CSS (${ResourceSniffer.items.count { it.type == "css" }})",
    "Fonts (${ResourceSniffer.items.count { it.type == "font" }})",
    "Data (${ResourceSniffer.items.count { it.type == "data" }})",
    "HTML (${ResourceSniffer.items.count { it.type == "html" }})",
    "Other (${ResourceSniffer.items.count { it.type == "other" }})"
  )) { i ->
    when (i) {
      0 -> {
        ResourceSniffer.enabled = !ResourceSniffer.enabled
        toast("Sniffer: ${ResourceSniffer.enabled}")
      }
      1 -> { ResourceSniffer.items.clear(); toast("Cleared") }
      2 -> {
        val text = ResourceSniffer.items.joinToString("\n") { it.url }
        getSystemService(android.content.ClipboardManager::class.java)
          .setPrimaryClip(android.content.ClipData.newPlainText("res", text))
        toast("Copied ${ResourceSniffer.items.size}")
      }
      3 -> {}
      else -> {
        val type = types.getOrNull(i - 4)
        showResourceList(if (type == "all") null else type)
      }
    }
  }
}

fun MainActivity.showResourceList(type: String?) {
  val list = ResourceSniffer.filtered(type)
  if (list.isEmpty()) { toast("No resources"); return }
  val labels = list.take(100).map { "[${it.type}] ${it.url.take(55)}" }
  this.list("Resources (${type ?: "all"}) · ${list.size}", labels) { idx ->
    val item = list[idx]
    this.list(item.url.take(70), listOf(
      "Open in tab", "New tab", "Private tab",
      "Download", "Play (if media)", "Copy URL",
      "Block host", "Open with"
    )) { a ->
      when (a) {
        0 -> tab.s.loadUri(item.url)
        1 -> newTab(item.url)
        2 -> newTab(item.url, true)
        3 -> managed(item.url)
        4 -> startActivity(
          android.content.Intent(this, PlayerActivity::class.java).putExtra("url", item.url)
        )
        5 -> getSystemService(android.content.ClipboardManager::class.java)
          .setPrimaryClip(android.content.ClipData.newPlainText("url", item.url))
        6 -> {
          val h = Uri.parse(item.url).host
          if (h != null) {
            HostsEngine.blocked.add(h.lowercase()); saveHosts(); toast("Blocked $h")
          }
        }
        7 -> try {
          startActivity(
            android.content.Intent.createChooser(
              android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(item.url)),
              "Open with"
            )
          )
        } catch (_: Exception) { toast("No app") }
      }
    }
  }
}

fun MainActivity.buildDualTopBar(root: LinearLayout) {
  val tools = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    setBackgroundColor(Color.parseColor("#CC0D1520"))
  }
  tools.addView(iconBtn(R.drawable.ic_star, "Bookmark") {
    if (tab.url.isNotEmpty()) { add("marks", tab.url); toast("Saved") }
  })
  tools.addView(iconBtn(R.drawable.ic_download, "Downloads") { downloadList() })
  tools.addView(iconBtn(R.drawable.ic_key, "Autofill") { autofillForCurrentPage() })
  tools.addView(iconBtn(R.drawable.ic_sniffer, "Sniffer") { resourceSnifferMenu() })
  tools.addView(iconBtn(R.drawable.ic_home, "Home") { showHomeDashboard() })
  tools.addView(iconBtn(R.drawable.ic_network, "Network log") { networkLogMenu() })
  tools.addView(iconBtn(R.drawable.ic_tools, "Tools menu") { toolsDropdown() })
  root.addView(tools)
}
