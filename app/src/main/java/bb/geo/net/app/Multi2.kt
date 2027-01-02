package bb.geo.net.app

import android.app.Dialog
import android.view.Gravity
import org.mozilla.geckoview.WebExtensionController.EnableSource
import java.net.URL

/** Anchors a dialog to the bottom, clear of the browser's bottom bar. */
fun Dialog.toBottom() {
  window?.run {
    setGravity(Gravity.BOTTOM)
    attributes = attributes.apply { y = (64 * context.resources.displayMetrics.density).toInt() }
  }
}

fun MainActivity.pickTabs(first: Tab) {
  val all = tabs.toList()
  pickMany("Close tabs", all.map { it.title.ifEmpty { it.url.ifEmpty { "New tab" } } }, all.indexOf(first), "Close") { s ->
    s.map { all[it] }.forEach { closeTab(tabs.indexOf(it)) }
    refreshTabStrip()
  }
}

fun MainActivity.selectExtensions() {
  runtime.webExtensionController.list().accept { l ->
    val all = l.orEmpty().filter { !it.isBuiltIn }
    if (all.isEmpty()) { toast("No extensions"); return@accept }
    pickMany("Extensions", all.map { it.metaData.name ?: it.id }, -1, "Next") { s ->
      val chosen = s.map { all[it] }
      if (chosen.isNotEmpty()) list("${chosen.size} selected", listOf("Enable", "Disable", "Remove", "Update", "Pin", "Unpin")) { a ->
        val c = runtime.webExtensionController
        chosen.forEach { e ->
          when (a) {
            0 -> c.enable(e, EnableSource.USER)
            1 -> c.disable(e, EnableSource.USER)
            2 -> c.uninstall(e).accept({ if (e.id in pins()) togglePin(e.id) }, { toast("Remove failed") })
            3 -> c.update(e)
            4 -> if (e.id !in pins()) togglePin(e.id)
            else -> if (e.id in pins()) togglePin(e.id)
          }
        }
        toast("Done")
      }
    }
  }
}

private val HOST_SOURCES = listOf(
  "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts",
  "https://raw.githubusercontent.com/badmojr/1Hosts/master/Lite/hosts.txt",
  "https://adaway.org/hosts.txt",
  "https://pgl.yoyo.org/adservers/serverlist.php?hostformat=hosts&showintro=0&mimetype=plaintext",
  "https://raw.githubusercontent.com/anudeepND/blacklist/master/adservers.txt"
)

/** Once a day: update extensions and refresh every hosts source. */
fun MainActivity.autoUpdate(force: Boolean = false) {
  val now = System.currentTimeMillis()
  if (!force && now - prefs.getLong("auto_at", 0) < 86_400_000L) return
  runtime.webExtensionController.list().accept { l ->
    l.orEmpty().filter { !it.isBuiltIn }.forEach { runtime.webExtensionController.update(it) }
  }
  Thread {
    var ok = 0
    HOST_SOURCES.forEach { u ->
      runCatching {
        val c = URL(u).openConnection().apply { connectTimeout = 20000; readTimeout = 60000 }
        HostsEngine.loadFromPrefs(c.getInputStream().bufferedReader().readText())
        ok++
      }
    }
    if (ok > 0) { saveHosts(); prefs.edit().putLong("auto_at", now).apply() }
    if (force) runOnUiThread { toast("Hosts: $ok/${HOST_SOURCES.size} sources updated") }
  }.start()
}

fun android.app.AlertDialog.Builder.showBottom(): android.app.AlertDialog = show().also { it.toBottom() }

/** Installs one add-on after another, so permission prompts do not pile up. */
fun MainActivity.installAll(urls: List<String>) {
  val url = urls.firstOrNull() ?: return toast("Finished")
  toast("Installing, ${urls.size} left…")
  runtime.webExtensionController.install(url).accept(
    { e -> e?.let { hookExtension(it) }; installAll(urls.drop(1)) },
    { _ -> toast("One add-on failed"); installAll(urls.drop(1)) })
}
